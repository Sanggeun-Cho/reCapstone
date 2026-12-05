package com.back.handover.domain;

import static com.back.support.DocumentJson.data;
import static org.assertj.core.api.Assertions.assertThat;

import com.back.handover.domain.ChecklistRules.ChecklistWarning;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.node.ObjectNode;

/**
 * 점검 목록 판정 (정책 별표 2). 기본 문서는 조건부 경고(1~4, 7~9)가 하나도 나지 않게 만든 문서이고, 케이스마다 한 곳만 바꾼다.
 */
class ChecklistRulesTest {

    private final List<DocumentModule> modules = new ArrayList<>();
    private final Map<UUID, Integer> attachments = new HashMap<>();

    private DocumentModule add(ModuleType type, ObjectNode data) {
        DocumentModule module = new DocumentModule(UUID.randomUUID(), type, data);
        modules.add(module);
        return module;
    }

    /** 조건부 경고가 나지 않는 문서. 문서·자료 위치는 첨부 1개가 있는 SPACE_DRIVE다. */
    private void baseDocument() {
        add(ModuleType.OVERVIEW, data("summary", "개요"));
        add(ModuleType.ROUTINE_TASK, data("name", "분기 보고", "cycle", "QUARTERLY", "nextDueDate", "2026-12-31"));
        add(ModuleType.ONGOING_WORK, data("title", "진행 중"));
        add(ModuleType.ACCOUNT_ACCESS, data("systemName", "ERP", "accountType", "SHARED"));
        add(ModuleType.CONTACT, data("name", "김담당"));
        add(ModuleType.CAUTION, data("title", "주의"));
        DocumentModule location = add(ModuleType.DOCUMENT_LOCATION, data("title", "계약서", "storageType", "SPACE_DRIVE"));
        attachments.put(location.id(), 1);
    }

    private void removeAll(ModuleType type) {
        modules.removeIf(module -> module.type() == type);
    }

    private List<Integer> warnings() {
        return ChecklistRules.evaluate(modules, attachments).stream().map(ChecklistWarning::no).toList();
    }

    @Test
    @DisplayName("CL-01: 정기 업무가 없거나 DAILY뿐이면 경고 1, QUARTERLY가 하나 있으면 없음")
    void infrequentRoutine() {
        baseDocument();
        assertThat(warnings()).doesNotContain(1);

        removeAll(ModuleType.ROUTINE_TASK);
        add(ModuleType.ONGOING_WORK, data("dueDate", "2026-12-31"));
        assertThat(warnings()).contains(1);

        add(ModuleType.ROUTINE_TASK, data("name", "일일 점검", "cycle", "DAILY"));
        assertThat(warnings()).contains(1);
    }

    @Test
    @DisplayName("CL-02: nextDueDate, dueDate, nextPaymentDate가 모두 빈칸이면 경고 2, 하나라도 채우면 없음")
    void dueDates() {
        baseDocument();
        removeAll(ModuleType.ROUTINE_TASK);
        add(ModuleType.ROUTINE_TASK, data("name", "분기 보고", "cycle", "QUARTERLY", "nextDueDate", null));
        add(ModuleType.BUDGET, data("item", "이용료", "nextPaymentDate", null));
        assertThat(warnings()).contains(2);

        add(ModuleType.BUDGET, data("item", "구독료", "nextPaymentDate", "2027-03-31"));
        assertThat(warnings()).doesNotContain(2);
    }

    @Test
    @DisplayName("CL-03: 진행 중인 일이 0개이면 경고 3, 1개이면 없음")
    void ongoingWork() {
        baseDocument();
        assertThat(warnings()).doesNotContain(3);

        removeAll(ModuleType.ONGOING_WORK);
        assertThat(warnings()).contains(3);
    }

    @Test
    @DisplayName("CL-04: 계정이 0개이면 경고 4, SHARED뿐이면 없음, PERSONAL이 하나라도 있으면 있음")
    void accounts() {
        baseDocument();
        assertThat(warnings()).doesNotContain(4);

        add(ModuleType.ACCOUNT_ACCESS, data("systemName", "메일", "accountType", "PERSONAL"));
        assertThat(warnings()).contains(4);

        removeAll(ModuleType.ACCOUNT_ACCESS);
        assertThat(warnings()).contains(4);
    }

    @Test
    @DisplayName("CL-05: 경고 5, 6, 10은 어떤 문서에도 항상 있다")
    void alwaysShown() {
        baseDocument();
        assertThat(warnings()).contains(5, 6, 10);

        modules.clear();
        attachments.clear();
        assertThat(warnings()).contains(5, 6, 10);
    }

    @Test
    @DisplayName("CL-06: SPACE_DRIVE인데 첨부가 없거나 문서 전체 첨부가 0개이면 경고 7, 첨부가 있으면 없음")
    void localOnlyFiles() {
        baseDocument();
        assertThat(warnings()).doesNotContain(7);

        DocumentModule bare = add(ModuleType.DOCUMENT_LOCATION, data("title", "양식", "storageType", "SPACE_DRIVE"));
        assertThat(warnings()).as("첨부 없는 SPACE_DRIVE").contains(7);

        modules.remove(bare);
        modules.removeIf(module -> module.type() == ModuleType.DOCUMENT_LOCATION);
        attachments.clear();
        assertThat(warnings()).as("문서 전체 첨부 0개").contains(7);
    }

    @Test
    @DisplayName("CL-07: 연락처가 0개이면 경고 8, 주의·예외 상황이 0개이면 경고 9")
    void contactsAndCautions() {
        baseDocument();
        assertThat(warnings()).doesNotContain(8, 9);

        removeAll(ModuleType.CONTACT);
        assertThat(warnings()).contains(8).doesNotContain(9);

        removeAll(ModuleType.CAUTION);
        assertThat(warnings()).contains(8, 9);
    }

    @Test
    @DisplayName("CL-08: 판정 결과는 번호, 코드, 별표 2와 같은 문구를 가진다")
    void texts() {
        List<ChecklistWarning> all = ChecklistRules.evaluate(List.of(), Map.of());

        assertThat(all).extracting(ChecklistWarning::no).containsExactly(1, 2, 3, 4, 5, 6, 7, 8, 9, 10);
        assertThat(all).extracting(ChecklistWarning::code).doesNotContainNull().doesNotHaveDuplicates()
                .allSatisfy(code -> assertThat(code).isNotBlank());
        assertThat(all).extracting(ChecklistWarning::message).containsExactly(
                "한 달에 한 번, 분기에 한 번, 1년에 한 번만 돌아오는 일도 적었나요? 자주 안 하는 일일수록 인수자가 놓칩니다.",
                "인계 후 한 달 안에 마감이 돌아오는 일이 있나요? 날짜를 적어 두면 인수자가 첫 달 일정을 잡을 수 있습니다.",
                "답을 기다리는 중이거나, 누군가에게 해 주기로 약속한 일이 남아 있나요?",
                "본인 개인 계정이나 본인 휴대폰 인증에 묶여 있는 시스템이 있나요? 인계 후에는 인수자가 로그인할 수 없게 됩니다.",
                "문서 어디에도 비밀번호, 인증 코드, 카드 번호를 적지 않았나요?",
                "기한이 있어서 가만히 두면 끊기거나 자동 연장되는 것이 있나요? (인증서, 라이선스, 구독, 계약)",
                "본인 PC, 개인 클라우드, 메일함에만 있는 자료가 있나요? 스페이스 드라이브에 올리고 첨부해 주세요.",
                "일이 막혔을 때 인수자가 물어볼 사람을 적었나요? 이전 담당자 말고 다른 사람이어야 합니다.",
                "\"이건 절대 하면 안 된다\"거나 \"이 경우만은 다르게 처리한다\"는 것이 있나요? 본인에게는 당연해서 빠뜨리기 쉽습니다.",
                "인수자가 첫 주에 해야 할 일이 지금 날짜 기준으로 맞나요? 초안을 오래전에 썼다면 다시 확인해 주세요.");
    }
}
