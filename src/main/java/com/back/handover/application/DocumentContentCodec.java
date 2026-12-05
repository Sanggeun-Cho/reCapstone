package com.back.handover.application;

import com.back.handover.api.HandoverDocumentDto;
import com.back.handover.domain.DocumentModule;
import com.back.handover.domain.ModuleCatalog;
import com.back.handover.domain.ModuleCatalog.FieldSpec;
import com.back.handover.domain.ModuleType;
import com.back.handover.domain.ModuleValues;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

/**
 * 모듈 내용과 jsonb 문자열 사이의 변환. 저장하는 {@code data}에는 채운 항목만 두고(공백만 있는 값은 빈 값),
 * 응답과 스냅샷의 {@code data}에는 모든 항목 키를 두고 빈 항목은 null로 채운다.
 */
@Component
public class DocumentContentCodec {

    private final JsonMapper jsonMapper;

    public DocumentContentCodec(JsonMapper jsonMapper) {
        this.jsonMapper = jsonMapper;
    }

    /** 형식 검증을 통과한 모듈을 저장 형태로 바꾼다. */
    public List<DocumentModule> normalize(List<HandoverDocumentDto.ModuleReq> modules) {
        List<DocumentModule> result = new ArrayList<>();
        for (HandoverDocumentDto.ModuleReq module : modules) {
            ModuleType type = ModuleType.valueOf(module.type());
            result.add(new DocumentModule(UUID.fromString(module.id()), type, compact(type, module.data())));
        }
        return result;
    }

    /** 채운 항목만 카탈로그 순서대로 남긴다. */
    public ObjectNode compact(ModuleType type, JsonNode data) {
        ObjectNode compact = jsonMapper.createObjectNode();
        if (data == null || !data.isObject()) {
            return compact;
        }
        for (FieldSpec field : ModuleCatalog.spec(type).fields()) {
            JsonNode value = data.get(field.key());
            if (ModuleValues.isFilled(value)) {
                compact.set(field.key(), value.deepCopy());
            }
        }
        return compact;
    }

    /** 모든 항목 키를 카탈로그 순서대로 두고 빈 항목은 null로 채운다. */
    public ObjectNode expand(DocumentModule module) {
        ObjectNode expanded = jsonMapper.createObjectNode();
        for (FieldSpec field : ModuleCatalog.spec(module.type()).fields()) {
            JsonNode value = module.data().get(field.key());
            if (ModuleValues.isFilled(value)) {
                expanded.set(field.key(), value.deepCopy());
            } else {
                expanded.putNull(field.key());
            }
        }
        return expanded;
    }

    /** 빈 문서의 기본 모듈 7개 (정책 9.2 제3항). 모듈 id는 새로 만든다. */
    public List<DocumentModule> blankModules() {
        return ModuleCatalog.defaultModules().stream()
                .map(type -> new DocumentModule(UUID.randomUUID(), type, jsonMapper.createObjectNode()))
                .toList();
    }

    public String toJson(List<DocumentModule> modules) {
        ArrayNode array = jsonMapper.createArrayNode();
        for (DocumentModule module : modules) {
            ObjectNode node = array.addObject();
            node.put("id", module.id().toString());
            node.put("type", module.type().name());
            node.set("data", module.data());
        }
        return jsonMapper.writeValueAsString(array);
    }

    public List<DocumentModule> fromJson(String content) {
        List<DocumentModule> modules = new ArrayList<>();
        for (JsonNode node : jsonMapper.readTree(content)) {
            modules.add(new DocumentModule(UUID.fromString(node.get("id").asString()),
                    ModuleType.valueOf(node.get("type").asString()), (ObjectNode) node.get("data")));
        }
        return modules;
    }

    public String write(Object value) {
        return jsonMapper.writeValueAsString(value);
    }

    public <T> T read(String json, Class<T> type) {
        return jsonMapper.readValue(json, type);
    }
}
