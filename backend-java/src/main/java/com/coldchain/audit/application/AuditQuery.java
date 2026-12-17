package com.coldchain.audit.application;

import com.fasterxml.jackson.databind.JsonNode;
import java.time.OffsetDateTime;
import java.util.List;

/**
 * [Read-side Port] 감사 로그 조회/검증용 (CQRS-lite: 읽기와 쓰기 포트를 분리). 구현체는 JdbcAudit 하나가 둘 다 구현한다.
 */
public interface AuditQuery {
    /**
     * 화면에 보여줄 감사 로그 1행. detail 은 JSON 을 JsonNode 로 그대로 전달해 프론트에서 객체로 쓴다.
     */
    record AuditEntry(long id, OffsetDateTime occurredAt, long actorId, String actorName, String action,
                      String entityType, String entityId, JsonNode detail, String hash) {}

    List<AuditEntry> search(String entityType, int limit);

    /**
     * DB 함수 verify_audit_chain() 으로 해시 체인 전체 검증. 한 건이라도 변조되면 false.
     */
    boolean verifyChain();
}
