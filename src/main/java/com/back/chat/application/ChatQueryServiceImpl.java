package com.back.chat.application;

import com.back.chat.api.ChatDto;
import com.back.chat.application.ChatQueries.Resolved;
import com.back.chat.application.ChatQueries.StoredSource;
import com.back.chat.query.ChatQueryMapper.MessageRow;
import com.back.common.api.PageDto;
import com.back.space.application.SpaceAccessPolicy;
import com.back.space.application.SpaceAccessPolicy.Action;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
@RequiredArgsConstructor
public class ChatQueryServiceImpl implements ChatQueryService {

    private final SpaceAccessPolicy accessPolicy;
    private final ChatQueries queries;

    @Override
    public PageDto.CursorRes<ChatDto.MessageRes> history(long userId, long spaceId, @Nullable Long cursor,
            int size) {
        accessPolicy.checkAndGet(userId, spaceId, Action.CHAT);
        List<MessageRow> rows = queries.messages(spaceId, userId, cursor, size + 1);
        PageDto.CursorRes<MessageRow> page = PageDto.CursorRes.of(rows, size, MessageRow::id);

        List<List<StoredSource>> stored = page.items().stream().map(row -> queries.fromJson(row.sources())).toList();
        Resolved resolved = queries.lookup(spaceId,
                stored.stream().filter(Objects::nonNull).flatMap(List::stream).toList());
        List<ChatDto.MessageRes> items = new ArrayList<>();
        for (int i = 0; i < page.items().size(); i++) {
            MessageRow row = page.items().get(i);
            items.add(new ChatDto.MessageRes(row.id(), row.question(), row.answer(),
                    stored.get(i) == null ? null : queries.resolve(stored.get(i), resolved), row.createdAt()));
        }
        Collections.reverse(items);
        return new PageDto.CursorRes<>(List.copyOf(items), page.nextCursor());
    }

    @Override
    public ChatDto.KnowledgeRes knowledge(long userId, long spaceId) {
        accessPolicy.checkAndGet(userId, spaceId, Action.CHAT);
        return queries.knowledge(spaceId);
    }
}
