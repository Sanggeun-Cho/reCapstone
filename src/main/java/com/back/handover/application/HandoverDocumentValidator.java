package com.back.handover.application;

import com.back.handover.api.HandoverDocumentDto;
import java.util.List;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

/** 작성 중 저장의 형식 검증 (정책 9.2 제6항, 제7항). 필수 항목은 보지 않는다. */
@Component
public class HandoverDocumentValidator {

    public static final int MAX_CONTENT_BYTES = 512 * 1024;

    private final JsonMapper jsonMapper;

    public HandoverDocumentValidator(JsonMapper jsonMapper) {
        this.jsonMapper = jsonMapper;
    }

    public List<Violation> violations(HandoverDocumentDto.SaveReq req) {
        throw new UnsupportedOperationException("S4 구현 전");
    }

    public void validate(HandoverDocumentDto.SaveReq req) {
        throw new UnsupportedOperationException("S4 구현 전");
    }

    /** 저장할 모듈 내용(직렬화한 jsonb)의 바이트 수 */
    public long contentSize(List<HandoverDocumentDto.ModuleReq> modules) {
        throw new UnsupportedOperationException("S4 구현 전");
    }

    public record Violation(String path, Reason reason, String message) {
    }

    public enum Reason {
        TOO_LONG, OUT_OF_RANGE, NOT_INTEGER, TOO_MANY_DECIMALS, INVALID_OPTION, INVALID_DATE, INVALID_RANGE,
        INVALID_URL, INVALID_EMAIL, INVALID_TYPE, UNKNOWN_FIELD, UNKNOWN_MODULE_TYPE, INVALID_MODULE_ID,
        DUPLICATE_MODULE_ID, OVERVIEW_COUNT, TOO_MANY_MODULES, INVALID_TITLE, EXCLUSION_REASON_REQUIRED,
        EXCLUSION_NOT_FILE
    }
}
