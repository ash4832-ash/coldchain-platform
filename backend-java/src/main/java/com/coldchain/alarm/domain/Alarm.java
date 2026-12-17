package com.coldchain.alarm.domain;

import java.time.OffsetDateTime;

/**
 * 알람 1건(조회용). 알람 테이블 + 냉동고 코드 + 담당자/확인자 이름을 JOIN 한 결과.
 *
 * ■ 주요 필드의 의미
 *   status           OPEN(미확인) → ESCALATED(격상됨) → ACKNOWLEDGED(확인됨) → RESOLVED(해결)
 *   escalationLevel  0=담당자, 1=팀장, 2=책임자 (미확인 상태가 지속되면 1씩 증가)
 *   assignee*        현재 담당자 (격상될 때마다 바뀐다)
 *   recoveredAt      센서가 정상으로 돌아온 시각. 이 값이 있어도 사람이 확인하기 전에는 알람이 닫히지 않는다.
 */
public record Alarm(long id, long freezerId, String freezerCode, String type, String severity, String message,
                    Double temperatureC, String status, int escalationLevel, Long assigneeId, String assigneeName,
                    OffsetDateTime detectedAt, OffsetDateTime lastEscalatedAt, OffsetDateTime acknowledgedAt,
                    String acknowledgedByName, OffsetDateTime recoveredAt, OffsetDateTime resolvedAt, String comment) {}
