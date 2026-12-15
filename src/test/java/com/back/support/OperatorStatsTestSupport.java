package com.back.support;

import static org.assertj.core.api.Assertions.assertThat;

import com.back.operator.api.OperatorStatsDto;
import com.back.operator.application.OperatorStatsQueryService;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * 운영 통계 테스트 베이스 (TEST_SPEC 10장 "운영 통계", STAT-*). 통계 대상 행은 SQL로 직접 넣는다.
 * <p>
 * 기준 시각은 {@link #NOW}(한국 2026-12-11 12:00)다. 각 테스트가 {@link #moveTo(Instant)}로 시계를 옮긴다.
 * 그룹·운영자 픽스처(alice, bob, G, S, S2, op1, op0)는 실제 현재 시각에 만들어지므로, 현황은 실행 전 값과의 차이로 단정하고
 * 추이는 픽스처가 만들어진 날짜(오늘 이후)를 범위에 넣지 않는다.
 */
public abstract class OperatorStatsTestSupport extends OperatorTestSupport {

    protected static final ZoneId KST = ZoneId.of("Asia/Seoul");
    /** 기준 시각: 2026-12-11T03:00:00Z (한국 12-11 12:00) */
    protected static final Instant NOW = Instant.parse("2026-12-11T03:00:00Z");
    protected static final String OVERVIEW = "/api/v1/operator/stats/overview";
    protected static final String TRENDS = "/api/v1/operator/stats/trends";

    @Autowired
    protected OperatorStatsQueryService statsService;

    private int seq;

    // --- 시계 ---

    protected void moveTo(Instant at) {
        clock.advance(Duration.between(clock.instant(), at));
        assertThat(clock.instant()).isEqualTo(at);
    }

    /** 한국 날짜의 정오 */
    protected static Instant kstNoon(String date) {
        return LocalDate.parse(date).atTime(LocalTime.NOON).atZone(KST).toInstant();
    }

    protected static Timestamp ts(Instant at) {
        return at == null ? null : Timestamp.from(at);
    }

    // --- 서비스 호출 ---

    protected OperatorStatsDto.OverviewRes overview() {
        return as(op1, () -> statsService.overview(op1));
    }

    protected OperatorStatsDto.TrendsRes trends(OperatorStatsDto.Unit unit, String from, String to) {
        return as(op1, () -> statsService.trends(op1, unit,
                from == null ? null : LocalDate.parse(from), to == null ? null : LocalDate.parse(to)));
    }

    /** 시작일이 {@code date}인 버킷 */
    protected static OperatorStatsDto.Bucket bucket(OperatorStatsDto.TrendsRes res, String date) {
        LocalDate start = LocalDate.parse(date);
        return res.buckets().stream().filter(b -> b.start().equals(start)).findFirst()
                .orElseThrow(() -> new AssertionError("버킷 없음: " + date + " in " + res.buckets()));
    }

    // --- 이용자 ---

    /** 이름이 겹치지 않는 활성 이용자 */
    protected long newUser() {
        int n = ++seq;
        return createUser("stat" + n + "@example.com", "통계" + n, null);
    }

    protected void setUser(long userId, String status, String role, Instant verifiedAt, Instant deletedAt) {
        jdbcTemplate.update("""
                UPDATE users SET status = ?, role = ?, email_verified_at = ?, deleted_at = ? WHERE id = ?""",
                status, role, ts(verifiedAt), ts(deletedAt), userId);
    }

    protected void setCreatedAt(long userId, Instant at) {
        jdbcTemplate.update("UPDATE users SET created_at = ? WHERE id = ?", ts(at), userId);
    }

    protected void enableTwoFactorRow(long userId) {
        jdbcTemplate.update("UPDATE users SET totp_secret = 'x', totp_enabled_at = ? WHERE id = ?",
                ts(clock.instant()), userId);
    }

    // --- 그룹·스페이스 ---

    /** G에 담당자 없는 새 스페이스 */
    protected long newSpace() {
        return createSpace(alice, g, "통계 스페이스 " + (++seq));
    }

    protected void deleteSpaceRow(long spaceId, Instant at) {
        jdbcTemplate.update("UPDATE space SET deleted_at = ? WHERE id = ?", ts(at), spaceId);
    }

    protected void deleteGroupRow(long groupId, Instant at) {
        jdbcTemplate.update("UPDATE groups SET deleted_at = ? WHERE id = ?", ts(at), groupId);
    }

    // --- 인계 ---

    /**
     * G의 스페이스에 인계 행을 넣는다. 인계자 bob, 인수자 carol. 서명 단계면 진행 중 인수자를 채운다.
     * 완료는 관리자 서명자 alice, 취소는 {@code cancelReason}을 쓴다.
     */
    protected long insertHandover(long spaceId, String status, Instant startedAt, Instant expiresAt, Instant endedAt,
            String cancelReason) {
        boolean signing = !status.equals("COMPLETED") && !status.equals("CANCELED");
        return jdbcTemplate.queryForObject("""
                INSERT INTO handover (space_id, group_id, assignor_id, receiver_id, ongoing_receiver_id, status,
                                      snapshot, started_at, expires_at, admin_signer_id, ended_at, cancel_reason,
                                      rejection_reason, created_at, updated_at)
                VALUES (?, ?, ?, ?, ?, ?, '{}'::jsonb, ?, ?, ?, ?, ?, ?, ?, ?) RETURNING id""", Long.class,
                spaceId, g, bob, carol, signing ? carol : null, status, ts(startedAt), ts(expiresAt),
                status.equals("COMPLETED") ? alice : null, ts(endedAt), cancelReason,
                "REJECTED".equals(cancelReason) ? "거부 사유" : null, ts(startedAt), ts(startedAt));
    }

    protected long insertSigning(long spaceId, Instant startedAt, Instant expiresAt) {
        return insertHandover(spaceId, "RECEIVER_TURN", startedAt, expiresAt, null, null);
    }

    // --- 파일 ---

    protected long insertFolder(long spaceId, Long parentId, boolean trashed) {
        String name = "폴더" + (++seq);
        return jdbcTemplate.queryForObject("""
                INSERT INTO drive_item (space_id, parent_id, type, name, name_key, depth, trashed_at, trashed_by,
                                        created_at, updated_at)
                VALUES (?, ?, 'FOLDER', ?, ?, ?, ?, ?, ?, ?) RETURNING id""", Long.class,
                spaceId, parentId, name, name, parentId == null ? 1 : 2, trashed ? ts(clock.instant()) : null,
                trashed ? bob : null, ts(clock.instant()), ts(clock.instant()));
    }

    protected long insertFile(long spaceId, Long parentId, long size) {
        String name = "파일" + (++seq) + ".txt";
        return jdbcTemplate.queryForObject("""
                INSERT INTO drive_item (space_id, parent_id, type, name, name_key, depth, size, content_type,
                                        storage_key, uploader_id, created_at, updated_at)
                VALUES (?, ?, 'FILE', ?, ?, ?, ?, 'text/plain', ?, ?, ?, ?) RETURNING id""", Long.class,
                spaceId, parentId, name, name, parentId == null ? 1 : 2, size,
                "spaces/" + spaceId + "/files/" + UUID.randomUUID(), bob, ts(clock.instant()), ts(clock.instant()));
    }

    protected long insertTrashedFile(long spaceId, long size) {
        long id = insertFile(spaceId, null, size);
        jdbcTemplate.update("UPDATE drive_item SET trashed_at = ?, trashed_by = ? WHERE id = ?",
                ts(clock.instant()), bob, id);
        return id;
    }

    // --- 자료 반영·대화 ---

    protected void insertFileJob(long spaceId, long itemId, String status) {
        jdbcTemplate.update("""
                INSERT INTO embedding_job (space_id, source_type, drive_item_id, status, next_attempt_at,
                                           created_at, updated_at)
                VALUES (?, 'FILE', ?, ?, ?, ?, ?)""", spaceId, itemId, status, ts(clock.instant()),
                ts(clock.instant()), ts(clock.instant()));
    }

    protected void insertDocumentJob(long spaceId, long documentId, String status) {
        jdbcTemplate.update("""
                INSERT INTO embedding_job (space_id, source_type, document_id, status, next_attempt_at,
                                           created_at, updated_at)
                VALUES (?, 'DOCUMENT', ?, ?, ?, ?, ?)""", spaceId, documentId, status, ts(clock.instant()),
                ts(clock.instant()), ts(clock.instant()));
    }

    /** 스페이스의 작성 중 문서(빈 본문) */
    protected long insertDraftDocument(long spaceId) {
        return jdbcTemplate.queryForObject("""
                INSERT INTO handover_document (space_id, author_id, title, content, schema_version, status,
                                               created_at, updated_at)
                VALUES (?, ?, '통계 문서', '[]'::jsonb, 1, 'DRAFT', ?, ?) RETURNING id""", Long.class,
                spaceId, bob, ts(clock.instant()), ts(clock.instant()));
    }

    protected void insertChatMessage(long spaceId, long userId, String question, Instant createdAt, Instant resetAt) {
        jdbcTemplate.update("""
                INSERT INTO chat_message (space_id, user_id, question, answer, sources, created_at, updated_at,
                                          created_by, updated_by, deleted_at)
                VALUES (?, ?, ?, '답변', '[]'::jsonb, ?, ?, ?, ?, ?)""", spaceId, userId, question,
                ts(createdAt), ts(createdAt), userId, userId, ts(resetAt));
    }

    // --- 정리 ---

    /** 모든 테이블을 비운다(빈 DB 케이스용). 정리와 같은 방식으로 {@code app.purge}를 켠 트랜잭션에서 지운다 */
    protected void truncateAll() {
        transactionTemplate.executeWithoutResult(status -> {
            jdbcTemplate.queryForObject("SELECT set_config('app.purge', 'on', true)", String.class);
            jdbcTemplate.execute("TRUNCATE recovery_code, storage_deletion, users RESTART IDENTITY CASCADE");
        });
        assertThat(count("SELECT count(*) FROM users")).isZero();
        assertThat(count("SELECT count(*) FROM groups")).isZero();
    }

    protected static List<String> dates(OperatorStatsDto.TrendsRes res) {
        return res.buckets().stream().map(b -> b.start() + "~" + b.end()).toList();
    }
}
