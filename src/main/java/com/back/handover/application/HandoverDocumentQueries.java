package com.back.handover.application;

import com.back.handover.api.HandoverDocumentDto;
import com.back.handover.api.HandoverDocumentDto.AttachmentRes;
import com.back.handover.api.HandoverDocumentDto.CurrentRes;
import com.back.handover.api.HandoverDocumentDto.ExclusionRes;
import com.back.handover.api.HandoverDocumentDto.ModuleRes;
import com.back.handover.api.HandoverDocumentDto.PersonRes;
import com.back.handover.api.HandoverDocumentDto.UnexplainedFileRes;
import com.back.handover.domain.DocumentModule;
import com.back.handover.query.HandoverDocumentQueryMapper;
import com.back.handover.query.HandoverDocumentQueryMapper.AttachmentRow;
import com.back.handover.query.HandoverDocumentQueryMapper.DocumentRow;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * 인수인계서 조회 공용 부품 (MyBatis). 조회 서비스와 시작 전 확인이 함께 쓴다. 권한 검사는 부르는 쪽이 한다.
 */
@Component
@Transactional(readOnly = true)
@RequiredArgsConstructor
public class HandoverDocumentQueries {

    private final HandoverDocumentQueryMapper mapper;
    private final DocumentContentCodec codec;

    /** 작성 중 문서의 모듈과, 모듈별 휴지통에 있지 않은 첨부 수 */
    public record DraftState(long documentId, List<DocumentModule> modules, Map<UUID, Integer> activeAttachmentCounts) {
    }

    public Optional<DocumentRow> draft(long spaceId) {
        return mapper.findDraft(spaceId);
    }

    public Optional<DocumentRow> document(long spaceId, long documentId) {
        return mapper.findDocument(spaceId, documentId);
    }

    public HandoverDocumentDto.ListRes list(long spaceId) {
        HandoverDocumentDto.CurrentSummaryRes current = mapper.findDraft(spaceId)
                .map(row -> new HandoverDocumentDto.CurrentSummaryRes(row.id(), row.title(), row.updatedAt()))
                .orElse(null);
        List<HandoverDocumentDto.FrozenSummaryRes> frozen = mapper.findFrozen(spaceId).stream()
                .map(row -> new HandoverDocumentDto.FrozenSummaryRes(row.id(), row.title(),
                        new PersonRes(row.authorName(), row.authorWithdrawn()), row.frozenAt(), row.frozenReason()))
                .toList();
        return new HandoverDocumentDto.ListRes(current, frozen);
    }

    public Optional<DraftState> draftState(long spaceId) {
        return mapper.findDraft(spaceId).map(row -> new DraftState(row.id(), codec.fromJson(row.content()),
                mapper.findAttachments(row.id()).stream().filter(attachment -> !attachment.trashed())
                        .collect(Collectors.groupingBy(attachment -> UUID.fromString(attachment.moduleId()),
                                Collectors.summingInt(attachment -> 1)))));
    }

    /** 작성 중 문서 응답. 모든 항목 키를 채우고, 첨부와 제외 표시에 경로와 휴지통 여부를 붙인다 */
    public CurrentRes current(DocumentRow document) {
        Map<String, List<AttachmentRow>> attachments = mapper.findAttachments(document.id()).stream()
                .collect(Collectors.groupingBy(AttachmentRow::moduleId));
        List<ModuleRes> modules = codec.fromJson(document.content()).stream()
                .map(module -> new ModuleRes(module.id(), module.type(), codec.expand(module),
                        attachments.getOrDefault(module.id().toString(), List.of()).stream()
                                .map(row -> new AttachmentRes(row.itemId(), row.kind(), row.name(), row.path(),
                                        row.trashed()))
                                .toList()))
                .toList();
        List<ExclusionRes> exclusions = mapper.findExclusions(document.id()).stream()
                .map(row -> new ExclusionRes(row.itemId(), row.name(), row.path(), row.trashed(), row.reason(),
                        new PersonRes(row.markedByName(), row.markedByWithdrawn()), row.markedAt()))
                .toList();
        return new CurrentRes(document.id(), document.title(), document.version(), document.schemaVersion(),
                document.status(), document.updatedAt(), modules, exclusions);
    }

    /** 누락 파일. {@code documentId}가 null(문서 없음)이면 휴지통에 있지 않은 모든 파일 */
    public List<UnexplainedFileRes> unexplainedFiles(long spaceId, Long documentId) {
        return mapper.findUnexplainedFiles(spaceId, documentId).stream()
                .map(row -> new UnexplainedFileRes(row.itemId(), row.name(), row.path()))
                .toList();
    }
}
