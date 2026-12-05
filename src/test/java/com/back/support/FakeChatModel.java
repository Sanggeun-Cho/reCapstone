package com.back.support;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.MessageType;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.Prompt;

/**
 * 채팅 모델 대역. 받은 프롬프트를 기록하고, 정해 둔 답이나 오류를 낸다. 외부 모델을 부르지 않는다 (정책 6.4 자동 테스트).
 */
public class FakeChatModel implements ChatModel {

    public static final String DEFAULT_ANSWER = "자료에 따르면 정해 둔 답변입니다.";

    private final List<Prompt> prompts = new CopyOnWriteArrayList<>();
    private volatile String answer = DEFAULT_ANSWER;
    private volatile RuntimeException failure;
    private volatile Runnable duringCall;

    @Override
    public ChatResponse call(Prompt prompt) {
        prompts.add(prompt);
        if (duringCall != null) {
            duringCall.run();
        }
        if (failure != null) {
            throw failure;
        }
        return new ChatResponse(List.of(new Generation(new AssistantMessage(answer))));
    }

    public void answer(String answer) {
        this.answer = answer;
    }

    /** 다음 호출부터 이 예외를 던진다 */
    public void fail(RuntimeException failure) {
        this.failure = failure;
    }

    /** 답변을 만드는 동안(모델 호출 중) 할 일. 호출 중에 다른 요청이 끼어드는 경합을 흉내 낸다 */
    public void duringCall(Runnable action) {
        this.duringCall = action;
    }

    public void reset() {
        prompts.clear();
        duringCall = null;
        answer = DEFAULT_ANSWER;
        failure = null;
    }

    public int calls() {
        return prompts.size();
    }

    public Prompt last() {
        if (prompts.isEmpty()) {
            throw new AssertionError("채팅 모델이 호출되지 않았다");
        }
        return prompts.getLast();
    }

    public List<Message> lastMessages() {
        return last().getInstructions();
    }

    /** 마지막 프롬프트의 시스템 메시지 */
    public String lastSystem() {
        return textOf(MessageType.SYSTEM);
    }

    /** 마지막 프롬프트의 마지막 사용자 메시지(자료와 질문) */
    public String lastUser() {
        List<Message> users = lastMessages().stream().filter(m -> m.getMessageType() == MessageType.USER).toList();
        return users.isEmpty() ? "" : users.getLast().getText();
    }

    /** 마지막 프롬프트의 모든 메시지 내용을 이은 것 */
    public String lastAll() {
        StringBuilder all = new StringBuilder();
        for (Message message : lastMessages()) {
            all.append(message.getText()).append('\n');
        }
        return all.toString();
    }

    private String textOf(MessageType type) {
        StringBuilder text = new StringBuilder();
        for (Message message : lastMessages()) {
            if (message.getMessageType() == type) {
                text.append(message.getText());
            }
        }
        return text.toString();
    }
}
