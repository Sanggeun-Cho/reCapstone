package com.back.chat.application;

import com.back.chat.api.ChatDto;

/** 챗봇 질문 (정책 6.1) */
public interface ChatService {

    /**
     * 담당자의 질문에 스페이스 자료만 근거로 답하고 기록을 남긴다. 모델 호출이 실패하면 기록을 남기지 않고
     * {@link ChatModelException}을 던진다.
     */
    ChatDto.MessageRes ask(long userId, long spaceId, ChatDto.AskReq req);
}
