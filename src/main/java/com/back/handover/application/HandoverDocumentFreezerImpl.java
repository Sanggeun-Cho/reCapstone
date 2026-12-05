package com.back.handover.application;

import com.back.handover.domain.FrozenReason;
import com.back.handover.domain.HandoverDocument;
import com.back.handover.domain.HandoverDocumentAttachmentRepository;
import com.back.handover.domain.HandoverDocumentExclusionRepository;
import com.back.handover.domain.HandoverDocumentRepository;
import com.back.handover.event.HandoverDocumentFrozen;
import java.time.Clock;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * 작성 중 문서를 고정한다 (정책 9.5). 부르는 쪽(긴급 재지정, S5 인계 완료)이 스페이스 행을 잠근 트랜잭션에 참여하므로,
 * 그 처리가 실패하면 고정도 함께 되돌아간다. 고정 시점의 첨부·제외 정보는 스냅샷에 남기고 연결 행은 지운다.
 */
@Component
@RequiredArgsConstructor
public class HandoverDocumentFreezerImpl implements HandoverDocumentFreezer {

    private final HandoverDocumentRepository documentRepository;
    private final HandoverDocumentAttachmentRepository attachmentRepository;
    private final HandoverDocumentExclusionRepository exclusionRepository;
    private final DocumentSnapshotFactory snapshotFactory;
    private final DocumentContentCodec codec;
    private final ApplicationEventPublisher events;
    private final Clock clock;

    @Override
    @Transactional
    public Optional<Long> freeze(long spaceId, FrozenReason reason, Long handoverId) {
        Optional<HandoverDocument> draft = documentRepository.findDraft(spaceId);
        if (draft.isEmpty()) {
            return Optional.empty();
        }
        HandoverDocument document = draft.get();
        String snapshot = codec.write(snapshotFactory.create(document.getId()));
        document.freeze(snapshot, reason, handoverId, clock.instant());
        attachmentRepository.deleteByDocument(document.getId());
        exclusionRepository.deleteByDocument(document.getId());
        events.publishEvent(new HandoverDocumentFrozen(spaceId, document.getId()));
        return Optional.of(document.getId());
    }
}
