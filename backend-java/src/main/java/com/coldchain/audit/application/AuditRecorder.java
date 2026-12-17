package com.coldchain.audit.application;

import java.util.Map;

/**
 * [Outbound Port - 쓰기] 감사 로그 기록.
 * 핵심 규칙: 호출한 비즈니스 트랜잭션과 '같은 트랜잭션'에서 실행되어야 한다.
 *   → 시료 이동은 성공했는데 감사 기록이 빠지거나, 반대로 기록만 남는 불일치가 없다 (둘 다 커밋 or 둘 다 롤백).
 * 사용처: SampleService, AlarmService
 */
public interface AuditRecorder {
    /**
     * actorId    누가 (app_user.id)
     * action     무엇을 (예: SAMPLE_CHECK_IN, ALARM_ESCALATED)
     * entityType 어떤 대상 종류 (SAMPLE / ALARM)
     * entityId   대상 ID
     * detail     상세 내용(JSON 으로 저장) — 이전/이후 위치, 사유 등
     */
    void record(long actorId, String action, String entityType, String entityId, Map<String, Object> detail);
}
