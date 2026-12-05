package com.back.handover.domain;

import static com.back.support.DocumentJson.data;
import static org.assertj.core.api.Assertions.assertThat;

import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.node.ObjectNode;

/** 임베딩 텍스트 (모듈 재개편안 3.11). */
class ModuleTextRendererTest {

    private static String render(ModuleType type, ObjectNode data) {
        return ModuleTextRenderer.render(new DocumentModule(UUID.randomUUID(), type, data));
    }

    @Test
    @DisplayName("TXT-01: 첫 줄은 [모듈 이름] 제목, 빈 항목은 줄이 없고, 선택지는 한글 이름으로 쓴다")
    void routineTask() {
        String text = render(ModuleType.ROUTINE_TASK, data(
                "name", "월 매출 정산 보고",
                "cycle", "MONTHLY",
                "scheduleDetail", "매월 25일 오전까지. 25일이 휴일이면 직전 영업일",
                "nextDueDate", null,
                "tools", "   ",
                "procedure", "1) ERP > 매출 > 월 마감 조회"));

        assertThat(text).isEqualTo("""
                [정기 업무] 월 매출 정산 보고
                반복 주기: 매월
                정확한 시기와 마감: 매월 25일 오전까지. 25일이 휴일이면 직전 영업일
                하는 방법: 1) ERP > 매출 > 월 마감 조회""");
    }

    @Test
    @DisplayName("TXT-02: 예/아니오는 \"예\"/\"아니오\", 금액은 \"1,320,000원\", 기간은 \"시작 ~ 끝\", 시간·개수는 단위를 붙인다")
    void formats() {
        assertThat(render(ModuleType.ASSET, data("name", "법인카드", "quantity", 3, "returnRequired", true)))
                .contains("수량: 3개").contains("인계할 때 반납해야 하나: 예");
        assertThat(render(ModuleType.ASSET, data("name", "법인카드", "returnRequired", false)))
                .contains("인계할 때 반납해야 하나: 아니오");
        assertThat(render(ModuleType.BUDGET, data("item", "이용료", "amount", 1320000,
                "contractPeriod", data("start", "2026-04-01", "end", "2027-03-31"))))
                .contains("금액: 1,320,000원").contains("계약 기간: 2026-04-01 ~ 2027-03-31");
        assertThat(render(ModuleType.ROUTINE_TASK, data("name", "정산", "estimatedHours", 3)))
                .contains("걸리는 시간: 3시간");
        assertThat(render(ModuleType.ROUTINE_TASK, data("name", "정산", "estimatedHours", 1.5)))
                .contains("걸리는 시간: 1.5시간");
    }
}
