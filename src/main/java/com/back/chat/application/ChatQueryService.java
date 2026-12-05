package com.back.chat.application;

import com.back.chat.api.ChatDto;
import com.back.common.api.PageDto;
import org.jspecify.annotations.Nullable;

/** 챗봇 대화 기록과 자료 반영 상태 조회 (정책 6.2 제2항, 6.3) */
public interface ChatQueryService {

    int MAX_PAGE_SIZE = 50;

    /** 본인의 대화 기록. 최신부터 거슬러 올라가는 커서이고, 한 페이지 안에서는 오래된 것부터 */
    PageDto.CursorRes<ChatDto.MessageRes> history(long userId, long spaceId, @Nullable Long cursor, int size);

    ChatDto.KnowledgeRes knowledge(long userId, long spaceId);
}
