package com.back.common.openapi;

import io.swagger.v3.oas.models.tags.Tag;
import java.util.List;

/**
 * OpenAPI 태그 이름. 컨트롤러는 {@code @Tag(name = ApiTags.XXX)}로 참조하고, 설명과 순서는 {@link #ORDERED}에만 둔다.
 * Swagger UI는 이 순서(사용 흐름 순)대로 보여 준다.
 */
public final class ApiTags {

    public static final String AUTH = "인증";
    public static final String USER = "회원";
    public static final String GROUP = "그룹";
    public static final String INVITATION = "초대";
    public static final String SPACE = "스페이스";
    public static final String SPACE_DELETION = "스페이스 삭제";
    public static final String FILE = "파일";
    public static final String TRASH = "휴지통";
    public static final String HANDOVER_DOCUMENT = "인수인계서";
    public static final String HANDOVER = "인계";
    public static final String CHAT = "챗봇";
    public static final String OPERATOR = "운영";
    public static final String NOTIFICATION = "알림";

    static final List<Tag> ORDERED = List.of(
            tag(AUTH, "로그인, 이메일 인증, 2단계 인증, 세션과 기기, 본인 재확인, 비밀번호 재설정 (정책 7.2~7.6)"),
            tag(USER, "가입, 내 정보, 비밀번호 변경, 알림 메일 설정, 탈퇴 (정책 7.1, 7.6~7.8, 11.3)"),
            tag(GROUP, "그룹 생성·조회·이름 변경·삭제, OWNER 양도, 멤버와 멤버 이력 (정책 2.1~2.3, 2.5)"),
            tag(INVITATION, "그룹 초대와 수락·거절 (정책 2.4)"),
            tag(SPACE, "스페이스 생성·조회·이름 변경, 담당자 지정과 긴급 재지정 (정책 3.1~3.3, 4.3)"),
            tag(SPACE_DELETION, "OWNER와 담당자가 함께 동의하는 스페이스 삭제 요청 (정책 3.4)"),
            tag(FILE, "파일 업로드, 폴더, 이름 변경·이동, 내려받기 주소 (정책 8.1~8.4, 8.6)"),
            tag(TRASH, "휴지통 조회, 복원, 영구 삭제 (정책 8.5)"),
            tag(HANDOVER_DOCUMENT, "인수인계서 작성·저장·불러오기, 시작 전 확인, 고정 문서 조회 (정책 제9장)"),
            tag(HANDOVER, "인계 시작, 단계별 서명과 거부, 인계 기록 조회 (정책 제5장)"),
            tag(CHAT, "담당자의 챗봇 질문, 대화 기록, 자료 반영 상태 (정책 제6장)"),
            tag(OPERATOR, "운영자 추가, 운영 조회, 운영 변경·정지, 운영 통계 (정책 제10장)"),
            tag(NOTIFICATION, "알림 목록, 안 읽은 수, 읽음 표시 (정책 제11장). 알림 메일 설정은 회원 API에 있다"));

    private ApiTags() {
    }

    private static Tag tag(String name, String description) {
        return new Tag().name(name).description(description);
    }
}
