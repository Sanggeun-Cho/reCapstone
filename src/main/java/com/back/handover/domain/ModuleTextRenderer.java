package com.back.handover.domain;

import com.back.handover.domain.ModuleCatalog.FieldSpec;
import com.back.handover.domain.ModuleCatalog.ModuleSpec;
import com.back.handover.domain.ModuleCatalog.OptionSpec;
import java.text.DecimalFormat;
import java.util.ArrayList;
import java.util.List;
import tools.jackson.databind.JsonNode;

/**
 * 모듈 하나를 챗봇 임베딩용 텍스트로 바꾼다. 모듈 삭제 확인의 미리보기도 이 텍스트를 쓴다.
 * <pre>
 * [정기 업무] 월 매출 정산 보고
 * 반복 주기: 매월
 * 하는 방법: ...
 * </pre>
 * 첫 줄은 모듈 이름과 제목 항목이고, 나머지는 채운 항목만 "라벨: 값"으로 한 줄씩 쓴다.
 * 선택지는 한글 이름, 예/아니오는 "예"/"아니오", 숫자는 천 단위 쉼표와 단위, 기간은 "시작 ~ 끝"으로 쓴다.
 */
public final class ModuleTextRenderer {

    private ModuleTextRenderer() {
    }

    public static String render(DocumentModule module) {
        ModuleSpec spec = ModuleCatalog.spec(module.type());
        List<String> lines = new ArrayList<>();
        String title = ModuleValues.text(module.data(), spec.titleField().key());
        lines.add(title == null ? "[" + spec.label() + "]" : "[" + spec.label() + "] " + title);
        for (FieldSpec field : spec.fields()) {
            if (!field.title() && ModuleValues.isFilled(module.data(), field.key())) {
                lines.add(field.label() + ": " + format(field, module.data().get(field.key())));
            }
        }
        return String.join("\n", lines);
    }

    private static String format(FieldSpec field, JsonNode value) {
        return switch (field.type()) {
            case SELECT -> field.option(value.asString()).map(OptionSpec::label).orElse(value.asString());
            case BOOLEAN -> value.asBoolean() ? "예" : "아니오";
            case NUMBER -> new DecimalFormat("#,##0.#").format(value.decimalValue())
                    + (field.unit() == null ? "" : field.unit());
            case DATE_RANGE -> value.get("start").asString() + " ~ " + value.get("end").asString();
            default -> value.asString();
        };
    }
}
