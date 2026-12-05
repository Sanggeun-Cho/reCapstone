package com.back.support;

import static com.back.support.DocumentJson.JSON;
import static com.back.support.DocumentJson.data;

import tools.jackson.databind.node.ObjectNode;

/**
 * 모듈 재개편안(이슈 #16 첫 댓글) 3장의 작성 예시로 모든 항목을 채운 값. 필수 항목도 모두 채워져 있다.
 */
public final class ModuleExamples {

    private ModuleExamples() {
    }

    public static ObjectNode full(String type) {
        return switch (type) {
            case "OVERVIEW" -> data(
                    "summary", "영업팀의 매출 정산과 세금계산서 발행을 맡습니다. 매월 말 거래처별 매출을 확정해 재무팀에 넘기고, 거래처의 정산 문의에 답합니다.",
                    "responsibilities", "월 매출 정산 및 보고\n세금계산서 발행·수정\n거래처 정산 문의 응대\n분기 미수금 점검",
                    "firstWeekTodo", "1) 11/25 월 정산 마감 준비 (정기 업무 '월 매출 정산' 참고)\n2) ERP 정산 권한 신청 (승인까지 2~3일)\n3) 거래처 ○○상사 담당자에게 담당자 변경 알리기",
                    "reportingLine", "일상 보고는 영업지원 파트장, 정산 확정 결재는 영업팀장",
                    "busySeason", "매월 25일~말일, 1월(연말정산 자료 요청), 분기 첫 주");
            case "ROUTINE_TASK" -> data(
                    "name", "월 매출 정산 보고",
                    "cycle", "MONTHLY",
                    "scheduleDetail", "매월 25일 오전까지. 25일이 휴일이면 직전 영업일",
                    "nextDueDate", "2026-11-25",
                    "estimatedHours", 3,
                    "procedure", "1) ERP > 매출 > 월 마감 조회에서 해당 월 자료를 내려받는다\n2) 정산 양식(첨부)에 붙여 넣고 거래처별 합계를 확인한다\n3) 전월 대비 20% 넘게 차이 나는 거래처는 영업 담당자에게 확인한다\n4) 팀장 결재 후 재무팀 공용 메일로 보낸다",
                    "tools", "ERP 정산 메뉴, 정산 양식(엑셀), 전자결재",
                    "output", "월 정산 보고서(엑셀) → 재무팀 공용 메일",
                    "doneCheck", "ERP 월 마감 합계와 보고서 합계가 원 단위까지 일치해야 한다. 재무팀에서 접수 회신 메일이 온다.",
                    "troubleshooting", "합계가 안 맞으면 대부분 반품 건이 빠진 것이다. ERP 반품 조회를 따로 내려받아 더한다.");
            case "ONGOING_WORK" -> data(
                    "title", "○○상사 3분기 정산 금액 이의 제기 건",
                    "status", "WAITING",
                    "background", "10월 초 ○○상사가 3분기 정산 금액이 자사 집계보다 120만 원 적다고 문의했다.",
                    "progress", "반품 2건이 이중 차감된 것을 확인했고, 수정 세금계산서 발행을 재무팀에 요청했다(11/10).",
                    "nextAction", "재무팀 회신이 오면 ○○상사 담당자에게 수정 금액을 메일로 알린다. 11/20까지 회신이 없으면 재무팀에 다시 문의한다.",
                    "dueDate", "2026-11-28",
                    "counterpart", "○○상사 구매팀 김담당, 재무팀 세무 파트",
                    "pendingIssue", "11월 말까지 정정하겠다고 구두로 약속했다. 다음 분기부터 반품 내역을 따로 보내 주기로 했다.");
            case "ACCOUNT_ACCESS" -> data(
                    "systemName", "전자세금계산서 발행 사이트",
                    "url", "https://tax.example.com/login",
                    "purpose", "세금계산서 발행·수정, 발행 내역 조회",
                    "accountType", "SHARED",
                    "loginId", "sales-tax@example.com",
                    "permissionLevel", "EDITOR",
                    "manager", "재무팀 세무 파트 (공용 계정 관리자)",
                    "accessMethod", "사내 포털 > IT 요청 > '공용 계정 비밀번호 재설정'으로 신청한다. 팀장 승인이 필요하고 보통 하루 걸린다. 재설정되면 재무팀 세무 파트가 새 담당자에게 직접 알려 준다.",
                    "secondFactor", "이전 담당자 휴대폰 문자 인증. 재무팀에 요청해 새 담당자 번호로 바꿔야 한다.",
                    "expiryDate", "2027-03-31",
                    "usageNote", "동시에 한 명만 접속할 수 있다. 쓰고 나면 반드시 로그아웃한다.");
            case "CONTACT" -> data(
                    "name", "김담당 과장",
                    "organization", "○○상사 구매팀",
                    "category", "CLIENT",
                    "contactWhen", "정산 금액 문의와 세금계산서 수정 요청은 모두 이분을 통한다. 매월 말 정산서를 보내면 확인 회신을 준다.",
                    "phone", "02-000-0000",
                    "email", "buyer@example.com",
                    "note", "전화보다 메일을 선호한다. 월말에는 회신이 늦으니 20일 전에 요청한다.");
            case "DOCUMENT_LOCATION" -> data(
                    "title", "거래처별 정산 계약서 모음",
                    "kind", "CONTRACT",
                    "storageType", "SPACE_DRIVE",
                    "locationUrl", "https://wiki.example.com/sales/contracts",
                    "locationDetail", "3층 영업팀 캐비닛 B-2, '정산 계약' 문서철",
                    "description", "거래처마다 정산 주기와 수수료율이 다르다. 정산 금액 문의가 오면 먼저 해당 거래처 계약서를 확인한다.");
            case "CAUTION" -> data(
                    "title", "마감 후에는 ERP 매출 자료를 직접 고치지 않는다",
                    "kind", "DO_NOT",
                    "severity", "HIGH",
                    "situation", "월 마감 결재가 끝난 뒤 거래처가 금액 수정을 요청하는 경우",
                    "response", "ERP 자료를 직접 고치지 말고, 다음 달 정산에 조정 항목으로 넣는다. 금액이 100만 원을 넘으면 팀장에게 먼저 보고한다.",
                    "reason", "마감 자료는 재무팀 장부와 연결돼 있어서, 고치면 양쪽 금액이 어긋난다. 작년 6월에 이 때문에 결산이 이틀 늦어졌다.",
                    "escalateTo", "영업팀장, 재무팀 결산 담당");
            case "ASSET" -> data(
                    "name", "영업팀 법인카드 (끝자리 0000)",
                    "quantity", 1,
                    "location", "영업지원 파트 잠금 서랍 2번",
                    "condition", "GOOD",
                    "returnRequired", false,
                    "note", "사용 후 3일 안에 영수증을 전자결재로 올린다. 서랍 열쇠는 파트장에게 받는다.");
            case "BUDGET" -> data(
                    "item", "전자세금계산서 서비스 연간 이용료",
                    "kind", "RECURRING",
                    "amount", 1320000,
                    "schedule", "매년 3월 말 1회, 세금계산서 수령 후 30일 안에 지급",
                    "nextPaymentDate", "2027-03-31",
                    "contractPeriod", data("start", "2026-04-01", "end", "2027-03-31"),
                    "paymentMethod", "지출 결의서 → 팀장 결재 → 재무팀 계좌 이체",
                    "ledgerUrl", "https://erp.example.com/budget/2026",
                    "note", "해지하려면 종료 60일 전에 서면으로 알려야 한다. 알리지 않으면 1년 자동 연장된다.");
            case "FREE_NOTE" -> data(
                    "title", "정산 주기를 월 단위로 통일한 이유",
                    "kind", "DECISION",
                    "content", "2025년 1월 팀장 결정. 이전에는 거래처마다 주·월 정산이 섞여 있어 누락이 잦았다. 주 단위 통일도 검토했지만 재무팀 마감 주기와 맞지 않아 월 단위로 정했다. 주 정산으로 돌려 달라는 요청이 와도 이 배경을 설명하고 거절한다.");
            default -> throw new IllegalArgumentException(type);
        };
    }

    /** 모든 항목을 비운 값 */
    public static ObjectNode empty() {
        return JSON.createObjectNode();
    }
}
