package com.back.handover.domain;

import java.util.UUID;
import tools.jackson.databind.node.ObjectNode;

/** 저장된 모듈 하나. {@code data}는 형식 검증을 통과한 항목 값이다. */
public record DocumentModule(UUID id, ModuleType type, ObjectNode data) {
}
