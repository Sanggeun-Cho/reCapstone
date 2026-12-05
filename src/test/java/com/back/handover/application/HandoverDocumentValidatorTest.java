package com.back.handover.application;

import static com.back.support.DocumentJson.JSON;
import static com.back.support.DocumentJson.data;
import static com.back.support.DocumentJson.node;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.back.common.error.BusinessException;
import com.back.handover.api.HandoverDocumentDto;
import com.back.handover.application.HandoverDocumentValidator.Reason;
import com.back.handover.application.HandoverDocumentValidator.Violation;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

/**
 * 작성 중 저장의 형식 검증 (정책 9.2 제6항·제7항, 별표 1). 요청은 업무 개요 모듈(modules[0]) 뒤에 검사할 모듈(modules[1])을 둔다.
 */
class HandoverDocumentValidatorTest {

    private final HandoverDocumentValidator validator = new HandoverDocumentValidator(JSON);

    private static ObjectNode module(String type, ObjectNode data) {
        ObjectNode module = JSON.createObjectNode();
        module.put("id", UUID.randomUUID().toString());
        module.put("type", type);
        module.set("data", data);
        module.putArray("attachments");
        return module;
    }

    private static ObjectNode overview() {
        return module("OVERVIEW", JSON.createObjectNode());
    }

    private static HandoverDocumentDto.SaveReq request(String title, List<ObjectNode> modules) {
        ObjectNode root = JSON.createObjectNode();
        root.put("version", 0);
        root.put("title", title);
        ArrayNode array = root.putArray("modules");
        modules.forEach(array::add);
        root.putArray("exclusions");
        return JSON.treeToValue(root, HandoverDocumentDto.SaveReq.class);
    }

    /** 업무 개요 + {@code type} 모듈 하나. 그 모듈의 {@code key}에 {@code value}를 넣는다. */
    private static HandoverDocumentDto.SaveReq field(String type, String key, Object value) {
        return request("인수인계서", List.of(overview(), module(type, data(key, node(value)))));
    }

    private List<Violation> violations(HandoverDocumentDto.SaveReq req) {
        return validator.violations(req);
    }

    private void assertPass(HandoverDocumentDto.SaveReq req) {
        assertThat(violations(req)).isEmpty();
    }

    private void assertViolation(HandoverDocumentDto.SaveReq req, Reason reason, String path) {
        assertThat(violations(req)).extracting(Violation::reason, Violation::path).containsExactly(
                org.assertj.core.groups.Tuple.tuple(reason, path));
        assertThat(violations(req).getFirst().message()).as("항목별 사용자 문구").isNotBlank();
    }

    @Test
    @DisplayName("VAL-01: ROUTINE_TASK.name 100자는 통과, 101자는 TOO_LONG (path modules[1].data.name)")
    void shortTextLength() {
        assertPass(field("ROUTINE_TASK", "name", "가".repeat(100)));
        assertViolation(field("ROUTINE_TASK", "name", "가".repeat(101)), Reason.TOO_LONG, "modules[1].data.name");
    }

    @Test
    @DisplayName("VAL-02: LONG_TEXT 5000자 항목(ROUTINE_TASK.procedure)은 5000자 통과, 5001자 TOO_LONG")
    void longTextLength() {
        assertPass(field("ROUTINE_TASK", "procedure", "a".repeat(5000)));
        assertViolation(field("ROUTINE_TASK", "procedure", "a".repeat(5001)), Reason.TOO_LONG,
                "modules[1].data.procedure");
    }

    @Test
    @DisplayName("VAL-03: 길이는 글자 수(코드 포인트)로 센다. 이모지 50개 + 한글 50자는 100자")
    void codePoints() {
        String hundred = "😀".repeat(50) + "가".repeat(50);
        assertThat(hundred.length()).as("UTF-16 길이는 100을 넘는다").isEqualTo(150);

        assertPass(field("ROUTINE_TASK", "name", hundred));
        assertViolation(field("ROUTINE_TASK", "name", hundred + "가"), Reason.TOO_LONG, "modules[1].data.name");
    }

    @Test
    @DisplayName("VAL-04: SELECT는 정의된 코드만 통과. 없는 코드와 소문자 코드는 INVALID_OPTION")
    void select() {
        assertPass(field("ROUTINE_TASK", "cycle", "MONTHLY"));
        assertViolation(field("ROUTINE_TASK", "cycle", "HOURLY"), Reason.INVALID_OPTION, "modules[1].data.cycle");
        assertViolation(field("ROUTINE_TASK", "cycle", "monthly"), Reason.INVALID_OPTION, "modules[1].data.cycle");
    }

    @Test
    @DisplayName("VAL-05: DATE는 2026-11-25 통과, 2026-02-30과 2026/11/25는 INVALID_DATE")
    void date() {
        assertPass(field("ROUTINE_TASK", "nextDueDate", "2026-11-25"));
        assertViolation(field("ROUTINE_TASK", "nextDueDate", "2026-02-30"), Reason.INVALID_DATE,
                "modules[1].data.nextDueDate");
        assertViolation(field("ROUTINE_TASK", "nextDueDate", "2026/11/25"), Reason.INVALID_DATE,
                "modules[1].data.nextDueDate");
    }

    @Test
    @DisplayName("VAL-06: BUDGET.contractPeriod는 끝 = 시작 통과, 끝 < 시작과 한쪽만 있으면 INVALID_RANGE")
    void dateRange() {
        assertPass(field("BUDGET", "contractPeriod", data("start", "2026-04-01", "end", "2026-04-01")));
        assertViolation(field("BUDGET", "contractPeriod", data("start", "2026-04-02", "end", "2026-04-01")),
                Reason.INVALID_RANGE, "modules[1].data.contractPeriod");
        assertViolation(field("BUDGET", "contractPeriod", data("start", "2026-04-01")),
                Reason.INVALID_RANGE, "modules[1].data.contractPeriod");
    }

    @Test
    @DisplayName("VAL-07: ASSET.quantity(1~9999 정수)는 0 OUT_OF_RANGE, 1·9999 통과, 10000 OUT_OF_RANGE, 1.5 NOT_INTEGER")
    void integerRange() {
        String path = "modules[1].data.quantity";
        assertViolation(field("ASSET", "quantity", 0), Reason.OUT_OF_RANGE, path);
        assertPass(field("ASSET", "quantity", 1));
        assertPass(field("ASSET", "quantity", 9999));
        assertViolation(field("ASSET", "quantity", 10000), Reason.OUT_OF_RANGE, path);
        assertViolation(field("ASSET", "quantity", 1.5), Reason.NOT_INTEGER, path);
    }

    @Test
    @DisplayName("VAL-08: estimatedHours(0.5~999, 소수 1자리)는 0.4 OUT_OF_RANGE, 0.5·999 통과, 999.1 OUT_OF_RANGE, 1.25 TOO_MANY_DECIMALS")
    void decimalRange() {
        String path = "modules[1].data.estimatedHours";
        assertViolation(field("ROUTINE_TASK", "estimatedHours", 0.4), Reason.OUT_OF_RANGE, path);
        assertPass(field("ROUTINE_TASK", "estimatedHours", 0.5));
        assertPass(field("ROUTINE_TASK", "estimatedHours", 999));
        assertViolation(field("ROUTINE_TASK", "estimatedHours", 999.1), Reason.OUT_OF_RANGE, path);
        assertViolation(field("ROUTINE_TASK", "estimatedHours", 1.25), Reason.TOO_MANY_DECIMALS, path);
    }

    @Test
    @DisplayName("VAL-09: BUDGET.amount(0~999,999,999,999 정수)는 0 통과, -1 OUT_OF_RANGE, 999999999999 통과, 1000000000000 OUT_OF_RANGE")
    void amountRange() {
        String path = "modules[1].data.amount";
        assertPass(field("BUDGET", "amount", 0));
        assertViolation(field("BUDGET", "amount", -1), Reason.OUT_OF_RANGE, path);
        assertPass(field("BUDGET", "amount", 999_999_999_999L));
        assertViolation(field("BUDGET", "amount", 1_000_000_000_000L), Reason.OUT_OF_RANGE, path);
    }

    @Test
    @DisplayName("VAL-10: URL은 https·http 통과, ftp·javascript는 INVALID_URL, 2001자는 TOO_LONG")
    void url() {
        String path = "modules[1].data.url";
        assertPass(field("ACCOUNT_ACCESS", "url", "https://tax.example.com/login"));
        assertPass(field("ACCOUNT_ACCESS", "url", "http://tax.example.com/login"));
        assertViolation(field("ACCOUNT_ACCESS", "url", "ftp://tax.example.com/file"), Reason.INVALID_URL, path);
        assertViolation(field("ACCOUNT_ACCESS", "url", "javascript:alert(1)"), Reason.INVALID_URL, path);
        String longUrl = "https://example.com/" + "a".repeat(2001 - "https://example.com/".length());
        assertThat(longUrl).hasSize(2001);
        assertViolation(field("ACCOUNT_ACCESS", "url", longUrl), Reason.TOO_LONG, path);
    }

    @Test
    @DisplayName("VAL-11: CONTACT.email은 a@b.co 통과, a@은 INVALID_EMAIL, 101자는 TOO_LONG")
    void email() {
        String path = "modules[1].data.email";
        assertPass(field("CONTACT", "email", "a@b.co"));
        assertViolation(field("CONTACT", "email", "a@"), Reason.INVALID_EMAIL, path);
        String longEmail = "a".repeat(95) + "@b.com";
        assertThat(longEmail).hasSize(101);
        assertViolation(field("CONTACT", "email", longEmail), Reason.TOO_LONG, path);
    }

    @Test
    @DisplayName("VAL-12: BOOLEAN에 \"true\" 문자열, NUMBER에 \"3\" 문자열은 INVALID_TYPE")
    void types() {
        assertViolation(field("ASSET", "returnRequired", "true"), Reason.INVALID_TYPE, "modules[1].data.returnRequired");
        assertViolation(field("ASSET", "quantity", "3"), Reason.INVALID_TYPE, "modules[1].data.quantity");
    }

    @Test
    @DisplayName("VAL-13: data에 없는 키는 UNKNOWN_FIELD, 모르는 type은 UNKNOWN_MODULE_TYPE")
    void unknown() {
        assertViolation(field("ROUTINE_TASK", "password", "1234"), Reason.UNKNOWN_FIELD, "modules[1].data.password");
        assertViolation(request("인수인계서", List.of(overview(), module("TASK", JSON.createObjectNode()))),
                Reason.UNKNOWN_MODULE_TYPE, "modules[1].type");
    }

    @Test
    @DisplayName("VAL-14: 기본 모듈 7개의 필수 항목이 전부 빈칸이어도 통과한다 (작성 중 저장은 필수를 보지 않음)")
    void requiredIsNotChecked() {
        List<ObjectNode> modules = new ArrayList<>(List.of(module("OVERVIEW",
                data("summary", null, "responsibilities", "   ", "firstWeekTodo", ""))));
        for (String type : List.of("ROUTINE_TASK", "ONGOING_WORK", "ACCOUNT_ACCESS", "CONTACT", "DOCUMENT_LOCATION",
                "CAUTION")) {
            modules.add(module(type, JSON.createObjectNode()));
        }
        assertPass(request("인수인계서", modules));
    }

    @Test
    @DisplayName("VAL-15: OVERVIEW 0개와 2개는 OVERVIEW_COUNT, 1개는 통과")
    void overviewCount() {
        ObjectNode routine = module("ROUTINE_TASK", JSON.createObjectNode());
        assertViolation(request("인수인계서", List.of(routine)), Reason.OVERVIEW_COUNT, "modules");
        assertPass(request("인수인계서", List.of(overview(), routine)));
        assertViolation(request("인수인계서", List.of(overview(), overview())), Reason.OVERVIEW_COUNT, "modules");
    }

    @Test
    @DisplayName("VAL-16: 모듈 100개는 통과, 101개는 TOO_MANY_MODULES")
    void moduleCount() {
        List<ObjectNode> modules = new ArrayList<>(List.of(overview()));
        while (modules.size() < 100) {
            modules.add(module("FREE_NOTE", JSON.createObjectNode()));
        }
        assertPass(request("인수인계서", modules));

        modules.add(module("FREE_NOTE", JSON.createObjectNode()));
        assertViolation(request("인수인계서", modules), Reason.TOO_MANY_MODULES, "modules");
    }

    @Test
    @DisplayName("VAL-17: 모듈 id가 UUID가 아니면 INVALID_MODULE_ID, 같은 id가 두 번이면 DUPLICATE_MODULE_ID")
    void moduleIds() {
        ObjectNode badId = module("FREE_NOTE", JSON.createObjectNode()).put("id", "module-1");
        assertViolation(request("인수인계서", List.of(overview(), badId)), Reason.INVALID_MODULE_ID, "modules[1].id");

        ObjectNode first = module("FREE_NOTE", JSON.createObjectNode());
        ObjectNode duplicate = module("FREE_NOTE", JSON.createObjectNode()).put("id", first.get("id").asString());
        assertViolation(request("인수인계서", List.of(overview(), first, duplicate)), Reason.DUPLICATE_MODULE_ID,
                "modules[2].id");
    }

    @Test
    @DisplayName("VAL-18: 제목이 빈칸·공백만·101자이면 INVALID_TITLE, 100자는 통과")
    void title() {
        List<ObjectNode> modules = List.of(overview());
        assertViolation(request("", modules), Reason.INVALID_TITLE, "title");
        assertViolation(request("   ", modules), Reason.INVALID_TITLE, "title");
        assertPass(request("가".repeat(100), modules));
        assertViolation(request("가".repeat(101), modules), Reason.INVALID_TITLE, "title");
    }

    @Test
    @DisplayName("VAL-19: 위반이 여럿이면 첫 위반에서 멈추지 않고 전부를 path와 함께 돌려준다")
    void allViolations() {
        ObjectNode routine = module("ROUTINE_TASK", data("name", "가".repeat(101), "cycle", "HOURLY"));

        assertThat(violations(request("", List.of(overview(), routine))))
                .extracting(Violation::path, Violation::reason)
                .containsExactlyInAnyOrder(
                        org.assertj.core.groups.Tuple.tuple("title", Reason.INVALID_TITLE),
                        org.assertj.core.groups.Tuple.tuple("modules[1].data.name", Reason.TOO_LONG),
                        org.assertj.core.groups.Tuple.tuple("modules[1].data.cycle", Reason.INVALID_OPTION));
    }

    @Test
    @DisplayName("VAL-20: 직렬화한 모듈 내용이 512KB(바이트)면 통과, 1바이트 넘으면 HANDOVER_DOCUMENT_TOO_LARGE")
    void contentSize() {
        List<ObjectNode> modules = exactlyMaxContent();
        HandoverDocumentDto.SaveReq max = request("인수인계서", modules);
        assertThat(validator.contentSize(max.modules())).isEqualTo(HandoverDocumentValidator.MAX_CONTENT_BYTES);
        assertThatCode(() -> validator.validate(max)).doesNotThrowAnyException();

        ObjectNode last = (ObjectNode) modules.getLast().get("data");
        // 글자 수는 그대로 두고 첫 글자 'a'(1바이트)를 'é'(2바이트)로 바꿔 1바이트만 늘린다
        last.put("content", "é" + last.get("content").asString().substring(1));
        HandoverDocumentDto.SaveReq over = request("인수인계서", modules);
        assertThat(validator.contentSize(over.modules())).isEqualTo(HandoverDocumentValidator.MAX_CONTENT_BYTES + 1);
        assertThatThrownBy(() -> validator.validate(over))
                .isInstanceOfSatisfying(BusinessException.class, e ->
                        assertThat(e.getErrorCode().name()).isEqualTo("HANDOVER_DOCUMENT_TOO_LARGE"));
    }

    /**
     * 자유 기록 모듈의 내용(5000자 이하)을 한글(3바이트)로 채워 모듈 내용을 정확히 512KB로 만든다.
     * 내용은 'a'로 시작해 빈 값(null)이 되지 않게 하고, 나머지 1~2바이트는 'a'(1바이트)와 'é'(2바이트)로 맞춘다.
     * 다음 모듈을 더할 자리가 모자라면 앞 모듈의 한글을 덜어 자리를 만든다.
     */
    private List<ObjectNode> exactlyMaxContent() {
        List<ObjectNode> modules = new ArrayList<>(List.of(overview()));
        long base = size(modules);
        modules.add(module("FREE_NOTE", data("content", "a")));
        long overhead = size(modules) - base;
        modules.removeLast();
        while (true) {
            ObjectNode note = module("FREE_NOTE", data("content", "a"));
            modules.add(note);
            long deficit = HandoverDocumentValidator.MAX_CONTENT_BYTES - size(modules);
            assertThat(deficit).as("모듈을 더할 자리가 남아 있다").isNotNegative();
            int hangul = (int) Math.min(4999, deficit / 3);
            long rest = deficit - hangul * 3L;
            if (hangul < 4999 || rest == 0) {
                String tail = rest == 0 ? "" : rest == 1 ? "a" : "é";
                ((ObjectNode) note.get("data")).put("content", "a" + "가".repeat(hangul) + tail);
                return modules;
            }
            if (rest < overhead) {
                hangul -= (int) ((overhead - rest + 2) / 3);
            }
            ((ObjectNode) note.get("data")).put("content", "a" + "가".repeat(hangul));
        }
    }

    private long size(List<ObjectNode> modules) {
        return validator.contentSize(request("인수인계서", modules).modules());
    }
}
