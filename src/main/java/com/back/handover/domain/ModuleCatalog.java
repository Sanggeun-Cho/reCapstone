package com.back.handover.domain;

import java.math.BigDecimal;
import java.util.List;

/** 모듈 종류와 항목 메타데이터의 정본 (별표 1). */
public final class ModuleCatalog {

    private ModuleCatalog() {
    }

    public static List<ModuleSpec> all() {
        throw new UnsupportedOperationException("S4 구현 전");
    }

    public static ModuleSpec spec(ModuleType type) {
        throw new UnsupportedOperationException("S4 구현 전");
    }

    public record ModuleSpec(ModuleType type, String label, String description, boolean repeatable,
            boolean deletable, boolean defaultModule, String notice, List<FieldSpec> fields) {
    }

    public record FieldSpec(String key, String label, FieldType type, boolean required, boolean title,
            Integer maxLength, BigDecimal min, BigDecimal max, Integer scale, String unit, String format,
            List<OptionSpec> options, String hint, String example) {
    }

    public record OptionSpec(String code, String label) {
    }
}
