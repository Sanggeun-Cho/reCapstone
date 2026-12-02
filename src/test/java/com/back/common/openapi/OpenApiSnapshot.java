package com.back.common.openapi;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.TreeSet;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.SerializationFeature;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.JsonNodeFactory;
import tools.jackson.databind.node.ObjectNode;

/**
 * 저장소에 둔 OpenAPI 계약 스냅샷({@code docs/openapi.json})을 읽고, 쓰고, 비교한다.
 * 키를 정렬하고 LF 줄바꿈으로 써서 PR diff에 계약 변경만 드러나게 한다.
 */
final class OpenApiSnapshot {

    static final Path FILE = Path.of("docs", "openapi.json");
    static final String UPDATE_PROPERTY = "updateOpenApi";
    static final String UPDATE_COMMAND = "./gradlew test -P" + UPDATE_PROPERTY;

    private static final int MAX_REPORTED_PATHS = 20;
    private static final JsonMapper MAPPER = JsonMapper.builder().enable(SerializationFeature.INDENT_OUTPUT).build();

    private OpenApiSnapshot() {
    }

    static JsonNode parse(String json) {
        return sorted(MAPPER.readTree(json));
    }

    static Optional<JsonNode> read() throws IOException {
        if (!Files.exists(FILE)) {
            return Optional.empty();
        }
        return Optional.of(parse(Files.readString(FILE, StandardCharsets.UTF_8)));
    }

    static void write(JsonNode document) throws IOException {
        Files.createDirectories(FILE.getParent());
        String json = MAPPER.writeValueAsString(sorted(document)).replace("\r\n", "\n") + "\n";
        Files.writeString(FILE, json, StandardCharsets.UTF_8);
    }

    static boolean updateRequested() {
        return Boolean.getBoolean(UPDATE_PROPERTY);
    }

    /**
     * 두 문서가 다르면 달라진 JSON 경로와 갱신 방법을 담은 메시지를 돌려준다.
     */
    static Optional<String> compare(JsonNode expected, JsonNode actual) {
        List<String> differences = new ArrayList<>();
        diff("$", expected, actual, differences);
        if (differences.isEmpty()) {
            return Optional.empty();
        }
        StringBuilder message = new StringBuilder()
                .append("OpenAPI 계약이 스냅샷(").append(FILE.toString().replace('\\', '/')).append(")과 다릅니다. ")
                .append("의도한 변경이면 `").append(UPDATE_COMMAND).append("`로 스냅샷을 갱신해 같은 PR에 올리세요.\n")
                .append("달라진 경로:\n");
        differences.stream().limit(MAX_REPORTED_PATHS).forEach(path -> message.append("  - ").append(path).append('\n'));
        if (differences.size() > MAX_REPORTED_PATHS) {
            message.append("  … 외 ").append(differences.size() - MAX_REPORTED_PATHS).append("곳\n");
        }
        return Optional.of(message.toString());
    }

    private static void diff(String path, JsonNode expected, JsonNode actual, List<String> differences) {
        if (expected == null || actual == null) {
            differences.add(path + (expected == null ? " (추가됨)" : " (삭제됨)"));
            return;
        }
        if (expected.isObject() && actual.isObject()) {
            TreeSet<String> names = new TreeSet<>(expected.propertyNames());
            names.addAll(actual.propertyNames());
            for (String name : names) {
                diff(path + "['" + name + "']", expected.get(name), actual.get(name), differences);
            }
            return;
        }
        if (expected.isArray() && actual.isArray() && expected.size() == actual.size()) {
            for (int i = 0; i < expected.size(); i++) {
                diff(path + "[" + i + "]", expected.get(i), actual.get(i), differences);
            }
            return;
        }
        if (!expected.equals(actual)) {
            differences.add(path);
        }
    }

    private static JsonNode sorted(JsonNode node) {
        if (node.isObject()) {
            ObjectNode result = JsonNodeFactory.instance.objectNode();
            new TreeSet<>(node.propertyNames()).forEach(name -> result.set(name, sorted(node.get(name))));
            return result;
        }
        if (node.isArray()) {
            ArrayNode result = JsonNodeFactory.instance.arrayNode();
            node.forEach(element -> result.add(sorted(element)));
            return result;
        }
        return node;
    }
}
