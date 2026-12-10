package com.back.operator.application;

import com.back.operator.OperatorProperties;
import jakarta.persistence.EntityManager;
import java.time.Instant;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Component
@RequiredArgsConstructor
public class OperationLogPurgeImpl implements OperationLogPurge {

    private final EntityManager em;
    private final OperatorProperties properties;

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public int deleteExpired(Instant now) {
        return em.createNativeQuery("DELETE FROM operation_log WHERE occurred_at <= :cutoff")
                .setParameter("cutoff", now.minus(properties.logRetention()))
                .executeUpdate();
    }
}
