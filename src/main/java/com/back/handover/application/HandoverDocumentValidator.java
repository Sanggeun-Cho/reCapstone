package com.back.handover.application;

import com.back.common.error.BusinessException;
import com.back.common.error.ErrorCode;
import com.back.common.error.ProblemProperties;
import com.back.handover.api.HandoverDocumentDto;
import com.back.handover.domain.HandoverDocument;
import com.back.handover.domain.HandoverDocumentExclusion;
import com.back.handover.domain.ModuleCatalog;
import com.back.handover.domain.ModuleCatalog.FieldSpec;
import com.back.handover.domain.ModuleCatalog.ModuleSpec;
import com.back.handover.domain.ModuleType;
import com.back.handover.domain.ModuleValues;
import java.math.BigDecimal;
import java.net.URI;
import java.net.URISyntaxException;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.format.ResolverStyle;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

/**
 * 작성 중 저장의 형식 검증 (정책 9.2 제6항, 제7항, 별표 1). 형식, 길이, 범위, 선택지만 보고 필수 항목은 보지 않는다.
 * 위반을 모두 모아 돌려준다. 길이는 글자 수(코드 포인트)로 센다.
 */
@Component
public class HandoverDocumentValidator {

    public static final int MAX_CONTENT_BYTES = 512 * 1024;
    public static final int MAX_MODULES = 100;

    private static final Pattern UUID_PATTERN =
            Pattern.compile("[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}");
    private static final Pattern EMAIL_PATTERN = Pattern.compile("[^\\s@]+@[^\\s@]+\\.[^\\s@]+");
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("uuuu-MM-dd")
            .withResolverStyle(ResolverStyle.STRICT);

    private final JsonMapper jsonMapper;

    public HandoverDocumentValidator(JsonMapper jsonMapper) {
        this.jsonMapper = jsonMapper;
    }

    public List<Violation> violations(HandoverDocumentDto.SaveReq req) {
        List<Violation> violations = new ArrayList<>();
        checkTitle(req.title(), violations);
        List<HandoverDocumentDto.ModuleReq> modules = req.modules() == null ? List.of() : req.modules();
        if (modules.size() > MAX_MODULES) {
            violations.add(new Violation("modules", Reason.TOO_MANY_MODULES,
                    "모듈은 " + MAX_MODULES + "개까지 넣을 수 있습니다."));
        }
        Set<String> ids = new HashSet<>();
        int overviews = 0;
        for (int i = 0; i < modules.size(); i++) {
            HandoverDocumentDto.ModuleReq module = modules.get(i);
            String path = "modules[" + i + "]";
            checkModuleId(module == null ? null : module.id(), path, ids, violations);
            Optional<ModuleType> type = module == null ? Optional.empty() : ModuleCatalog.typeOf(module.type());
            if (type.isEmpty()) {
                violations.add(new Violation(path + ".type", Reason.UNKNOWN_MODULE_TYPE, "모르는 모듈 종류입니다."));
                continue;
            }
            if (type.get() == ModuleType.OVERVIEW) {
                overviews++;
            }
            checkData(ModuleCatalog.spec(type.get()), module.data(), path + ".data", violations);
            checkAttachments(module.attachments(), path + ".attachments", violations);
        }
        if (overviews != 1) {
            violations.add(new Violation("modules", Reason.OVERVIEW_COUNT, "업무 개요 모듈은 정확히 1개 있어야 합니다."));
        }
        checkExclusions(req.exclusions(), violations);
        return violations;
    }

    /** 형식 위반이면 400 INVALID_HANDOVER_DOCUMENT(위반 목록 포함), 모듈 내용이 512KB를 넘으면 400 HANDOVER_DOCUMENT_TOO_LARGE */
    public void validate(HandoverDocumentDto.SaveReq req) {
        List<Violation> violations = violations(req);
        if (!violations.isEmpty()) {
            List<HandoverDocumentDto.ViolationRes> errors = violations.stream()
                    .map(v -> new HandoverDocumentDto.ViolationRes(v.path(), v.reason().name(), v.message()))
                    .toList();
            throw new BusinessException(ErrorCode.INVALID_HANDOVER_DOCUMENT,
                    ErrorCode.INVALID_HANDOVER_DOCUMENT.getMessage(), Map.of(ProblemProperties.ERRORS, errors));
        }
        if (contentSize(req.modules()) > MAX_CONTENT_BYTES) {
            throw new BusinessException(ErrorCode.HANDOVER_DOCUMENT_TOO_LARGE);
        }
    }

    /**
     * 모듈 내용의 바이트 수. 모듈마다 {@code {id, type, data}}를 JSON으로 직렬화해 배열로 묶은 UTF-8 바이트 수다.
     * 첨부 목록은 연결 테이블에 두므로 세지 않는다.
     */
    public long contentSize(List<HandoverDocumentDto.ModuleReq> modules) {
        ArrayNode array = jsonMapper.createArrayNode();
        if (modules != null) {
            for (HandoverDocumentDto.ModuleReq module : modules) {
                ObjectNode node = array.addObject();
                node.put("id", module.id());
                node.put("type", module.type());
                node.set("data", module.data());
            }
        }
        return jsonMapper.writeValueAsString(array).getBytes(StandardCharsets.UTF_8).length;
    }

    private static void checkTitle(String title, List<Violation> violations) {
        if (title == null || title.isBlank() || length(title) > HandoverDocument.TITLE_MAX) {
            violations.add(new Violation("title", Reason.INVALID_TITLE,
                    "제목은 1자 이상 " + HandoverDocument.TITLE_MAX + "자 이하로 입력해 주세요."));
        }
    }

    private static void checkModuleId(String id, String path, Set<String> ids, List<Violation> violations) {
        if (id == null || !UUID_PATTERN.matcher(id).matches()) {
            violations.add(new Violation(path + ".id", Reason.INVALID_MODULE_ID, "모듈 id가 올바르지 않습니다."));
        } else if (!ids.add(id.toLowerCase())) {
            violations.add(new Violation(path + ".id", Reason.DUPLICATE_MODULE_ID, "같은 모듈 id가 두 번 있습니다."));
        }
    }

    private static void checkData(ModuleSpec spec, JsonNode data, String path, List<Violation> violations) {
        if (data == null || data.isNull()) {
            return;
        }
        if (!data.isObject()) {
            violations.add(new Violation(path, Reason.INVALID_TYPE, "모듈 내용의 형식이 올바르지 않습니다."));
            return;
        }
        for (String key : data.propertyNames()) {
            String fieldPath = path + "." + key;
            Optional<FieldSpec> field = spec.field(key);
            if (field.isEmpty()) {
                violations.add(new Violation(fieldPath, Reason.UNKNOWN_FIELD, "이 모듈에 없는 항목입니다."));
                continue;
            }
            JsonNode value = data.get(key);
            if (value != null && !value.isNull()) {
                checkValue(field.get(), value, fieldPath).ifPresent(violations::add);
            }
        }
    }

    /** 값 하나의 첫 위반. 공백만 있는 글은 빈 값이라 통과한다. */
    private static Optional<Violation> checkValue(FieldSpec field, JsonNode value, String path) {
        return switch (field.type()) {
            case SHORT_TEXT, LONG_TEXT -> checkText(field, value, path);
            case URL -> checkUrl(field, value, path);
            case DATE -> value.isString() ? checkDate(value.stringValue(), path) : invalidType(path);
            case DATE_RANGE -> checkDateRange(value, path);
            case NUMBER -> checkNumber(field, value, path);
            case SELECT -> !value.isString() || field.option(value.stringValue()).isEmpty()
                    ? Optional.of(new Violation(path, Reason.INVALID_OPTION, "목록에 있는 값을 골라 주세요."))
                    : Optional.empty();
            case BOOLEAN -> value.isBoolean() ? Optional.empty() : invalidType(path);
        };
    }

    private static Optional<Violation> checkText(FieldSpec field, JsonNode value, String path) {
        if (!value.isString()) {
            return invalidType(path);
        }
        String text = value.stringValue();
        if (length(text) > field.maxLength()) {
            return tooLong(path, field.maxLength());
        }
        if (ModuleCatalog.EMAIL_FORMAT.equals(field.format()) && !text.isBlank()
                && !EMAIL_PATTERN.matcher(text).matches()) {
            return Optional.of(new Violation(path, Reason.INVALID_EMAIL, "이메일 형식으로 입력해 주세요."));
        }
        return Optional.empty();
    }

    private static Optional<Violation> checkUrl(FieldSpec field, JsonNode value, String path) {
        if (!value.isString()) {
            return invalidType(path);
        }
        String url = value.stringValue();
        if (length(url) > field.maxLength()) {
            return tooLong(path, field.maxLength());
        }
        if (url.isBlank() || isHttpUrl(url.strip())) {
            return Optional.empty();
        }
        return Optional.of(new Violation(path, Reason.INVALID_URL, "http:// 또는 https://로 시작하는 주소를 입력해 주세요."));
    }

    private static boolean isHttpUrl(String url) {
        try {
            URI uri = new URI(url);
            String scheme = uri.getScheme();
            return scheme != null && (scheme.equalsIgnoreCase("http") || scheme.equalsIgnoreCase("https"))
                    && uri.getHost() != null;
        } catch (URISyntaxException e) {
            return false;
        }
    }

    private static Optional<Violation> checkDate(String text, String path) {
        if (text.isBlank()) {
            return Optional.empty();
        }
        return parseDate(text).isPresent()
                ? Optional.empty()
                : Optional.of(new Violation(path, Reason.INVALID_DATE, "날짜를 YYYY-MM-DD 형식으로 입력해 주세요."));
    }

    private static Optional<Violation> checkDateRange(JsonNode value, String path) {
        if (!value.isObject()) {
            return invalidType(path);
        }
        for (String key : value.propertyNames()) {
            if (!key.equals("start") && !key.equals("end")) {
                return Optional.of(new Violation(path + "." + key, Reason.UNKNOWN_FIELD, "기간에 없는 항목입니다."));
            }
        }
        JsonNode start = value.get("start");
        JsonNode end = value.get("end");
        boolean hasStart = ModuleValues.isFilled(start);
        boolean hasEnd = ModuleValues.isFilled(end);
        if (!hasStart && !hasEnd) {
            return Optional.empty();
        }
        Optional<Violation> range = Optional.of(new Violation(path, Reason.INVALID_RANGE,
                "시작일과 종료일을 모두 입력하고, 종료일은 시작일과 같거나 뒤로 정해 주세요."));
        if (!hasStart || !hasEnd) {
            return range;
        }
        if (!start.isString() || !end.isString()) {
            return invalidType(path);
        }
        Optional<LocalDate> from = parseDate(start.stringValue());
        Optional<LocalDate> to = parseDate(end.stringValue());
        if (from.isEmpty() || to.isEmpty()) {
            return Optional.of(new Violation(path, Reason.INVALID_DATE, "날짜를 YYYY-MM-DD 형식으로 입력해 주세요."));
        }
        return to.get().isBefore(from.get()) ? range : Optional.empty();
    }

    private static Optional<Violation> checkNumber(FieldSpec field, JsonNode value, String path) {
        if (!value.isNumber()) {
            return invalidType(path);
        }
        BigDecimal number = value.decimalValue();
        int scale = Math.max(0, number.stripTrailingZeros().scale());
        if (field.scale() == 0 && scale > 0) {
            return Optional.of(new Violation(path, Reason.NOT_INTEGER, "정수로 입력해 주세요."));
        }
        if (scale > field.scale()) {
            return Optional.of(new Violation(path, Reason.TOO_MANY_DECIMALS,
                    "소수점 아래 " + field.scale() + "자리까지 입력할 수 있습니다."));
        }
        if (number.compareTo(field.min()) < 0 || number.compareTo(field.max()) > 0) {
            return Optional.of(new Violation(path, Reason.OUT_OF_RANGE,
                    field.min().toPlainString() + "부터 " + field.max().toPlainString() + "까지 입력할 수 있습니다."));
        }
        return Optional.empty();
    }

    private static void checkAttachments(List<Long> attachments, String path, List<Violation> violations) {
        if (attachments == null) {
            return;
        }
        for (int k = 0; k < attachments.size(); k++) {
            if (attachments.get(k) == null) {
                violations.add(new Violation(path + "[" + k + "]", Reason.INVALID_TYPE, "첨부할 항목을 골라 주세요."));
            }
        }
    }

    private static void checkExclusions(List<HandoverDocumentDto.ExclusionReq> exclusions, List<Violation> violations) {
        if (exclusions == null) {
            return;
        }
        for (int j = 0; j < exclusions.size(); j++) {
            HandoverDocumentDto.ExclusionReq exclusion = exclusions.get(j);
            String path = "exclusions[" + j + "]";
            if (exclusion == null || exclusion.itemId() == null) {
                violations.add(new Violation(path + ".itemId", Reason.INVALID_TYPE, "제외할 파일을 골라 주세요."));
                continue;
            }
            String reason = exclusion.reason();
            if (reason == null || reason.isBlank()) {
                violations.add(new Violation(path + ".reason", Reason.EXCLUSION_REASON_REQUIRED,
                        "제외하는 사유를 적어 주세요."));
            } else if (length(reason) > HandoverDocumentExclusion.REASON_MAX) {
                tooLong(path + ".reason", HandoverDocumentExclusion.REASON_MAX).ifPresent(violations::add);
            }
        }
    }

    private static Optional<LocalDate> parseDate(String text) {
        try {
            return Optional.of(LocalDate.parse(text, DATE));
        } catch (DateTimeParseException e) {
            return Optional.empty();
        }
    }

    private static Optional<Violation> invalidType(String path) {
        return Optional.of(new Violation(path, Reason.INVALID_TYPE, "값의 형식이 올바르지 않습니다."));
    }

    private static Optional<Violation> tooLong(String path, int max) {
        return Optional.of(new Violation(path, Reason.TOO_LONG, max + "자 이하로 입력해 주세요."));
    }

    private static int length(String text) {
        return text.codePointCount(0, text.length());
    }

    public record Violation(String path, Reason reason, String message) {
    }

    public enum Reason {
        TOO_LONG, OUT_OF_RANGE, NOT_INTEGER, TOO_MANY_DECIMALS, INVALID_OPTION, INVALID_DATE, INVALID_RANGE,
        INVALID_URL, INVALID_EMAIL, INVALID_TYPE, UNKNOWN_FIELD, UNKNOWN_MODULE_TYPE, INVALID_MODULE_ID,
        DUPLICATE_MODULE_ID, OVERVIEW_COUNT, TOO_MANY_MODULES, INVALID_TITLE, EXCLUSION_REASON_REQUIRED,
        EXCLUSION_NOT_FILE
    }
}
