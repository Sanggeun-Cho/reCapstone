package com.back.notification.application;

import com.back.notification.NotificationProperties;
import com.back.notification.domain.NotificationType;
import java.time.Instant;
import java.time.format.DateTimeFormatter;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

/**
 * 알림 문구 (이슈 #39 "알림 문구": 무슨 일 + 어떻게 하면 되는지). 행에는 이름을 복사하지 않으므로 읽을 때의 이름으로 만든다.
 * 시각은 {@code app.notification.zone}(기본 한국 시간)의 {@code yyyy-MM-dd HH:mm}이다.
 */
@Component
public class NotificationMessages {

    /** 볼 수 없게 된 대상(삭제된 그룹·스페이스, 멤버가 아닌 그룹)의 일반 문구 (정책 4.3 제5항) */
    public static final String MASKED = "더 이상 볼 수 없는 그룹이나 스페이스에 관한 알림입니다.";

    private static final String WITHDRAWN = " (탈퇴)";

    private final DateTimeFormatter deadlineFormat;

    public NotificationMessages(NotificationProperties properties) {
        this.deadlineFormat = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm").withZone(properties.zone());
    }

    /**
     * 문구의 재료. 이름은 {@link #person}으로 탈퇴 표시를 붙인 값이다.
     *
     * @param cancelReason 인계 취소 사유 ({@code REJECTED}, {@code FORCED_REASSIGNMENT}, {@code EXPIRED},
     *                     {@code OPERATOR_CANCELLED})
     */
    public record Facts(@Nullable String groupName, @Nullable String spaceName, @Nullable String actorName,
            @Nullable String assignorName, @Nullable String receiverName, @Nullable Instant deadline,
            @Nullable String cancelReason, @Nullable String invitationEmail) {
    }

    /** 사람 이름. 탈퇴한 사람은 "이름 (탈퇴)" (정책 7.8 제3항) */
    public static @Nullable String person(@Nullable String name, boolean withdrawn) {
        return name == null || !withdrawn ? name : name + WITHDRAWN;
    }

    public String deadline(Instant instant) {
        return deadlineFormat.format(instant);
    }

    public String message(NotificationType type, Facts f) {
        return switch (type) {
            case INVITED -> "'%s' 그룹에서 초대했습니다. 받은 초대 목록에서 수락하거나 거절해 주세요.".formatted(f.groupName());
            case ASSIGNED -> "'%s' 그룹의 '%s' 스페이스 담당자가 되었습니다. 스페이스에서 업무 자료를 확인해 주세요."
                    .formatted(f.groupName(), f.spaceName());
            case UNASSIGNED -> "'%s' 그룹의 '%s' 스페이스 담당에서 긴급 재지정으로 해제되었습니다. 궁금한 점은 그룹 관리자에게 문의해 주세요."
                    .formatted(f.groupName(), f.spaceName());
            case INVITATION_ACCEPTED -> "%s님이 '%s' 그룹 초대를 수락해 멤버가 되었습니다. 필요하면 스페이스 담당자로 지정해 주세요."
                    .formatted(f.actorName(), f.groupName());
            // 거절한 사람은 멤버가 아니므로 이름 대신 OWNER가 입력했던 이메일을 쓴다 (정책 7.7)
            case INVITATION_DECLINED -> "%s이 '%s' 그룹 초대를 거절했습니다. 필요하면 다시 초대할 수 있습니다."
                    .formatted(f.invitationEmail(), f.groupName());
            // 받는 사람은 멤버가 아니므로 그룹 이름만 쓴다 (정책 11.2 제4항)
            case INVITATION_CANCELLED -> "'%s' 그룹 초대가 취소되었습니다. 필요하면 그룹 관리자에게 다시 초대를 요청해 주세요."
                    .formatted(f.groupName());
            case MEMBER_REMOVED -> "'%s' 그룹에서 제외되었습니다. 그룹의 스페이스와 자료는 더 이상 볼 수 없습니다. 궁금한 점은 그룹 관리자에게 문의해 주세요."
                    .formatted(f.groupName());
            case MEMBER_LEFT -> "%s님이 '%s' 그룹에서 나갔습니다. 필요하면 다시 초대할 수 있습니다."
                    .formatted(f.actorName(), f.groupName());
            // 그룹이 삭제된 것이 알림의 내용이므로 그룹 삭제로 가리지 않는다 (정책 11.2 제4항)
            case GROUP_DELETED -> "'%s' 그룹이 삭제되었습니다. 그룹의 스페이스와 자료는 더 이상 볼 수 없습니다."
                    .formatted(f.groupName());
            case OWNER_TRANSFERRED -> "'%s' 그룹의 관리자(OWNER)가 되었습니다. 그룹 화면에서 멤버와 스페이스를 확인해 주세요."
                    .formatted(f.groupName());
            case SPACE_DELETION_REQUESTED -> "%s님이 '%s' 스페이스 삭제를 요청했습니다. 7일 안에 승인하거나 거절해 주세요."
                    .formatted(f.actorName(), f.spaceName());
            // 스페이스가 삭제된 것이 알림의 내용이므로 스페이스 이름을 넣지 않는다 (정책 4.3 제4항)
            case SPACE_DELETION_APPROVED -> "'%s' 그룹에서 삭제를 요청한 스페이스가 승인되어 삭제되었습니다. 복구가 필요하면 30일 안에 그룹 관리자가 운영자에게 요청할 수 있습니다."
                    .formatted(f.groupName());
            case SPACE_DELETION_REJECTED -> "%s님이 '%s' 스페이스 삭제 요청을 거절했습니다. 스페이스는 그대로 남아 있습니다."
                    .formatted(f.actorName(), f.spaceName());
            case SPACE_DELETION_WITHDRAWN -> "%s님이 '%s' 스페이스 삭제 요청을 철회했습니다. 스페이스는 그대로 남아 있습니다."
                    .formatted(f.actorName(), f.spaceName());
            case SPACE_DELETION_EXPIRED -> "'%s' 스페이스 삭제 요청이 7일 동안 승인되지 않아 만료되었습니다. 필요하면 다시 요청해 주세요."
                    .formatted(f.spaceName());
            case HANDOVER_STARTED -> "'%s' 스페이스 인계가 시작되었습니다(%s → %s). 서명할 차례가 되면 다시 알려 드립니다."
                    .formatted(f.spaceName(), f.assignorName(), f.receiverName());
            case SIGNATURE_TURN -> signatureTurn(f.spaceName(), deadlineOf(f));
            case HANDOVER_COMPLETED -> "'%s' 스페이스 인계가 완료되어 %s님이 담당자가 되었습니다."
                    .formatted(f.spaceName(), f.receiverName());
            case HANDOVER_CANCELLED -> "'%s' 스페이스 인계가 %s 취소되었습니다. 필요하면 담당자가 인계를 다시 시작할 수 있습니다."
                    .formatted(f.spaceName(), cancelReason(f.cancelReason()));
            case HANDOVER_EXPIRING -> expiring(f.spaceName(), deadlineOf(f));
            // 운영자 조치. 운영자 이름과 운영자가 적은 사유는 넣지 않는다 (정책 10.7 제8항)
            case GROUP_RESTORED -> "'%s' 그룹이 운영자에 의해 복구되었습니다. 그룹 화면에서 확인해 주세요."
                    .formatted(f.groupName());
            case SPACE_RESTORED -> "'%s' 그룹의 '%s' 스페이스가 운영자에 의해 복구되었습니다."
                    .formatted(f.groupName(), f.spaceName());
            // 문구는 읽을 때 만들므로 새 담당자 이름을 넣지 않는다(그 뒤 담당자가 또 바뀌면 틀린 이름이 된다)
            case ASSIGNEE_CHANGED_BY_OPERATOR -> "운영자가 '%s' 스페이스의 담당자를 바꿨습니다. 변경 이력에서 확인해 주세요."
                    .formatted(f.spaceName());
            // 같은 이유로 정지된 사람의 이름을 넣지 않는다
            case ASSIGNEE_SUSPENDED -> "'%s' 스페이스 담당자의 계정이 운영자에 의해 정지되었습니다. 필요하면 긴급 재지정으로 담당자를 바꿔 주세요."
                    .formatted(f.spaceName());
        };
    }

    /** 서명 차례 문구. 메일 본문도 같은 문구를 쓴다 */
    public String signatureTurn(@Nullable String spaceName, String deadline) {
        return "'%s' 스페이스 인계에서 서명할 차례입니다. %s까지 서명하거나 거부해 주세요.".formatted(spaceName, deadline);
    }

    /** 만료 임박 문구. 메일 본문도 같은 문구를 쓴다 */
    public String expiring(@Nullable String spaceName, String deadline) {
        return "'%s' 스페이스 인계 기한이 %s입니다. 그때까지 서명하지 않으면 인계가 취소됩니다. 서명하거나 거부해 주세요."
                .formatted(spaceName, deadline);
    }

    private String deadlineOf(Facts f) {
        return f.deadline() == null ? "" : deadline(f.deadline());
    }

    /** 사유별로 조사까지 고정한다 */
    private static String cancelReason(@Nullable String reason) {
        if (reason == null) {
            return "";
        }
        return switch (reason) {
            case "REJECTED" -> "거부로";
            case "FORCED_REASSIGNMENT" -> "긴급 재지정으로";
            case "EXPIRED" -> "기한 만료로";
            case "OPERATOR_CANCELLED" -> "운영자 취소로";
            default -> "";
        };
    }
}
