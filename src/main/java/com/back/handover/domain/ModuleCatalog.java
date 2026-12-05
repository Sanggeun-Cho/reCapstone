package com.back.handover.domain;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * 모듈 종류와 항목 메타데이터의 정본 (별표 1). 라벨·형식·필수·길이·선택지는 정책 문구 그대로이고,
 * 설명·안내 문구·예시·상단 안내는 화면과 챗봇이 함께 쓰는 문구다.
 */
public final class ModuleCatalog {

    public static final String EMAIL_FORMAT = "email";

    private static final Map<ModuleType, ModuleSpec> SPECS = build();

    private ModuleCatalog() {
    }

    /** 표시 순서(별표 1)대로 */
    public static List<ModuleSpec> all() {
        return List.copyOf(SPECS.values());
    }

    public static ModuleSpec spec(ModuleType type) {
        return SPECS.get(type);
    }

    /** 빈 문서의 기본 모듈 (정책 9.2 제3항) */
    public static List<ModuleType> defaultModules() {
        return SPECS.values().stream().filter(ModuleSpec::defaultModule).map(ModuleSpec::type).toList();
    }

    /** 이름이 같은 모듈 종류. 모르는 이름이면 비어 있다. */
    public static Optional<ModuleType> typeOf(String name) {
        return Arrays.stream(ModuleType.values()).filter(type -> type.name().equals(name)).findFirst();
    }

    public record ModuleSpec(ModuleType type, String label, String description, boolean repeatable,
            boolean deletable, boolean defaultModule, String notice, List<FieldSpec> fields) {

        public Optional<FieldSpec> field(String key) {
            return fields.stream().filter(field -> field.key().equals(key)).findFirst();
        }

        /** 모듈을 대표하는 제목 항목 */
        public FieldSpec titleField() {
            return fields.stream().filter(FieldSpec::title).findFirst().orElseThrow();
        }
    }

    public record FieldSpec(String key, String label, FieldType type, boolean required, boolean title,
            Integer maxLength, BigDecimal min, BigDecimal max, Integer scale, String unit, String format,
            List<OptionSpec> options, String hint, String example) {

        public Optional<OptionSpec> option(String code) {
            return options.stream().filter(option -> option.code().equals(code)).findFirst();
        }
    }

    public record OptionSpec(String code, String label) {
    }

    // --- 정의 ---

    private static Map<ModuleType, ModuleSpec> build() {
        Map<ModuleType, ModuleSpec> specs = new EnumMap<>(ModuleType.class);
        List.of(overview(), routineTask(), ongoingWork(), accountAccess(), contact(), documentLocation(), caution(),
                asset(), budget(), freeNote()).forEach(spec -> specs.put(spec.type(), spec));
        return specs;
    }

    private static ModuleSpec overview() {
        return module(ModuleType.OVERVIEW, "업무 개요", "이 자리가 하는 일과 첫 주에 할 일", false, true, null,
                longText("summary", "이 자리가 하는 일", true, 1000,
                        "이 업무를 처음 듣는 사람에게 설명하듯 3~5문장으로 적어 주세요.",
                        "영업팀의 매출 정산과 세금계산서 발행을 맡습니다. 매월 말 거래처별 매출을 확정해 재무팀에 넘깁니다.").asTitle(),
                longText("responsibilities", "주요 책임", true, 2000,
                        "책임지는 일을 한 줄에 하나씩 적어 주세요. 자세한 절차는 정기 업무 모듈에 적습니다.",
                        "월 매출 정산 및 보고\n세금계산서 발행·수정\n거래처 정산 문의 응대"),
                longText("firstWeekTodo", "인수 후 첫 주에 꼭 할 일", true, 2000,
                        "첫 주 안에 해야 하는 일을 급한 순서로 적어 주세요. 날짜가 정해진 일은 날짜도 적습니다.",
                        "1) 11/25 월 정산 마감 준비\n2) ERP 정산 권한 신청 (승인까지 2~3일)"),
                shortText("reportingLine", "보고·결재 라인", false, 200,
                        "평소 누구에게 보고하고 누구의 결재를 받는지 적어 주세요.",
                        "일상 보고는 영업지원 파트장, 정산 확정 결재는 영업팀장"),
                shortText("busySeason", "특히 바쁜 시기", false, 200,
                        "일이 몰리는 시기를 적어 주세요.",
                        "매월 25일~말일, 분기 첫 주"));
    }

    private static ModuleSpec routineTask() {
        return module(ModuleType.ROUTINE_TASK, "정기 업무", "주기적으로 돌아오는 일의 시기와 절차", true, true, null,
                shortText("name", "업무 이름", true, 100,
                        "다른 사람이 들어도 알 수 있는 이름으로 적어 주세요.",
                        "월 매출 정산 보고").asTitle(),
                select("cycle", "반복 주기", true, "매월",
                        option("DAILY", "매일"), option("WEEKLY", "매주"), option("MONTHLY", "매월"),
                        option("QUARTERLY", "분기마다"), option("HALF_YEARLY", "반기마다"), option("YEARLY", "매년"),
                        option("ON_DEMAND", "요청·상황이 생길 때마다")),
                shortText("scheduleDetail", "정확한 시기와 마감", true, 200,
                        "날짜·요일과 마감 시각을 적어 주세요. 휴일과 겹칠 때의 처리도 적으면 좋습니다.",
                        "매월 25일 오전까지. 25일이 휴일이면 직전 영업일"),
                date("nextDueDate", "다음 수행일", false,
                        "인계 후 처음 돌아오는 날짜를 골라 주세요.", "2026-11-25"),
                number("estimatedHours", "걸리는 시간", false, "0.5", "999", 1, "시간",
                        "한 번 할 때 걸리는 시간을 적어 주세요.", "3"),
                longText("procedure", "하는 방법", true, 5000,
                        "처음 하는 사람이 따라 할 수 있게 순서대로 적어 주세요. 매뉴얼이 있으면 첨부하고 요약만 적어도 됩니다.",
                        "1) ERP > 매출 > 월 마감 조회에서 자료를 내려받는다\n2) 정산 양식에 붙여 넣고 합계를 확인한다"),
                shortText("tools", "쓰는 시스템·도구", false, 300,
                        "필요한 시스템, 프로그램, 양식을 적어 주세요.",
                        "ERP 정산 메뉴, 정산 양식(엑셀), 전자결재"),
                shortText("output", "결과물과 받는 사람", false, 300,
                        "무엇을 만들어 누구에게 넘기는지 적어 주세요.",
                        "월 정산 보고서(엑셀) → 재무팀 공용 메일"),
                longText("doneCheck", "제대로 끝났는지 확인하는 방법", false, 1000,
                        "무엇을 보면 실수 없이 끝났다고 알 수 있는지 적어 주세요.",
                        "ERP 월 마감 합계와 보고서 합계가 원 단위까지 일치한다."),
                longText("troubleshooting", "자주 막히는 곳과 해결 방법", false, 2000,
                        "자주 생기는 문제와 해결한 방법을 적어 주세요.",
                        "합계가 안 맞으면 반품 건이 빠진 경우가 많다. 반품 조회를 따로 내려받아 더한다."));
    }

    private static ModuleSpec ongoingWork() {
        return module(ModuleType.ONGOING_WORK, "진행 중인 일", "끝나지 않은 일의 현재 상태와 다음 행동", true, true, null,
                shortText("title", "일의 이름", true, 100,
                        "진행 중인 일을 한 줄로 적어 주세요.",
                        "○○상사 3분기 정산 금액 이의 제기 건").asTitle(),
                select("status", "현재 상태", true, "상대방 답변을 기다리는 중",
                        option("IN_PROGRESS", "진행 중"), option("WAITING", "상대방 답변을 기다리는 중"),
                        option("BLOCKED", "막혀서 멈춤"), option("NOT_STARTED", "시작 전(예정됨)")),
                longText("background", "배경", false, 2000,
                        "왜 시작된 일이고 누가 요청했는지 적어 주세요.",
                        "10월 초 ○○상사가 3분기 정산 금액이 자사 집계보다 적다고 문의했다."),
                longText("progress", "지금까지 한 것", true, 2000,
                        "어디까지 진행했는지 적어 주세요. 주고받은 문서는 첨부합니다.",
                        "반품 2건이 이중 차감된 것을 확인하고 수정 세금계산서 발행을 요청했다(11/10)."),
                longText("nextAction", "다음에 할 일", true, 1000,
                        "이어서 바로 해야 할 일을 적어 주세요.",
                        "재무팀 회신이 오면 ○○상사에 수정 금액을 알린다."),
                date("dueDate", "마감일", false,
                        "마감이나 약속한 날짜가 있으면 골라 주세요.", "2026-11-28"),
                shortText("counterpart", "관련된 사람", false, 200,
                        "이 일로 연락을 주고받는 사람을 적어 주세요.",
                        "○○상사 구매팀 김담당, 재무팀 세무 파트"),
                longText("pendingIssue", "미해결 문제와 약속한 것", false, 2000,
                        "풀리지 않은 문제와 상대에게 해 주기로 한 약속을 적어 주세요.",
                        "11월 말까지 정정하겠다고 구두로 약속했다."));
    }

    private static ModuleSpec accountAccess() {
        return module(ModuleType.ACCOUNT_ACCESS, "계정·접근 권한", "업무에 쓰는 시스템과 접근 권한을 얻거나 되찾는 방법", true,
                true, "비밀번호는 적지 마세요. 대신 누가 관리하고 어떻게 재설정하는지를 적어 주세요.",
                shortText("systemName", "시스템 이름", true, 100,
                        "시스템이나 서비스 이름을 적어 주세요.",
                        "전자세금계산서 발행 사이트").asTitle(),
                url("url", "접속 주소", false, "로그인 화면 주소를 적어 주세요.", "https://tax.example.com/login"),
                shortText("purpose", "어떤 업무에 쓰나", true, 200,
                        "이 시스템으로 하는 일을 적어 주세요.",
                        "세금계산서 발행·수정, 발행 내역 조회"),
                select("accountType", "계정 형태", true, "여럿이 함께 쓰는 공용 계정",
                        option("PERSONAL", "담당자 개인 계정에 권한을 받아 씀"),
                        option("SHARED", "여럿이 함께 쓰는 공용 계정")),
                shortText("loginId", "로그인 아이디", false, 100,
                        "공용 계정이면 아이디를 적어 주세요.",
                        "sales-tax@example.com"),
                select("permissionLevel", "권한 수준", false, "등록·수정 가능",
                        option("ADMIN", "관리자"), option("EDITOR", "등록·수정 가능"), option("VIEWER", "조회만 가능"),
                        option("OTHER", "기타")),
                shortText("manager", "계정을 관리하는 사람·부서", true, 200,
                        "권한을 주거나 비밀번호를 재설정해 줄 사람이나 부서를 적어 주세요.",
                        "재무팀 세무 파트"),
                longText("accessMethod", "접근 권한을 받거나 비밀번호를 재설정하는 방법", true, 1000,
                        "새 담당자가 혼자 따라 할 수 있게 신청하는 곳, 필요한 것, 걸리는 시간을 적어 주세요.",
                        "사내 포털 > IT 요청 > '공용 계정 비밀번호 재설정'으로 신청한다. 팀장 승인이 필요하고 보통 하루 걸린다."),
                shortText("secondFactor", "2단계 인증 수단", false, 200,
                        "문자·앱 인증이 묶인 기기나 번호와 바꾸는 방법을 적어 주세요.",
                        "이전 담당자 휴대폰 문자 인증. 재무팀에 요청해 번호를 바꾼다."),
                date("expiryDate", "만료·갱신일", false,
                        "계정이나 인증서에 기한이 있으면 다음 만료일을 골라 주세요.", "2027-03-31"),
                longText("usageNote", "이용할 때 주의할 점", false, 1000,
                        "동시 접속 제한이나 지켜야 할 규칙을 적어 주세요.",
                        "동시에 한 명만 접속할 수 있다. 쓰고 나면 로그아웃한다."));
    }

    private static ModuleSpec contact() {
        return module(ModuleType.CONTACT, "연락처", "업무상 연락하는 사람과 연락하는 상황", true, true,
                "이전 담당자 본인의 연락처는 적지 마세요. 업무로 연락하는 사람의 업무용 연락처만 적어 주세요.",
                shortText("name", "이름 또는 창구 이름", true, 50,
                        "사람 이름이나 대표 창구 이름을 적어 주세요.",
                        "김담당 과장").asTitle(),
                shortText("organization", "소속", true, 100,
                        "회사나 부서 이름을 적어 주세요.",
                        "○○상사 구매팀"),
                select("category", "구분", true, "고객·거래처",
                        option("INTERNAL", "사내 협업 부서"), option("CLIENT", "고객·거래처"),
                        option("VENDOR", "공급·용역 업체"), option("AGENCY", "기관·관공서"), option("OTHER", "기타")),
                longText("contactWhen", "언제, 무슨 일로 연락하나", true, 500,
                        "어떤 상황에서 연락하는지 적어 주세요.",
                        "정산 금액 문의와 세금계산서 수정 요청은 모두 이분을 통한다."),
                shortText("phone", "전화번호", false, 30,
                        "업무용 전화번호를 적어 주세요.", "02-000-0000"),
                shortText("email", "이메일", false, 100,
                        "업무용 이메일을 적어 주세요.", "buyer@example.com").withFormat(EMAIL_FORMAT),
                longText("note", "알아 두면 좋은 점", false, 1000,
                        "선호하는 연락 방법이나 조심할 점을 적어 주세요.",
                        "전화보다 메일을 선호한다. 월말에는 회신이 늦다."));
    }

    private static ModuleSpec documentLocation() {
        return module(ModuleType.DOCUMENT_LOCATION, "문서·자료 위치", "필요한 자료가 있는 곳과 보는 때", true, true, null,
                shortText("title", "자료 이름", true, 100,
                        "자료나 자료 묶음의 이름을 적어 주세요.",
                        "거래처별 정산 계약서 모음").asTitle(),
                select("kind", "자료 종류", true, "계약·규정",
                        option("MANUAL", "매뉴얼·절차서"), option("CONTRACT", "계약·규정"),
                        option("TEMPLATE", "양식·템플릿"), option("RECORD", "보고서·기록"), option("DATA", "데이터·장부"),
                        option("OTHER", "기타")),
                select("storageType", "보관 방식", true, "이 스페이스의 드라이브(아래에 첨부)",
                        option("SPACE_DRIVE", "이 스페이스의 드라이브(아래에 첨부)"),
                        option("LINK", "외부 링크·클라우드"), option("INTERNAL_SYSTEM", "사내 시스템 안"),
                        option("PHYSICAL", "종이·실물")),
                url("locationUrl", "링크", false, "링크로 열 수 있으면 주소를 적어 주세요.",
                        "https://wiki.example.com/sales/contracts"),
                shortText("locationDetail", "찾아가는 길", false, 300,
                        "메뉴 경로, 폴더 이름, 캐비닛 위치처럼 찾아가는 방법을 적어 주세요.",
                        "3층 영업팀 캐비닛 B-2, '정산 계약' 문서철"),
                longText("description", "어떤 자료이고 언제 보나", true, 1000,
                        "무슨 내용이고 어떤 상황에서 찾아보는지 적어 주세요.",
                        "거래처마다 정산 주기와 수수료율이 다르다. 정산 문의가 오면 먼저 계약서를 확인한다."));
    }

    private static ModuleSpec caution() {
        return module(ModuleType.CAUTION, "주의·예외 상황", "하면 안 되는 것, 예외 처리, 자주 생기는 문제", true, true, null,
                shortText("title", "한 줄 요약", true, 100,
                        "조심할 점을 한 줄로 적어 주세요.",
                        "마감 후에는 ERP 매출 자료를 직접 고치지 않는다").asTitle(),
                select("kind", "종류", true, "하면 안 되는 것",
                        option("DO_NOT", "하면 안 되는 것"), option("EXCEPTION", "평소와 다르게 처리하는 예외"),
                        option("KNOWN_ISSUE", "자주 생기는 문제"), option("RISK", "생길 수 있는 위험")),
                select("severity", "잘못되면 얼마나 큰일인가", false, "큼 (돈·법·고객에 직접 피해)",
                        option("HIGH", "큼 (돈·법·고객에 직접 피해)"), option("MEDIUM", "보통 (다시 하면 복구됨)"),
                        option("LOW", "작음 (불편한 정도)")),
                longText("situation", "어떤 상황인가", true, 1000,
                        "언제, 어떤 조건에서 생기는 일인지 적어 주세요.",
                        "월 마감 결재가 끝난 뒤 거래처가 금액 수정을 요청하는 경우"),
                longText("response", "어떻게 해야 하나", true, 2000,
                        "그 상황에서 할 일을 적어 주세요. 하면 안 되는 일이면 대신 할 일을 적습니다.",
                        "ERP 자료를 고치지 말고 다음 달 정산에 조정 항목으로 넣는다."),
                longText("reason", "이유와 과거 사례", false, 1000,
                        "그래야 하는 이유나 있었던 일을 적어 주세요.",
                        "마감 자료는 재무팀 장부와 연결돼 있어 고치면 양쪽 금액이 어긋난다."),
                shortText("escalateTo", "혼자 해결이 안 되면 누구에게 알리나", false, 200,
                        "보고하거나 도움을 청할 사람이나 부서를 적어 주세요.",
                        "영업팀장, 재무팀 결산 담당"));
    }

    private static ModuleSpec asset() {
        return module(ModuleType.ASSET, "물품·자산", "넘겨주는 물건의 위치와 상태", true, false, null,
                shortText("name", "물품 이름", true, 100,
                        "물품 이름과, 있으면 관리 번호를 적어 주세요.",
                        "영업팀 노트북 (자산번호 A-0000)").asTitle(),
                number("quantity", "수량", true, "1", "9999", 0, "개",
                        "넘겨주는 개수를 적어 주세요.", "1"),
                shortText("location", "보관 위치", true, 200,
                        "지금 있는 곳을 적어 주세요.",
                        "영업지원 파트 잠금 서랍 2번"),
                select("condition", "상태", true, "정상",
                        option("GOOD", "정상"), option("NEEDS_REPAIR", "수리·교체 필요"), option("MISSING", "분실·확인 필요")),
                bool("returnRequired", "인계할 때 반납해야 하나", true,
                        "새 담당자에게 넘기지 않고 회사에 반납하는 물품이면 '예'를 고릅니다.", "아니오"),
                longText("note", "참고 사항", false, 500,
                        "사용 규칙이나 넘겨받는 절차를 적어 주세요.",
                        "서랍 열쇠는 파트장에게 받는다."));
    }

    private static ModuleSpec budget() {
        return module(ModuleType.BUDGET, "예산·비용", "돈이 나가고 들어오는 일정과 금액", true, false, null,
                shortText("item", "비용 항목", true, 100,
                        "무엇에 대한 돈인지 적어 주세요.",
                        "전자세금계산서 서비스 연간 이용료").asTitle(),
                select("kind", "종류", true, "정기적으로 나가는 돈",
                        option("RECURRING", "정기적으로 나가는 돈"), option("ONE_TIME", "한 번 나가는 돈"),
                        option("INCOME", "들어오는 돈"), option("LIMIT", "예산 한도")),
                number("amount", "금액", false, "0", "999999999999", 0, "원",
                        "한 번에 나가거나 들어오는 금액을 적어 주세요.", "1320000"),
                shortText("schedule", "지급·수금 일정", true, 200,
                        "언제, 얼마나 자주 나가거나 들어오는지 적어 주세요.",
                        "매년 3월 말 1회, 세금계산서 수령 후 30일 안에 지급"),
                date("nextPaymentDate", "다음 지급·수금일", false,
                        "인계 후 처음 돌아오는 날짜를 골라 주세요.", "2027-03-31"),
                dateRange("contractPeriod", "계약 기간", false,
                        "계약이 있으면 시작일과 종료일을 골라 주세요.", "2026-04-01 ~ 2027-03-31"),
                shortText("paymentMethod", "처리 방법", false, 200,
                        "지급하거나 받는 절차를 적어 주세요.",
                        "지출 결의서 → 팀장 결재 → 재무팀 계좌 이체"),
                url("ledgerUrl", "장부·내역 링크", false, "내역을 볼 수 있는 장부나 시스템 주소를 적어 주세요.",
                        "https://erp.example.com/budget/2026"),
                longText("note", "참고 사항", false, 1000,
                        "갱신 조건이나 해지 기한을 적어 주세요.",
                        "종료 60일 전에 서면으로 알리지 않으면 1년 자동 연장된다."));
    }

    private static ModuleSpec freeNote() {
        return module(ModuleType.FREE_NOTE, "자유 기록", "다른 모듈에 맞지 않는 팁, 결정 배경, 개선 아이디어", true, false, null,
                shortText("title", "제목", true, 100,
                        "내용을 한 줄로 요약해 주세요.",
                        "정산 주기를 월 단위로 통일한 이유").asTitle(),
                select("kind", "종류", true, "결정 배경 (왜 이렇게 하고 있는지)",
                        option("TIP", "팁·노하우"), option("DECISION", "결정 배경 (왜 이렇게 하고 있는지)"),
                        option("IDEA", "개선 아이디어·못다 한 일"), option("OTHER", "기타")),
                longText("content", "내용", true, 5000,
                        "자유롭게 적어 주세요. 결정 배경이면 언제, 누가, 왜 정했는지 적으면 좋습니다.",
                        "2025년 1월 팀장 결정. 거래처마다 주·월 정산이 섞여 누락이 잦아 월 단위로 통일했다."));
    }

    // --- 만드는 도우미 ---

    /** 업무 개요만 지울 수 없다 (정책 9.2 제2항). */
    private static ModuleSpec module(ModuleType type, String label, String description, boolean repeatable,
            boolean defaultModule, String notice, Field... fields) {
        List<FieldSpec> specs = new ArrayList<>();
        for (Field field : fields) {
            specs.add(field.spec());
        }
        boolean deletable = type != ModuleType.OVERVIEW;
        return new ModuleSpec(type, label, description, repeatable, deletable, defaultModule, notice, List.copyOf(specs));
    }

    private static Field shortText(String key, String label, boolean required, int maxLength, String hint,
            String example) {
        return new Field(key, label, FieldType.SHORT_TEXT, required, maxLength, hint, example);
    }

    private static Field longText(String key, String label, boolean required, int maxLength, String hint,
            String example) {
        return new Field(key, label, FieldType.LONG_TEXT, required, maxLength, hint, example);
    }

    private static Field url(String key, String label, boolean required, String hint, String example) {
        return new Field(key, label, FieldType.URL, required, 2000, hint, example);
    }

    private static Field date(String key, String label, boolean required, String hint, String example) {
        return new Field(key, label, FieldType.DATE, required, null, hint, example);
    }

    private static Field dateRange(String key, String label, boolean required, String hint, String example) {
        return new Field(key, label, FieldType.DATE_RANGE, required, null, hint, example);
    }

    private static Field number(String key, String label, boolean required, String min, String max, int scale,
            String unit, String hint, String example) {
        Field field = new Field(key, label, FieldType.NUMBER, required, null, hint, example);
        field.min = new BigDecimal(min);
        field.max = new BigDecimal(max);
        field.scale = scale;
        field.unit = unit;
        return field;
    }

    private static Field bool(String key, String label, boolean required, String hint, String example) {
        return new Field(key, label, FieldType.BOOLEAN, required, null, hint, example);
    }

    /** 선택지 항목은 안내 문구 없이 예시(선택지 이름)만 둔다. */
    private static Field select(String key, String label, boolean required, String example, OptionSpec... options) {
        Field field = new Field(key, label, FieldType.SELECT, required, null, null, example);
        field.options = List.of(options);
        return field;
    }

    private static OptionSpec option(String code, String label) {
        return new OptionSpec(code, label);
    }

    /** 정의를 읽기 쉽게 쓰려는 가변 도우미. 밖으로 나가는 값은 {@link FieldSpec}이다. */
    private static final class Field {

        private final String key;
        private final String label;
        private final FieldType type;
        private final boolean required;
        private final Integer maxLength;
        private final String hint;
        private final String example;
        private boolean title;
        private BigDecimal min;
        private BigDecimal max;
        private Integer scale;
        private String unit;
        private String format;
        private List<OptionSpec> options = List.of();

        private Field(String key, String label, FieldType type, boolean required, Integer maxLength, String hint,
                String example) {
            this.key = key;
            this.label = label;
            this.type = type;
            this.required = required;
            this.maxLength = maxLength;
            this.hint = hint;
            this.example = example;
        }

        private Field asTitle() {
            title = true;
            return this;
        }

        private Field withFormat(String format) {
            this.format = format;
            return this;
        }

        private FieldSpec spec() {
            return new FieldSpec(key, label, type, required, title, maxLength, min, max, scale, unit, format, options,
                    hint, example);
        }
    }
}
