package com.back.common.text;

/** 그룹·스페이스 이름 규칙 (정책 2.1 제1항, 3.1). */
public final class NameRules {

    private NameRules() {
    }

    /** 이름 앞뒤의 공백을 지운다. */
    public static String trim(String name) {
        return name.strip();
    }
}
