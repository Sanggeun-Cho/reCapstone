package com.back.user.domain;

import com.back.common.entity.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Duration;
import java.time.Instant;
import java.util.Locale;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.DynamicUpdate;
import org.hibernate.annotations.SQLRestriction;

@Getter
@Entity
@Table(name = "users")
// 바뀐 열만 갱신한다. 이용자 요청(프로필 수정 등)이 운영자의 정지·2단계 인증 초기화보다 먼저 읽고 늦게 커밋해도
// 그 열을 옛 값으로 덮지 않게 한다 (정책 10.8 제2항, 10.7 제6항)
@DynamicUpdate
@SQLRestriction(BaseEntity.NOT_DELETED)
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class User extends BaseEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private String email;

    @Column(nullable = false)
    private String passwordHash;

    @Column(nullable = false)
    private String name;

    private String workPhone;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private UserStatus status;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private UserRole role;

    private Instant emailVerifiedAt;

    private String totpSecret;

    private Instant totpEnabledAt;

    private Long totpLastStep;

    /** 운영자가 정지한 시각. 인증 상태({@link #status})와 다른 축이다 (정책 10.8) */
    private Instant suspendedAt;

    /** 서명 차례·만료 임박 알림 메일을 받는다. 기본 켜짐 (정책 11.3 제2항) */
    @Column(nullable = false)
    private boolean notificationMailEnabled = true;

    private User(String email, String passwordHash, String name, String workPhone) {
        this.email = email;
        this.passwordHash = passwordHash;
        this.name = name;
        this.workPhone = workPhone;
        this.status = UserStatus.PENDING;
        this.role = UserRole.USER;
    }

    /**
     * 인증 대기 상태의 계정을 만든다. 이메일은 {@link #normalizeEmail(String)}로 정규화한 값이어야 한다.
     */
    public static User pending(String email, String passwordHash, String name, String workPhone) {
        return new User(email, passwordHash, name, workPhone);
    }

    /**
     * 인증 대기 상태의 운영자 계정을 만든다 (정책 10.3). 비밀번호는 설정 링크로 정할 때까지 쓸 수 없는 값을 넣는다.
     */
    public static User pendingOperator(String email, String unusablePasswordHash, String name) {
        User user = new User(email, unusablePasswordHash, name, null);
        user.role = UserRole.OPERATOR;
        return user;
    }

    /**
     * 첫 실행 때 서버 설정으로 만드는 운영자 계정 (정책 10.1 제2항). 이메일 인증을 마친 활성 상태다.
     */
    public static User bootstrapOperator(String email, String passwordHash, String name, Instant at) {
        User user = pendingOperator(email, passwordHash, name);
        user.verifyEmail(at);
        return user;
    }

    public boolean isOperator() {
        return role == UserRole.OPERATOR;
    }

    /** 이 계정으로 운영자 기능을 쓰려면 2단계 인증을 먼저 등록해야 하는지 (정책 10.2 제2항) */
    public boolean needsTwoFactorSetup() {
        return isOperator() && !isTwoFactorEnabled();
    }

    public static String normalizeEmail(String email) {
        return email.strip().toLowerCase(Locale.ROOT);
    }

    public boolean isActive() {
        return status == UserStatus.ACTIVE;
    }

    /**
     * 인증 대기 계정이 인증 기한을 넘겼는지. 넘긴 계정은 없는 것으로 취급한다 (정책 7.1).
     */
    public boolean isPendingExpired(Instant now, Duration verificationTtl) {
        return status == UserStatus.PENDING && !now.isBefore(getCreatedAt().plus(verificationTtl));
    }

    public void verifyEmail(Instant at) {
        this.status = UserStatus.ACTIVE;
        this.emailVerifiedAt = at;
    }

    /**
     * 기한이 지난 인증 대기 계정을 치워 같은 이메일로 다시 가입할 수 있게 한다.
     */
    public void discardExpiredPending(Instant at) {
        softDelete(at);
    }

    /**
     * 비밀번호를 정하기 전의 운영자 계정을 같은 이메일로 다시 추가할 때 이전 계정을 치운다 (정책 10.3 제3항).
     */
    public void discardPendingOperator(Instant at) {
        softDelete(at);
    }

    public void updateProfile(String name, String workPhone) {
        this.name = name;
        this.workPhone = workPhone;
    }

    public void changePasswordHash(String passwordHash) {
        this.passwordHash = passwordHash;
    }

    public void changeNotificationMail(boolean enabled) {
        this.notificationMailEnabled = enabled;
    }

    /** 정지된 계정인지 (정책 10.8). {@link #isActive()}는 인증 상태만 뜻하며 정지와 관계없다 */
    public boolean isSuspended() {
        return suspendedAt != null;
    }

    /** 정지한다. 인증을 마친 계정만 정지한다(DB CHECK {@code ck_users_suspended_active}) */
    public void suspend(Instant at) {
        this.suspendedAt = at;
    }

    public void unsuspend() {
        this.suspendedAt = null;
    }

    public boolean isTwoFactorEnabled() {
        return totpEnabledAt != null;
    }

    public boolean hasTwoFactorSecret() {
        return totpSecret != null;
    }

    /**
     * 2단계 인증 등록을 시작한다. 확인({@link #enableTwoFactor})하기 전까지는 꺼진 상태다.
     */
    public void startTwoFactorSetup(String encryptedSecret) {
        this.totpSecret = encryptedSecret;
        this.totpEnabledAt = null;
        this.totpLastStep = null;
    }

    public void enableTwoFactor(Instant at, long usedStep) {
        this.totpEnabledAt = at;
        this.totpLastStep = usedStep;
    }

    public void disableTwoFactor() {
        this.totpSecret = null;
        this.totpEnabledAt = null;
        this.totpLastStep = null;
    }

    public void markTotpStepUsed(long step) {
        this.totpLastStep = step;
    }

    /**
     * 탈퇴. 이름과 이메일은 증빙으로 남긴다 (정책 7.8, 7.9).
     */
    public void withdraw(Instant at) {
        softDelete(at);
    }
}
