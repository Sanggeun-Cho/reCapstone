package com.back.handover.application;

import com.back.file.domain.DriveItem;
import com.back.file.domain.DriveItemRepository;
import com.back.file.domain.DriveItemRepository.ItemInfo;
import com.back.handover.domain.DocumentModule;
import com.back.handover.domain.DocumentSnapshot;
import com.back.handover.domain.HandoverDocument;
import com.back.handover.domain.HandoverDocumentAttachmentRepository;
import com.back.handover.domain.HandoverDocumentAttachmentRepository.Link;
import com.back.handover.domain.HandoverDocumentExclusionRepository;
import com.back.handover.domain.HandoverDocumentExclusionRepository.Marked;
import com.back.handover.domain.HandoverDocumentExclusionRepository.UserName;
import com.back.handover.domain.HandoverDocumentRepository;
import java.time.Clock;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 작성 중 문서의 스냅샷을 만든다 (정책 5.2 제3항, 9.5 제2항). 고정과 S5 인계 시작이 같은 형식을 쓴다.
 * 파일은 내용 없이 이름, 경로, 크기, 형식만 담고, 폴더는 그때 하위에 있던 파일 목록을 담는다. 휴지통 항목은 넣지 않는다.
 * 쓰기 트랜잭션 안에서 부르므로 MyBatis가 아니라 JPA 리포지토리로 읽는다.
 */
@Component
@RequiredArgsConstructor
public class DocumentSnapshotFactory {

    private final HandoverDocumentRepository documentRepository;
    private final HandoverDocumentAttachmentRepository attachmentRepository;
    private final HandoverDocumentExclusionRepository exclusionRepository;
    private final DriveItemRepository driveItemRepository;
    private final DocumentContentCodec codec;
    private final Clock clock;

    public DocumentSnapshot create(long documentId) {
        HandoverDocument document = documentRepository.findById(documentId)
                .orElseThrow(() -> new IllegalArgumentException("없는 인수인계서: " + documentId));
        List<Link> links = attachmentRepository.findLinks(documentId);
        List<Marked> marked = exclusionRepository.findMarked(documentId);

        Set<Long> itemIds = new LinkedHashSet<>();
        links.forEach(link -> itemIds.add(link.getItemId()));
        marked.forEach(exclusion -> itemIds.add(exclusion.getItemId()));
        Map<Long, ItemInfo> items = itemIds.isEmpty() ? Map.of()
                : driveItemRepository.findInfos(document.getSpaceId(), itemIds).stream()
                .collect(Collectors.toMap(ItemInfo::getId, Function.identity()));

        Map<UUID, List<Link>> linksByModule = links.stream()
                .collect(Collectors.groupingBy(Link::getModuleId));
        Map<Long, List<DocumentSnapshot.FileInfo>> folderFiles = new HashMap<>();
        List<DocumentSnapshot.Module> modules = new ArrayList<>();
        for (DocumentModule module : codec.fromJson(document.getContent())) {
            List<DocumentSnapshot.Attachment> attachments = new ArrayList<>();
            for (Link link : linksByModule.getOrDefault(module.id(), List.of())) {
                ItemInfo item = items.get(link.getItemId());
                if (item != null && !item.getTrashed()) {
                    attachments.add(attachment(item, folderFiles));
                }
            }
            modules.add(new DocumentSnapshot.Module(module.id(), module.type(), codec.expand(module), attachments));
        }
        return new DocumentSnapshot(document.getSchemaVersion(), document.getTitle(), clock.instant(), modules,
                exclusions(marked, items));
    }

    private DocumentSnapshot.Attachment attachment(ItemInfo item, Map<Long, List<DocumentSnapshot.FileInfo>> folderFiles) {
        if (!item.isFolder()) {
            return new DocumentSnapshot.Attachment(item.getId(), DriveItem.Type.FILE, item.getName(), item.getPath(),
                    item.getSize(), item.getContentType(), null);
        }
        List<DocumentSnapshot.FileInfo> files = folderFiles.computeIfAbsent(item.getId(), id ->
                driveItemRepository.findFilesUnder(id, item.getPath()).stream()
                        .map(file -> new DocumentSnapshot.FileInfo(file.getId(), file.getName(), file.getPath(),
                                file.getSize(), file.getContentType()))
                        .toList());
        return new DocumentSnapshot.Attachment(item.getId(), DriveItem.Type.FOLDER, item.getName(), item.getPath(),
                null, null, files);
    }

    private List<DocumentSnapshot.Exclusion> exclusions(List<Marked> marked, Map<Long, ItemInfo> items) {
        if (marked.isEmpty()) {
            return List.of();
        }
        Map<Long, String> names = exclusionRepository.findUserNames(
                        marked.stream().map(Marked::getMarkedBy).collect(Collectors.toSet())).stream()
                .collect(Collectors.toMap(UserName::getId, UserName::getName));
        List<DocumentSnapshot.Exclusion> exclusions = new ArrayList<>();
        for (Marked exclusion : marked) {
            ItemInfo item = items.get(exclusion.getItemId());
            if (item != null && !item.getTrashed()) {
                exclusions.add(new DocumentSnapshot.Exclusion(item.getId(), item.getName(), item.getPath(),
                        item.getSize(), exclusion.getReason(),
                        new DocumentSnapshot.UserInfo(exclusion.getMarkedBy(), names.get(exclusion.getMarkedBy())),
                        exclusion.getMarkedAt()));
            }
        }
        return exclusions;
    }
}
