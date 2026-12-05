package com.back.handover.domain;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;

/**
 * 점검 목록 판정 (정책 9.4 제2항, 별표 2). 경고일 뿐 인계 시작을 막지 않는다.
 * 문구는 별표 2의 점검 질문 그대로다.
 */
public final class ChecklistRules {

    private static final Set<String> INFREQUENT_CYCLES = Set.of("MONTHLY", "QUARTERLY", "HALF_YEARLY", "YEARLY");

    private static final List<Rule> RULES = List.of(
            new Rule(1, "INFREQUENT_ROUTINE",
                    "한 달에 한 번, 분기에 한 번, 1년에 한 번만 돌아오는 일도 적었나요? 자주 안 하는 일일수록 인수자가 놓칩니다.",
                    doc -> doc.none(ModuleType.ROUTINE_TASK, module -> {
                        String cycle = ModuleValues.text(module.data(), "cycle");
                        return cycle != null && INFREQUENT_CYCLES.contains(cycle);
                    })),
            new Rule(2, "UPCOMING_DUE_DATE",
                    "인계 후 한 달 안에 마감이 돌아오는 일이 있나요? 날짜를 적어 두면 인수자가 첫 달 일정을 잡을 수 있습니다.",
                    doc -> doc.none(ModuleType.ROUTINE_TASK, filled("nextDueDate"))
                            && doc.none(ModuleType.ONGOING_WORK, filled("dueDate"))
                            && doc.none(ModuleType.BUDGET, filled("nextPaymentDate"))),
            new Rule(3, "PENDING_WORK",
                    "답을 기다리는 중이거나, 누군가에게 해 주기로 약속한 일이 남아 있나요?",
                    doc -> doc.count(ModuleType.ONGOING_WORK) == 0),
            new Rule(4, "PERSONAL_ACCOUNT",
                    "본인 개인 계정이나 본인 휴대폰 인증에 묶여 있는 시스템이 있나요? 인계 후에는 인수자가 로그인할 수 없게 됩니다.",
                    doc -> doc.count(ModuleType.ACCOUNT_ACCESS) == 0
                            || !doc.none(ModuleType.ACCOUNT_ACCESS,
                            module -> "PERSONAL".equals(ModuleValues.text(module.data(), "accountType")))),
            new Rule(5, "NO_SECRETS",
                    "문서 어디에도 비밀번호, 인증 코드, 카드 번호를 적지 않았나요?",
                    doc -> true),
            new Rule(6, "EXPIRING_ITEMS",
                    "기한이 있어서 가만히 두면 끊기거나 자동 연장되는 것이 있나요? (인증서, 라이선스, 구독, 계약)",
                    doc -> true),
            new Rule(7, "LOCAL_ONLY_FILES",
                    "본인 PC, 개인 클라우드, 메일함에만 있는 자료가 있나요? 스페이스 드라이브에 올리고 첨부해 주세요.",
                    doc -> doc.totalAttachments() == 0 || !doc.none(ModuleType.DOCUMENT_LOCATION,
                            module -> "SPACE_DRIVE".equals(ModuleValues.text(module.data(), "storageType"))
                                    && doc.attachments(module) == 0)),
            new Rule(8, "ESCALATION_CONTACT",
                    "일이 막혔을 때 인수자가 물어볼 사람을 적었나요? 이전 담당자 말고 다른 사람이어야 합니다.",
                    doc -> doc.count(ModuleType.CONTACT) == 0),
            new Rule(9, "DO_NOT_RULES",
                    "\"이건 절대 하면 안 된다\"거나 \"이 경우만은 다르게 처리한다\"는 것이 있나요? 본인에게는 당연해서 빠뜨리기 쉽습니다.",
                    doc -> doc.count(ModuleType.CAUTION) == 0),
            new Rule(10, "FIRST_WEEK_CHECK",
                    "인수자가 첫 주에 해야 할 일이 지금 날짜 기준으로 맞나요? 초안을 오래전에 썼다면 다시 확인해 주세요.",
                    doc -> true));

    private ChecklistRules() {
    }

    /** 점검 목록 정의 전체 (모듈 정보 조회) */
    public static List<ChecklistWarning> definitions() {
        return RULES.stream().map(Rule::warning).toList();
    }

    /**
     * @param attachmentCounts 모듈 id별 휴지통에 있지 않은 첨부 수
     */
    public static List<ChecklistWarning> evaluate(List<DocumentModule> modules, Map<UUID, Integer> attachmentCounts) {
        Document doc = new Document(modules, attachmentCounts);
        return RULES.stream().filter(rule -> rule.applies().test(doc)).map(Rule::warning).toList();
    }

    private static Predicate<DocumentModule> filled(String key) {
        return module -> ModuleValues.isFilled(module.data(), key);
    }

    public record ChecklistWarning(int no, String code, String message) {
    }

    private record Rule(int no, String code, String message, Predicate<Document> applies) {

        ChecklistWarning warning() {
            return new ChecklistWarning(no, code, message);
        }
    }

    private record Document(List<DocumentModule> modules, Map<UUID, Integer> attachmentCounts) {

        long count(ModuleType type) {
            return modules.stream().filter(module -> module.type() == type).count();
        }

        boolean none(ModuleType type, Predicate<DocumentModule> condition) {
            return modules.stream().filter(module -> module.type() == type).noneMatch(condition);
        }

        int attachments(DocumentModule module) {
            return attachmentCounts.getOrDefault(module.id(), 0);
        }

        int totalAttachments() {
            return modules.stream().mapToInt(this::attachments).sum();
        }
    }
}
