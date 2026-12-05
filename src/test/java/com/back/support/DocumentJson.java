package com.back.support;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

/**
 * 인수인계서 저장 요청 본문을 만드는 도우미. 조회 응답을 저장 요청 형태로 바꾼 뒤 고쳐 보낸다.
 * <pre>{@code DocumentJson doc = DocumentJson.from(body).set(1, "name", "월 정산").attach(1, f1);}</pre>
 */
public final class DocumentJson {

    public static final JsonMapper JSON = JsonMapper.builder().build();

    private final ObjectNode root;

    private DocumentJson(ObjectNode root) {
        this.root = root;
    }

    /** 작성 중 문서 응답을 저장 요청 {version, title, modules[{id, type, data, attachments}], exclusions[{itemId, reason}]}으로 바꾼다. */
    public static DocumentJson from(String responseBody) {
        JsonNode response = JSON.readTree(responseBody);
        ObjectNode root = JSON.createObjectNode();
        root.put("version", response.get("version").asLong());
        root.put("title", response.get("title").asString());
        ArrayNode modules = root.putArray("modules");
        for (JsonNode module : response.get("modules")) {
            ObjectNode copy = modules.addObject();
            copy.put("id", module.get("id").asString());
            copy.put("type", module.get("type").asString());
            copy.set("data", module.get("data").deepCopy());
            ArrayNode attachments = copy.putArray("attachments");
            for (JsonNode attachment : module.get("attachments")) {
                attachments.add(attachment.get("itemId").asLong());
            }
        }
        ArrayNode exclusions = root.putArray("exclusions");
        for (JsonNode exclusion : response.get("exclusions")) {
            exclusions.addObject().put("itemId", exclusion.get("itemId").asLong())
                    .put("reason", exclusion.get("reason").asString());
        }
        return new DocumentJson(root);
    }

    public long version() {
        return root.get("version").asLong();
    }

    public DocumentJson version(long version) {
        root.put("version", version);
        return this;
    }

    public DocumentJson title(String title) {
        root.put("title", title);
        return this;
    }

    public int size() {
        return modules().size();
    }

    public String id(int index) {
        return module(index).get("id").asString();
    }

    public String type(int index) {
        return module(index).get("type").asString();
    }

    public ObjectNode data(int index) {
        return (ObjectNode) module(index).get("data");
    }

    /** 항목 값을 넣는다. 값은 문자열, 숫자, 불리언, null, JsonNode. */
    public DocumentJson set(int index, String key, Object value) {
        data(index).set(key, node(value));
        return this;
    }

    /** 모듈의 항목을 통째로 바꾼다. */
    public DocumentJson replaceData(int index, ObjectNode data) {
        module(index).set("data", data.deepCopy());
        return this;
    }

    public DocumentJson attach(int index, long itemId) {
        ((ArrayNode) module(index).get("attachments")).add(itemId);
        return this;
    }

    public DocumentJson clearAttachments(int index) {
        module(index).putArray("attachments");
        return this;
    }

    public DocumentJson exclude(long itemId, String reason) {
        ((ArrayNode) root.get("exclusions")).addObject().put("itemId", itemId).put("reason", reason);
        return this;
    }

    public DocumentJson clearExclusions() {
        root.putArray("exclusions");
        return this;
    }

    /** 새 id로 모듈을 덧붙이고 그 위치를 돌려준다. */
    public int add(String type, ObjectNode data) {
        ObjectNode module = modules().addObject();
        module.put("id", UUID.randomUUID().toString());
        module.put("type", type);
        module.set("data", data.deepCopy());
        module.putArray("attachments");
        return modules().size() - 1;
    }

    public DocumentJson remove(String moduleId) {
        ArrayNode modules = modules();
        for (int i = 0; i < modules.size(); i++) {
            if (modules.get(i).get("id").asString().equals(moduleId)) {
                modules.remove(i);
                return this;
            }
        }
        throw new IllegalArgumentException("없는 모듈 " + moduleId);
    }

    public DocumentJson confirm(String... moduleIds) {
        ArrayNode confirm = root.putArray("confirmDeletedModuleIds");
        for (String id : moduleIds) {
            confirm.add(id);
        }
        return this;
    }

    public List<String> ids() {
        List<String> ids = new ArrayList<>();
        modules().forEach(module -> ids.add(module.get("id").asString()));
        return ids;
    }

    public String json() {
        return JSON.writeValueAsString(root);
    }

    public DocumentJson copy() {
        return new DocumentJson(root.deepCopy());
    }

    private ArrayNode modules() {
        return (ArrayNode) root.get("modules");
    }

    private ObjectNode module(int index) {
        return (ObjectNode) modules().get(index);
    }

    /** 키·값 쌍으로 항목 객체를 만든다. */
    public static ObjectNode data(Object... keyValues) {
        ObjectNode data = JSON.createObjectNode();
        for (int i = 0; i < keyValues.length; i += 2) {
            data.set((String) keyValues[i], node(keyValues[i + 1]));
        }
        return data;
    }

    public static JsonNode node(Object value) {
        return value instanceof JsonNode json ? json : JSON.valueToTree(value);
    }
}
