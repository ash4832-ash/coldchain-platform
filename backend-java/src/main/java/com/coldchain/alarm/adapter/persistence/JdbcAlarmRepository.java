package com.coldchain.alarm.adapter.persistence;

import com.coldchain.alarm.application.AlarmRepository;
import com.coldchain.alarm.domain.Alarm;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * AlarmRepository 의 JDBC 구현체(Outbound Adapter). 이 클래스의 SQL 이 알람 동작의 핵심이다.
 *   - BASE            alarm ⨝ freezer ⟕ 담당자 ⟕ 확인자 를 JOIN 하는 공통 SELECT (화면에 이름을 보여주기 위함)
 *   - insertIfAbsent  부분 유니크 인덱스 + ON CONFLICT DO NOTHING 으로 중복 알람 방지
 *   - findEscalationCandidates  FOR UPDATE SKIP LOCKED 로 다중 서버에서도 중복 격상 방지
 *   - markRecovered   UPDATE ... RETURNING 으로 복구 처리된 알람 목록을 한 번에 받아 감사 로그에 사용
 */
@Repository
class JdbcAlarmRepository implements AlarmRepository {

    private static final String BASE = """
            SELECT a.id, a.freezer_id, f.code AS freezer_code, a.type, a.severity, a.message, a.temperature_c,
                   a.status, a.escalation_level, a.assignee_id, au.display_name AS assignee_name,
                   a.detected_at, a.last_escalated_at, a.acknowledged_at, ku.display_name AS acknowledged_by_name,
                   a.recovered_at, a.resolved_at, a.comment
            FROM alarm a
            JOIN freezer f ON f.id = a.freezer_id
            LEFT JOIN app_user au ON au.id = a.assignee_id
            LEFT JOIN app_user ku ON ku.id = a.acknowledged_by
            """;

    // ResultSet → Alarm. temperature_c 는 NULL 가능한 numeric 이라 BigDecimal 로 읽은 뒤 null 검사 후 double 로 변환.
    private static final RowMapper<Alarm> MAPPER = (rs, i) -> {
        BigDecimal temp = rs.getBigDecimal("temperature_c");
        return new Alarm(rs.getLong("id"), rs.getLong("freezer_id"), rs.getString("freezer_code"),
                rs.getString("type"), rs.getString("severity"), rs.getString("message"),
                temp == null ? null : temp.doubleValue(), rs.getString("status"), rs.getInt("escalation_level"),
                rs.getObject("assignee_id", Long.class), rs.getString("assignee_name"),
                rs.getObject("detected_at", OffsetDateTime.class), rs.getObject("last_escalated_at", OffsetDateTime.class),
                rs.getObject("acknowledged_at", OffsetDateTime.class), rs.getString("acknowledged_by_name"),
                rs.getObject("recovered_at", OffsetDateTime.class), rs.getObject("resolved_at", OffsetDateTime.class),
                rs.getString("comment"));
    };

    private final JdbcClient jdbc;

    JdbcAlarmRepository(JdbcClient jdbc) { this.jdbc = jdbc; }

    /**
     * 알람 INSERT.
     * ON CONFLICT (freezer_id, type) WHERE status <> 'RESOLVED' DO NOTHING
     *   → db/02_schema.sql 의 부분 유니크 인덱스(ux_alarm_active)와 짝. 같은 냉동고·같은 유형의 미해결 알람이 이미 있으면
     *     아무 것도 하지 않아 RETURNING 결과가 비고, optional() 이 empty 가 된다.
     */
    @Override
    public Optional<Long> insertIfAbsent(long freezerId, String type, String severity, String message,
                                         Double temperatureC, long assigneeId) {
        return jdbc.sql("""
                INSERT INTO alarm (freezer_id, type, severity, message, temperature_c, assignee_id)
                VALUES (:fid, :type, :severity, :message, :temp, :assignee)
                ON CONFLICT (freezer_id, type) WHERE status <> 'RESOLVED' DO NOTHING
                RETURNING id
                """)
                .param("fid", freezerId).param("type", type).param("severity", severity)
                .param("message", message).param("temp", temperatureC).param("assignee", assigneeId)
                .query(Long.class).optional();
    }

    @Override
    public Optional<Alarm> findById(long id) {
        return jdbc.sql(BASE + " WHERE a.id = :id").param("id", id).query(MAPPER).optional();
    }

    /**
     * 알람 목록. 필터: ALL(전체) / ACTIVE(미해결) / 특정 상태.
     * 정렬: 미해결을 먼저, 그 안에서는 최신 발생순 (CASE WHEN 으로 해결된 알람을 뒤로 보냄).
     */
    @Override
    public List<Alarm> find(String filter, int limit) {
        return jdbc.sql(BASE + """
                WHERE (:filter = 'ALL' OR (:filter = 'ACTIVE' AND a.status <> 'RESOLVED') OR a.status = :filter)
                ORDER BY CASE WHEN a.status = 'RESOLVED' THEN 1 ELSE 0 END, a.detected_at DESC
                LIMIT :limit
                """)
                .param("filter", filter).param("limit", limit)
                .query(MAPPER).list();
    }

    /**
     * 확인 처리. 새 상태가 RESOLVED(이미 복구된 알람)면 resolved_at 도 함께 기록, 아니면 기존 값 유지.
     */
    @Override
    public void acknowledge(long id, long userId, String comment, String newStatus) {
        jdbc.sql("""
                UPDATE alarm
                   SET status = :status, acknowledged_by = :uid, acknowledged_at = now(), comment = :comment,
                       resolved_at = CASE WHEN :status = 'RESOLVED' THEN now() ELSE resolved_at END
                 WHERE id = :id
                """)
                .param("status", newStatus).param("uid", userId).param("comment", comment).param("id", id).update();
    }

    /**
     * 조치 완료. 확인자 정보가 비어 있으면(확인 없이 바로 조치) COALESCE 로 지금 사용자/시각을 채운다.
     */
    @Override
    public void resolve(long id, long userId, String comment) {
        jdbc.sql("""
                UPDATE alarm
                   SET status = 'RESOLVED', resolved_at = now(), comment = :comment,
                       acknowledged_by = COALESCE(acknowledged_by, :uid),
                       acknowledged_at = COALESCE(acknowledged_at, now())
                 WHERE id = :id
                """)
                .param("comment", comment).param("uid", userId).param("id", id).update();
    }

    /**
     * 격상 대상 조회.
     *   조건: 상태가 OPEN/ESCALATED(아직 확인 전) + 최대 단계 미만 + 마지막 격상(또는 발생) 후 제한 시간 경과
     *   FOR UPDATE OF a SKIP LOCKED: 조회한 알람 행을 잠그고, 다른 서버가 이미 잠근 행은 건너뛴다
     *     → 서버가 여러 대여도 같은 알람이 두 번 격상되지 않는다.
     *   make_interval(secs => ...): 초 단위 숫자를 PostgreSQL interval 로 변환.
     */
    @Override
    public List<Alarm> findEscalationCandidates(long timeoutSeconds, int maxLevel) {
        // FOR UPDATE SKIP LOCKED: 서버가 여러 대여도 같은 알람을 중복 격상하지 않는다.
        return jdbc.sql(BASE + """
                WHERE a.status IN ('OPEN', 'ESCALATED')
                  AND a.escalation_level < :maxLevel
                  AND a.last_escalated_at < now() - make_interval(secs => CAST(:secs AS double precision))
                ORDER BY a.detected_at
                FOR UPDATE OF a SKIP LOCKED
                """)
                .param("maxLevel", maxLevel).param("secs", timeoutSeconds)
                .query(MAPPER).list();
    }

    /**
     * 격상: 단계 +1, 담당자를 상위 역할 사용자로 교체, last_escalated_at 갱신(다음 격상 타이머 재시작), 상태 ESCALATED.
     */
    @Override
    public void escalate(long id, int level, long assigneeId) {
        jdbc.sql("""
                UPDATE alarm SET status = 'ESCALATED', escalation_level = :level, assignee_id = :assignee,
                                 last_escalated_at = now()
                 WHERE id = :id
                """)
                .param("level", level).param("assignee", assigneeId).param("id", id).update();
    }

    /**
     * 센서 복구 반영 (한 UPDATE 문으로 처리).
     *   - recovered_at: 아직 비어 있을 때만 현재 시각 기록 (COALESCE)
     *   - 이미 ACKNOWLEDGED 인 알람 → RESOLVED 로 종료 / 아직 미확인인 알람 → 상태 유지(사람이 확인해야 함)
     *   - UPDATE 문 안의 CASE 는 '변경 전' 값을 기준으로 평가되므로 status/resolved_at 순서에 상관없이 일관된다.
     *   - RETURNING 으로 영향받은 알람 목록을 돌려받는다.
     */
    @Override
    public List<RecoveryResult> markRecovered(long freezerId) {
        return jdbc.sql("""
                UPDATE alarm
                   SET recovered_at = COALESCE(recovered_at, now()),
                       resolved_at  = CASE WHEN status = 'ACKNOWLEDGED' THEN now() ELSE resolved_at END,
                       status       = CASE WHEN status = 'ACKNOWLEDGED' THEN 'RESOLVED' ELSE status END
                 WHERE freezer_id = :fid AND status <> 'RESOLVED' AND recovered_at IS NULL
                RETURNING id, status
                """)
                .param("fid", freezerId)
                .query((rs, i) -> new RecoveryResult(rs.getLong("id"), rs.getString("status")))
                .list();
    }
}
