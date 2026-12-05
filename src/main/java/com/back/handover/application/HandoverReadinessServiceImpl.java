package com.back.handover.application;

import com.back.handover.api.HandoverDocumentDto;
import com.back.handover.api.HandoverDocumentDto.BlockingRes;
import com.back.handover.api.HandoverDocumentDto.ChecklistItemRes;
import com.back.handover.api.HandoverDocumentDto.MissingFieldRes;
import com.back.handover.api.HandoverDocumentDto.ReadinessRes;
import com.back.handover.api.HandoverDocumentDto.UnexplainedFileRes;
import com.back.handover.application.HandoverDocumentQueries.DraftState;
import com.back.handover.domain.ChecklistRules;
import com.back.handover.domain.DocumentModule;
import com.back.handover.domain.ModuleCatalog;
import com.back.handover.domain.ModuleValues;
import com.back.space.application.SpaceAccessPolicy;
import com.back.space.application.SpaceAccessPolicy.Action;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 시작 전 확인 (정책 9.4). 문서가 없거나, 필수 항목이 비었거나, 빈 모듈이 있거나, 누락 파일이 있으면 시작할 수 없다.
 * 점검 목록(별표 2)은 경고일 뿐 시작을 막지 않는다. 휴지통에 있는 항목은 누락 대상도, 첨부 수에도 들지 않는다.
 */
@Service
@Transactional(readOnly = true)
@RequiredArgsConstructor
public class HandoverReadinessServiceImpl implements HandoverReadinessService {

    private final HandoverDocumentQueries queries;
    private final SpaceAccessPolicy accessPolicy;

    @Override
    public ReadinessRes readiness(long userId, long spaceId) {
        accessPolicy.checkAndGet(userId, spaceId, Action.DOCUMENT_READ);
        return evaluate(spaceId);
    }

    @Override
    public ReadinessRes evaluate(long spaceId) {
        Optional<DraftState> found = queries.draftState(spaceId);
        if (found.isEmpty()) {
            List<UnexplainedFileRes> unexplained = queries.unexplainedFiles(spaceId, null);
            return new ReadinessRes(false, new BlockingRes(true, List.of(), List.of(), unexplained), List.of());
        }
        DraftState draft = found.get();
        List<MissingFieldRes> missingRequired = new ArrayList<>();
        List<UUID> emptyModules = new ArrayList<>();
        for (DocumentModule module : draft.modules()) {
            if (!ModuleValues.hasContent(module)) {
                emptyModules.add(module.id());
            }
            ModuleCatalog.spec(module.type()).fields().stream()
                    .filter(field -> field.required() && !ModuleValues.isFilled(module.data(), field.key()))
                    .forEach(field -> missingRequired.add(new MissingFieldRes(module.id(), module.type(), field.key())));
        }
        List<UnexplainedFileRes> unexplained = queries.unexplainedFiles(spaceId, draft.documentId());
        List<ChecklistItemRes> warnings = ChecklistRules.evaluate(draft.modules(), draft.activeAttachmentCounts())
                .stream().map(rule -> new ChecklistItemRes(rule.no(), rule.code(), rule.message())).toList();
        boolean ready = missingRequired.isEmpty() && emptyModules.isEmpty() && unexplained.isEmpty();
        return new ReadinessRes(ready, new BlockingRes(false, missingRequired, emptyModules, unexplained), warnings);
    }
}
