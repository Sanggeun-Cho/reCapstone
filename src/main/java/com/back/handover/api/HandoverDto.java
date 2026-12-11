package com.back.handover.api;

import com.back.auth.api.AuthDto;
import com.back.group.api.GroupDto;
import com.back.handover.domain.DocumentSnapshot;
import com.back.handover.domain.Handover;
import com.back.space.api.SpaceDto;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;

/** 인계 절차 (정책 제5장) 요청·응답. */
public final class HandoverDto {

    private HandoverDto() {
    }

    /** 내 서명 차례 정렬 (DESIGN_REVIEW 6.16). 기한은 시작 + 14일 고정이라 둘 다 인계 id 순이고 숫자 커서를 쓴다 */
    @Schema(description = "DEADLINE: 기한이 가까운 순(기본) · RECENT: 최근 시작 순")
    public enum SignatureTurnSort {
        DEADLINE, RECENT
    }

    /** 인계 시작. 인수자는 같은 그룹 멤버의 이메일로 지정한다 (정책 5.1 제2항). */
    public record StartReq(@NotBlank @Email @Size(max = 254) String receiverEmail) {
    }

    /** 서명. 서명할 때마다 본인 재확인을 거친다 (정책 5.3 제5항, 7.5). */
    public record SignReq(AuthDto.ReauthReq reauth) {
    }

    /** 거부. 사유는 1~500자이며 본인 재확인은 하지 않는다 (정책 5.4 제1항). */
    public record RejectReq(@NotBlank @Size(max = Handover.REASON_MAX) @Schema(description = "1~500자") String reason) {
    }

    /** 인계 기록에 남은 사용자. 탈퇴했으면 {@code withdrawn=true}이고 "(탈퇴)" 표기는 화면이 붙인다 (정책 7.8 제3항). */
    public record UserRes(long id, String name, boolean withdrawn) {
    }

    public record SignatureRes(Handover.Step step, UserRes signer, Instant signedAt) {
    }

    /** 취소 정보. 기한 만료는 {@code by=null}, {@code at}=기한이다. */
    public record CancellationRes(Handover.CancelReason reason, UserRes by, String rejectionReason, Instant at) {
    }

    /** 인계 기록 목록의 한 줄. 스냅샷은 넣지 않는다. */
    public record SummaryRes(long id, Handover.Status status, UserRes assignor, UserRes receiver, Instant startedAt,
            Instant expiresAt, Instant endedAt, Handover.CancelReason cancelReason) {
    }

    /**
     * 내 서명 차례 한 줄: 지금 내가 서명할 차례인 진행 중 인계 (정책 5.3 제8항). {@code status}는 지금 단계다.
     */
    public record SignatureTurnRes(long handoverId, Handover.Status status, SpaceDto.Ref space, GroupDto.Res group,
            UserRes assignor, UserRes receiver, Instant startedAt, Instant expiresAt) {
    }

    /**
     * 인계 기록 상세. 기한이 지났지만 아직 정리되지 않은 인계도 {@code CANCELED}·{@code EXPIRED}로 보여 준다.
     */
    public record DetailRes(long id, long spaceId, Handover.Status status, UserRes assignor, UserRes receiver,
            @Schema(description = "진행 중일 때만. 관리자 차례면 지금의 OWNER") UserRes currentSigner,
            Instant startedAt, Instant expiresAt, Instant endedAt, List<SignatureRes> signatures,
            @Schema(description = "취소된 경우만") CancellationRes cancellation,
            @Schema(description = "시작 시점의 인수인계서 (정책 5.2 제3항)") DocumentSnapshot snapshot) {
    }
}
