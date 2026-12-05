package com.back.handover.domain;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ObjectNode;

/**
 * 모듈 항목 값을 읽는 규칙. 없거나 null이거나 공백만 있는 글은 빈 값이다 (별표 1).
 * 기간은 시작과 끝이 모두 있어야 채운 값이다.
 */
public final class ModuleValues {

    private ModuleValues() {
    }

    public static boolean isFilled(JsonNode value) {
        if (value == null || value.isNull() || value.isMissingNode()) {
            return false;
        }
        if (value.isString()) {
            return !value.stringValue().isBlank();
        }
        if (value.isObject()) {
            return isFilled(value.get("start")) && isFilled(value.get("end"));
        }
        return true;
    }

    public static boolean isFilled(ObjectNode data, String key) {
        return data != null && isFilled(data.get(key));
    }

    /** 채운 글 값. 비었거나 글이 아니면 null */
    public static String text(ObjectNode data, String key) {
        if (!isFilled(data, key)) {
            return null;
        }
        JsonNode value = data.get(key);
        return value.isString() ? value.stringValue() : null;
    }

    /** 항목이 하나라도 채워져 있는지. 첨부만 있는 모듈은 빈 모듈이다 (정책 9.4 제1항, 9.2 제8항). */
    public static boolean hasContent(DocumentModule module) {
        return ModuleCatalog.spec(module.type()).fields().stream()
                .anyMatch(field -> isFilled(module.data(), field.key()));
    }
}
