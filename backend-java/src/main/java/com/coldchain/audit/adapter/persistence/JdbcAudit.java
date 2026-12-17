package com.coldchain.audit.adapter.persistence;

import com.coldchain.audit.application.AuditQuery;
import com.coldchain.audit.application.AuditRecorder;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * 감사 로그 쓰기(AuditRecorder) + 읽기(AuditQuery) 를 한 클래스가 구현하는 어댑터.
 *
 * ■ 중요: Java 는 INSERT 만 한다.
 *   occurred_at, id, prev_hash, hash 는 DB 트리거(audit_log_before_insert)가 채운다.
 *   → 애플리케이션 버그/개발자가 값을 조작할 수 없고, UPDATE/DELETE 는 트리거가 막는다. (db/02_schema.sql 참고)
 */
@Repository
class JdbcAudit implements AuditRecorder, AuditQuery {

    private final JdbcClient jdbc;
    private final ObjectMapper mapper;

    JdbcAudit(JdbcClient jdbc, ObjectMapper mapper) {
        this.jdbc = jdbc;
        this.mapper = mapper;
    }

    /**
     * detail(Map) 을 JSON 문자열로 직렬화해 jsonb 컬럼에 저장한다. CAST(:detail AS jsonb) 로 문자열 → jsonb 변환.
     */
    @Override
    public void record(long actorId, String action, String entityType, String entityId, Map<String, Object> detail) {
        String json;
        try {
            json = mapper.writeValueAsString(detail == null ? Map.of() : detail);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("감사 로그 직렬화 실패", e);
        }
        jdbc.sql("""
                INSERT INTO audit_log (actor_id, action, entity_type, entity_id, detail)
                VALUES (:actor, :action, :type, :eid, CAST(:detail AS jsonb))
                """)
                .param("actor", actorId).param("action", action).param("type", entityType)
                .param("eid", entityId).param("detail", json)
                .update();
    }

    /**
     * 감사 로그 최신순 조회. entityType 이 null 이면 전체, 값이 있으면 그 종류만 (null 파라미터의 타입 추론 오류를 막기 위해 CAST 사용). 작업자 이름은 app_user 와 JOIN.
     */
    @Override
    public List<AuditEntry> search(String entityType, int limit) {
        return jdbc.sql("""
                SELECT a.id, a.occurred_at, a.actor_id, u.display_name, a.action, a.entity_type, a.entity_id,
                       a.detail::text AS detail, a.hash
                FROM audit_log a JOIN app_user u ON u.id = a.actor_id
                WHERE (CAST(:type AS text) IS NULL OR a.entity_type = CAST(:type AS text))
                ORDER BY a.id DESC LIMIT :limit
                """)
                .param("type", entityType).param("limit", limit)
                .query((rs, i) -> {
                    try {
                        return new AuditEntry(rs.getLong("id"), rs.getObject("occurred_at", OffsetDateTime.class),
                                rs.getLong("actor_id"), rs.getString("display_name"), rs.getString("action"),
                                rs.getString("entity_type"), rs.getString("entity_id"),
                                mapper.readTree(rs.getString("detail")), rs.getString("hash"));
                    } catch (JsonProcessingException e) {
                        throw new IllegalStateException(e);
                    }
                }).list();
    }

    @Override
    public boolean verifyChain() {
        Boolean ok = jdbc.sql("SELECT verify_audit_chain()").query(Boolean.class).single();
        return Boolean.TRUE.equals(ok);
    }
}
