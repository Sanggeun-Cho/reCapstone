package com.back.support;

import com.back.handover.event.HandoverDocumentChanged;
import com.back.handover.event.HandoverDocumentFrozen;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import org.springframework.transaction.event.TransactionalEventListener;

/** 커밋된 트랜잭션의 인수인계서 이벤트만 기록한다. 롤백되면 기록되지 않는다 (EVT-01). */
public class AfterCommitEvents {

    private final List<Object> events = new CopyOnWriteArrayList<>();

    @TransactionalEventListener
    void on(HandoverDocumentChanged event) {
        events.add(event);
    }

    @TransactionalEventListener
    void on(HandoverDocumentFrozen event) {
        events.add(event);
    }

    public <T> List<T> of(Class<T> type) {
        return events.stream().filter(type::isInstance).map(type::cast).toList();
    }

    public void reset() {
        events.clear();
    }
}
