package com.back.handover.application;

import com.back.common.error.BusinessException;
import com.back.common.error.ErrorCode;
import com.back.common.error.ProblemProperties;
import com.back.file.domain.DriveItemRepository;
import com.back.file.domain.DriveItemRepository.ItemInfo;
import com.back.handover.api.HandoverDocumentDto;
import com.back.handover.application.HandoverDocumentValidator.Reason;
import com.back.handover.domain.DocumentModule;
import com.back.handover.domain.DocumentSnapshot;
import com.back.handover.domain.HandoverDocument;
import com.back.handover.domain.HandoverDocumentAttachment;
import com.back.handover.domain.HandoverDocumentAttachmentRepository;
import com.back.handover.domain.HandoverDocumentExclusion;
import com.back.handover.domain.HandoverDocumentExclusionRepository;
import com.back.handover.domain.HandoverDocumentExclusionRepository.Marked;
import com.back.handover.domain.HandoverDocumentRepository;
import com.back.handover.domain.ModuleDeletionGuard;
import com.back.handover.domain.ModuleDeletionGuard.UnconfirmedModule;
import com.back.handover.event.HandoverDocumentChanged;
import com.back.space.application.SpaceAccessPolicy;
import com.back.space.application.SpaceAccessPolicy.Action;
import com.back.space.domain.Space;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 작성 중 문서의 생성, 저장, 불러오기·초기화 (정책 9.1~9.3).
 * <p>
 * 쓰기는 모두 스페이스 행을 잠근 뒤에 한다. 인계 시작과 긴급 재지정도 같은 행을 잠그므로 서로 줄을 서고,
 * 같은 문서를 동시에 저장하면 뒤에 온 쪽이 낡은 {@code version}으로 409를 받는다.
 * 검사 순서: 권한(403·404) → 인계 중(409) → 문서·버전(404·409) → 형식(400) → 첨부·제외 항목(404·400) → 모듈 삭제 확인(409).
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class HandoverDocumentServiceImpl implements HandoverDocumentService {

    private final SpaceAccessPolicy accessPolicy;
    private final HandoverStatus handoverStatus;
    private final HandoverDocumentRepository documentRepository;
    private final HandoverDocumentAttachmentRepository attachmentRepository;
    private final HandoverDocumentExclusionRepository exclusionRepository;
    private final DriveItemRepository driveItemRepository;
    private final HandoverDocumentValidator validator;
    private final DocumentContentCodec codec;
    private final ApplicationEventPublisher events;
    private final Clock clock;

    @Override
    @Transactional
    public long create(long userId, long spaceId, HandoverDocumentDto.CreateReq req) {
        requireSourceShape(req.source(), req.sourceDocumentId());
        Space space = accessPolicy.checkAndLock(userId, spaceId, Action.WRITE).space();
        requireNoHandover(spaceId);
        if (documentRepository.findDraft(spaceId).isPresent()) {
            throw new BusinessException(ErrorCode.HANDOVER_DOCUMENT_ALREADY_EXISTS);
        }
        Content content = content(spaceId, req.source(), req.sourceDocumentId());

        HandoverDocument document = documentRepository.save(
                HandoverDocument.draft(spaceId, userId, space.getName(), codec.toJson(content.modules())));
        attachmentRepository.saveAll(attachments(document.getId(), content.attachments()));
        events.publishEvent(new HandoverDocumentChanged(spaceId, document.getId()));
        return document.getId();
    }

    @Override
    @Transactional
    public long save(long userId, long spaceId, HandoverDocumentDto.SaveReq req) {
        HandoverDocument document = lockDraft(userId, spaceId, req.version());
        validator.validate(req);

        List<DocumentModule> modules = codec.normalize(req.modules());
        Map<UUID, List<Long>> attachments = requestedAttachments(req.modules());
        Map<Long, String> exclusions = requestedExclusions(req.exclusions());
        Map<Long, Marked> marked = exclusionRepository.findMarked(document.getId()).stream()
                .collect(Collectors.toMap(Marked::getItemId, Function.identity()));
        checkItems(spaceId, document.getId(), attachments, req.exclusions(), marked.keySet());

        Set<UUID> kept = modules.stream().map(DocumentModule::id).collect(Collectors.toSet());
        List<DocumentModule> removed = codec.fromJson(document.getContent()).stream()
                .filter(module -> !kept.contains(module.id()))
                .toList();
        requireConfirmed(removed, req.confirmDeletedModuleIds());

        dropAttachedExclusions(exclusions, attachments);
        document.save(req.title(), codec.toJson(modules));
        replaceAttachments(document.getId(), attachments);
        replaceExclusions(document.getId(), exclusions, marked, userId);
        events.publishEvent(new HandoverDocumentChanged(spaceId, document.getId()));
        return document.getId();
    }

    @Override
    @Transactional
    public long importContent(long userId, long spaceId, HandoverDocumentDto.ImportReq req) {
        requireSourceShape(req.source(), req.sourceDocumentId());
        HandoverDocument document = lockDraft(userId, spaceId, req.version());
        Content content = content(spaceId, req.source(), req.sourceDocumentId());
        // 불러오기·초기화는 지금 문서의 모든 모듈을 바꾼다 (정책 9.1 제3항)
        requireConfirmed(codec.fromJson(document.getContent()), req.confirmDeletedModuleIds());

        document.replaceContent(codec.toJson(content.modules()));
        replaceAttachments(document.getId(), content.attachments());
        exclusionRepository.deleteByDocument(document.getId());
        events.publishEvent(new HandoverDocumentChanged(spaceId, document.getId()));
        return document.getId();
    }

    // --- 검사 ---

    /** IMPORT이면 불러올 문서가 있어야 하고, BLANK이면 없어야 한다. 아무것도 만들거나 바꾸기 전에 본다. */
    private static void requireSourceShape(HandoverDocumentDto.Source source, Long sourceDocumentId) {
        if (source == HandoverDocumentDto.Source.IMPORT && sourceDocumentId == null) {
            throw new BusinessException(ErrorCode.INVALID_INPUT, "불러올 이전 문서를 골라 주세요.");
        }
        if (source == HandoverDocumentDto.Source.BLANK && sourceDocumentId != null) {
            throw new BusinessException(ErrorCode.INVALID_INPUT, "빈 문서로 시작할 때는 이전 문서를 고르지 않습니다.");
        }
    }

    private HandoverDocument lockDraft(long userId, long spaceId, long version) {
        accessPolicy.checkAndLock(userId, spaceId, Action.WRITE);
        requireNoHandover(spaceId);
        HandoverDocument document = documentRepository.findDraft(spaceId)
                .orElseThrow(() -> new BusinessException(ErrorCode.HANDOVER_DOCUMENT_NOT_CREATED));
        if (!document.isAt(version)) {
            throw new BusinessException(ErrorCode.HANDOVER_DOCUMENT_VERSION_CONFLICT);
        }
        return document;
    }

    private void requireNoHandover(long spaceId) {
        if (handoverStatus.isInProgress(spaceId)) {
            throw new BusinessException(ErrorCode.HANDOVER_IN_PROGRESS);
        }
    }

    /**
     * 첨부·제외 항목은 이 스페이스의 것이어야 한다. 폴더는 제외할 수 없다. 휴지통 항목은 이미 연결된 것만 받는다 (정책 9.3).
     */
    private void checkItems(long spaceId, long documentId, Map<UUID, List<Long>> attachments,
            List<HandoverDocumentDto.ExclusionReq> exclusions, Set<Long> excludedBefore) {
        List<HandoverDocumentDto.ExclusionReq> requested = exclusions == null ? List.of() : exclusions;
        Set<Long> ids = new LinkedHashSet<>();
        attachments.values().forEach(ids::addAll);
        requested.forEach(exclusion -> ids.add(exclusion.itemId()));
        if (ids.isEmpty()) {
            return;
        }
        Map<Long, ItemInfo> items = driveItemRepository.findInfos(spaceId, ids).stream()
                .collect(Collectors.toMap(ItemInfo::getId, Function.identity()));
        if (!items.keySet().containsAll(ids)) {
            throw new BusinessException(ErrorCode.ITEM_NOT_FOUND);
        }

        List<HandoverDocumentDto.ViolationRes> folders = new ArrayList<>();
        for (int j = 0; j < requested.size(); j++) {
            if (items.get(requested.get(j).itemId()).isFolder()) {
                folders.add(new HandoverDocumentDto.ViolationRes("exclusions[" + j + "].itemId",
                        Reason.EXCLUSION_NOT_FILE.name(), "폴더는 제외할 수 없습니다. 폴더 안의 파일을 제외해 주세요."));
            }
        }
        if (!folders.isEmpty()) {
            throw new BusinessException(ErrorCode.INVALID_HANDOVER_DOCUMENT,
                    ErrorCode.INVALID_HANDOVER_DOCUMENT.getMessage(), Map.of(ProblemProperties.ERRORS, folders));
        }

        Set<String> linkedBefore = attachmentRepository.findLinks(documentId).stream()
                .map(link -> link.getModuleId() + ":" + link.getItemId())
                .collect(Collectors.toSet());
        boolean newTrashedAttachment = attachments.entrySet().stream().anyMatch(entry -> entry.getValue().stream()
                .anyMatch(itemId -> items.get(itemId).getTrashed()
                        && !linkedBefore.contains(entry.getKey() + ":" + itemId)));
        boolean newTrashedExclusion = requested.stream()
                .anyMatch(exclusion -> items.get(exclusion.itemId()).getTrashed()
                        && !excludedBefore.contains(exclusion.itemId()));
        if (newTrashedAttachment || newTrashedExclusion) {
            throw new BusinessException(ErrorCode.ITEM_IN_TRASH);
        }
    }

    /** 사라지는 모듈 중 내용 있는 모듈은 모두 확인되어 있어야 한다 (정책 9.2 제8항). */
    private static void requireConfirmed(Collection<DocumentModule> removed, List<UUID> confirmedIds) {
        Set<UUID> confirmed = confirmedIds == null ? Set.of()
                : confirmedIds.stream().filter(Objects::nonNull).collect(Collectors.toSet());
        List<UnconfirmedModule> unconfirmed = ModuleDeletionGuard.unconfirmed(removed, confirmed);
        if (!unconfirmed.isEmpty()) {
            List<HandoverDocumentDto.UnconfirmedModuleRes> modules = unconfirmed.stream()
                    .map(m -> new HandoverDocumentDto.UnconfirmedModuleRes(m.id(), m.type(), m.title(),
                            m.contentLength(), m.preview()))
                    .toList();
            throw new BusinessException(ErrorCode.MODULE_DELETE_UNCONFIRMED,
                    ErrorCode.MODULE_DELETE_UNCONFIRMED.getMessage(), Map.of(ProblemProperties.MODULES, modules));
        }
    }

    // --- 내용 ---

    /** 새로 쓸 모듈과 모듈별 첨부 */
    private record Content(List<DocumentModule> modules, Map<UUID, List<Long>> attachments) {
    }

    private Content content(long spaceId, HandoverDocumentDto.Source source, Long sourceDocumentId) {
        return source == HandoverDocumentDto.Source.IMPORT
                ? imported(spaceId, sourceDocumentId)
                : new Content(codec.blankModules(), Map.of());
    }

    /**
     * 그 스페이스의 고정 문서에서 모듈과 첨부를 가져온다. 모듈 id는 새로 만든다. 첨부는 지금 스페이스에 있고 휴지통에 있지 않은
     * 항목만 가져오며, 제외 표시는 가져오지 않는다 (정책 9.1 제4항).
     */
    private Content imported(long spaceId, long sourceDocumentId) {
        HandoverDocument source = documentRepository.findByIdAndSpaceId(sourceDocumentId, spaceId)
                .filter(document -> !document.isDraft())
                .orElseThrow(() -> new BusinessException(ErrorCode.HANDOVER_DOCUMENT_NOT_FOUND));
        DocumentSnapshot snapshot = codec.read(source.getSnapshot(), DocumentSnapshot.class);

        Set<Long> ids = snapshot.modules().stream()
                .flatMap(module -> module.attachments().stream())
                .map(DocumentSnapshot.Attachment::itemId)
                .collect(Collectors.toSet());
        Set<Long> active = ids.isEmpty() ? Set.of() : driveItemRepository.findInfos(spaceId, ids).stream()
                .filter(item -> !item.getTrashed())
                .map(ItemInfo::getId)
                .collect(Collectors.toSet());

        List<DocumentModule> modules = new ArrayList<>();
        Map<UUID, List<Long>> attachments = new LinkedHashMap<>();
        for (DocumentSnapshot.Module module : snapshot.modules()) {
            DocumentModule copy = new DocumentModule(UUID.randomUUID(), module.type(),
                    codec.compact(module.type(), module.data()));
            modules.add(copy);
            List<Long> items = module.attachments().stream()
                    .map(DocumentSnapshot.Attachment::itemId)
                    .filter(active::contains)
                    .distinct()
                    .toList();
            if (!items.isEmpty()) {
                attachments.put(copy.id(), items);
            }
        }
        return new Content(modules, attachments);
    }

    /** 모듈별 첨부. 같은 모듈에 같은 항목이 두 번 오면 한 번만 둔다. */
    private static Map<UUID, List<Long>> requestedAttachments(List<HandoverDocumentDto.ModuleReq> modules) {
        Map<UUID, List<Long>> attachments = new LinkedHashMap<>();
        for (HandoverDocumentDto.ModuleReq module : modules) {
            if (module.attachments() != null && !module.attachments().isEmpty()) {
                attachments.put(UUID.fromString(module.id()), module.attachments().stream().distinct().toList());
            }
        }
        return attachments;
    }

    /** 파일별 제외 사유. 같은 파일이 두 번 오면 앞의 것을 쓴다. */
    private static Map<Long, String> requestedExclusions(List<HandoverDocumentDto.ExclusionReq> exclusions) {
        Map<Long, String> result = new LinkedHashMap<>();
        if (exclusions != null) {
            exclusions.forEach(exclusion -> result.putIfAbsent(exclusion.itemId(), exclusion.reason()));
        }
        return result;
    }

    /**
     * 첨부 우선: 직접 첨부했거나 첨부한 폴더 아래에 있는 파일의 제외 표시는 버린다 (정책 9.3 제4항).
     */
    private void dropAttachedExclusions(Map<Long, String> exclusions, Map<UUID, List<Long>> attachments) {
        Set<Long> attached = new HashSet<>();
        attachments.values().forEach(attached::addAll);
        if (attached.isEmpty() || exclusions.isEmpty()) {
            return;
        }
        exclusions.keySet().removeAll(driveItemRepository.findContainedIn(List.copyOf(exclusions.keySet()), attached));
    }

    // --- 연결 행 ---

    private void replaceAttachments(long documentId, Map<UUID, List<Long>> attachments) {
        attachmentRepository.deleteByDocument(documentId);
        attachmentRepository.saveAll(attachments(documentId, attachments));
    }

    private static List<HandoverDocumentAttachment> attachments(long documentId, Map<UUID, List<Long>> attachments) {
        List<HandoverDocumentAttachment> rows = new ArrayList<>();
        attachments.forEach((moduleId, items) -> {
            for (int position = 0; position < items.size(); position++) {
                rows.add(new HandoverDocumentAttachment(documentId, moduleId, items.get(position), position));
            }
        });
        return rows;
    }

    /** 같은 파일·같은 사유면 처음 표시한 사람과 시각을 둔다. 새 항목이거나 사유가 바뀌면 요청자와 지금 시각으로 남긴다. */
    private void replaceExclusions(long documentId, Map<Long, String> exclusions, Map<Long, Marked> before,
            long userId) {
        exclusionRepository.deleteByDocument(documentId);
        Instant now = clock.instant();
        List<HandoverDocumentExclusion> rows = new ArrayList<>();
        exclusions.forEach((itemId, reason) -> {
            Marked previous = before.get(itemId);
            rows.add(previous != null && previous.getReason().equals(reason)
                    ? new HandoverDocumentExclusion(documentId, itemId, reason, previous.getMarkedBy(),
                    previous.getMarkedAt())
                    : new HandoverDocumentExclusion(documentId, itemId, reason, userId, now));
        });
        exclusionRepository.saveAll(rows);
    }
}
