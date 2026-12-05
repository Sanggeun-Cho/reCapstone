package com.back.handover.application;

import com.back.common.error.BusinessException;
import com.back.common.error.ErrorCode;
import com.back.handover.api.HandoverDocumentDto;
import com.back.handover.api.HandoverDocumentDto.ChecklistItemRes;
import com.back.handover.api.HandoverDocumentDto.FieldRes;
import com.back.handover.api.HandoverDocumentDto.ModuleTypeRes;
import com.back.handover.api.HandoverDocumentDto.OptionRes;
import com.back.handover.domain.ChecklistRules;
import com.back.handover.domain.DocumentSnapshot;
import com.back.handover.domain.DocumentStatus;
import com.back.handover.domain.ModuleCatalog;
import com.back.handover.query.HandoverDocumentQueryMapper.DocumentRow;
import com.back.space.application.SpaceAccessPolicy;
import com.back.space.application.SpaceAccessPolicy.Action;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 인수인계서 조회 (정책 9.1, 9.2, 9.5). 문서는 OWNER와 담당자만 본다. 인수자는 스페이스를 볼 수 있어도 문서는 못 보며,
 * 인수자가 받을 내용은 S5에서 인계 시작 시점의 스냅샷으로 준다.
 */
@Service
@Transactional(readOnly = true)
@RequiredArgsConstructor
public class HandoverDocumentQueryServiceImpl implements HandoverDocumentQueryService {

    private static final HandoverDocumentDto.ModuleTypesRes MODULE_TYPES = new HandoverDocumentDto.ModuleTypesRes(
            ModuleCatalog.all().stream().map(HandoverDocumentQueryServiceImpl::moduleType).toList(),
            ChecklistRules.definitions().stream()
                    .map(rule -> new ChecklistItemRes(rule.no(), rule.code(), rule.message())).toList());

    private final HandoverDocumentQueries queries;
    private final SpaceAccessPolicy accessPolicy;
    private final DocumentContentCodec codec;

    @Override
    public HandoverDocumentDto.ModuleTypesRes moduleTypes() {
        return MODULE_TYPES;
    }

    @Override
    public HandoverDocumentDto.ListRes list(long userId, long spaceId) {
        accessPolicy.checkAndGet(userId, spaceId, Action.DOCUMENT_READ);
        return queries.list(spaceId);
    }

    @Override
    public HandoverDocumentDto.CurrentRes current(long userId, long spaceId) {
        accessPolicy.checkAndGet(userId, spaceId, Action.DOCUMENT_READ);
        return queries.current(queries.draft(spaceId)
                .orElseThrow(() -> new BusinessException(ErrorCode.HANDOVER_DOCUMENT_NOT_CREATED)));
    }

    /**
     * 스페이스를 볼 수 있어도 문서를 볼 수 없는 사람(인수자)에게는 문서가 있는지도 알리지 않으려고 404로 답한다.
     */
    @Override
    public Object detail(long userId, long spaceId, long documentId) {
        SpaceAccessPolicy.Target target = accessPolicy.checkAndGet(userId, spaceId, Action.READ);
        if (!accessPolicy.can(userId, target, Action.DOCUMENT_READ)) {
            throw new BusinessException(ErrorCode.HANDOVER_DOCUMENT_NOT_FOUND);
        }
        DocumentRow document = queries.document(spaceId, documentId)
                .orElseThrow(() -> new BusinessException(ErrorCode.HANDOVER_DOCUMENT_NOT_FOUND));
        if (document.status() == DocumentStatus.DRAFT) {
            return queries.current(document);
        }
        return new HandoverDocumentDto.FrozenRes(document.id(), document.title(), document.status(),
                document.frozenAt(), document.frozenReason(),
                new HandoverDocumentDto.PersonRes(document.authorName(), document.authorWithdrawn()),
                codec.read(document.snapshot(), DocumentSnapshot.class));
    }

    private static ModuleTypeRes moduleType(ModuleCatalog.ModuleSpec spec) {
        return new ModuleTypeRes(spec.type(), spec.label(), spec.description(), spec.repeatable(), spec.deletable(),
                spec.defaultModule(), spec.notice(), spec.fields().stream()
                .map(field -> new FieldRes(field.key(), field.label(), field.type(), field.required(), field.title(),
                        field.maxLength(), field.min(), field.max(), field.scale(), field.unit(), field.format(),
                        field.options().stream().map(option -> new OptionRes(option.code(), option.label())).toList(),
                        field.hint(), field.example()))
                .toList());
    }
}
