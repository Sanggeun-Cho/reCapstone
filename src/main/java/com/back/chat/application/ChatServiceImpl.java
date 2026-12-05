package com.back.chat.application;

import com.back.chat.ChatProperties;
import com.back.chat.api.ChatDto;
import com.back.chat.application.ChatPromptBuilder.Material;
import com.back.chat.application.ChatQueries.StoredSource;
import com.back.chat.domain.ChatMessage;
import com.back.chat.domain.ChatMessageRepository;
import com.back.common.error.BusinessException;
import com.back.common.error.ErrorCode;
import com.back.space.application.SpaceAccessPolicy;
import com.back.space.application.SpaceAccessPolicy.Action;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

@Service
@Transactional(readOnly = true)
@RequiredArgsConstructor
public class ChatServiceImpl implements ChatService {

    /** 반영된 자료가 하나도 없을 때의 정해진 답 (모델을 부르지 않는다) */
    static final String NO_MATERIAL_ANSWER =
            "참고할 자료가 아직 없습니다. 스페이스에 파일을 올리거나 인수인계서를 작성한 뒤 다시 질문해 주세요.";

    private final SpaceAccessPolicy accessPolicy;
    private final ChatQueries queries;
    private final ChatMessageRepository messageRepository;
    private final ChatPromptBuilder promptBuilder;
    private final OpenAiCompatibleClient client;
    private final ChatProperties properties;
    private final TransactionTemplate transactionTemplate;

    /**
     * 모델 호출(최대 {@code app.chat.timeout}) 동안 DB 커넥션을 쥐지 않도록 트랜잭션 밖에서 처리하고,
     * 성공했을 때만 기록을 저장한다(저장은 저장소의 짧은 트랜잭션). 인계 잠금과 관계없다 (정책 6.1 제1항).
     */
    @Override
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public ChatDto.MessageRes ask(long userId, long spaceId, ChatDto.AskReq req) {
        accessPolicy.checkAndGet(userId, spaceId, Action.CHAT);
        String question = req.question();
        if (question.length() > properties.questionMax()) {
            throw new BusinessException(ErrorCode.INVALID_INPUT,
                    "질문은 " + properties.questionMax() + "자까지 쓸 수 있습니다. 질문을 줄여 다시 해 주세요.");
        }

        ChatQueries.Retrieval retrieval = queries.retrieve(spaceId, client.embed(List.of(question)).getFirst(),
                properties.topK());
        List<StoredSource> sources = retrieval.sources();
        List<Material> materials = retrieval.materials();
        String answer;
        if (materials.isEmpty()) {
            answer = NO_MATERIAL_ANSWER;
            sources = List.of();
        } else {
            answer = client.answer(promptBuilder.build(question, materials, history(spaceId, userId)));
        }

        List<StoredSource> saved = sources;
        String reply = answer;
        ChatMessage message = transactionTemplate.execute(status -> {
            // 모델 호출 중에 담당자가 바뀌었거나 스페이스가 지워졌으면 저장하지 않는다. 스페이스 행을 잠가
            // 인계 완료·긴급 재지정(리셋)과 순서를 정한다: 리셋이 먼저면 여기서 거부되고, 저장이 먼저면 리셋이 지운다
            accessPolicy.checkAndLock(userId, spaceId, Action.CHAT);
            return messageRepository.save(ChatMessage.of(spaceId, userId, question, reply, queries.toJson(saved)));
        });
        return new ChatDto.MessageRes(message.getId(), question, answer, queries.resolve(spaceId, sources),
                message.getCreatedAt());
    }

    /** 같은 스페이스에서 본인이 최근에 나눈 대화. 오래된 것부터. 리셋된 기록은 빠진다 (정책 6.1 제5항, 6.3 제2항) */
    private List<ChatPrompt.Turn> history(long spaceId, long userId) {
        return messageRepository
                .findBySpaceIdAndUserIdOrderByIdDesc(spaceId, userId, Limit.of(properties.contextSize())).stream()
                .map(message -> new ChatPrompt.Turn(message.getQuestion(), message.getAnswer()))
                .toList()
                .reversed();
    }
}
