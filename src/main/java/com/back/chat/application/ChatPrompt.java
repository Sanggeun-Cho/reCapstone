package com.back.chat.application;

import java.util.List;

/**
 * 모델에 보낼 프롬프트. 시스템 원칙, 맥락으로 넣는 최근 대화, 자료와 질문을 담은 사용자 메시지다.
 *
 * @param system 시스템 원칙 ({@code prompts/chat-system.st})
 * @param history 본인의 최근 대화. 오래된 것부터
 * @param user 구분자로 감싼 자료와 질문
 */
public record ChatPrompt(String system, List<Turn> history, String user) {

    /** 이전 대화 한 번 */
    public record Turn(String question, String answer) {
    }
}
