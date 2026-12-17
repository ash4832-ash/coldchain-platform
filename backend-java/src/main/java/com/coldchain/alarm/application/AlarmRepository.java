package com.coldchain.alarm.application;

import com.coldchain.alarm.domain.Alarm;
import java.util.List;
import java.util.Optional;

/**
 * [Outbound Port] 알람 저장소 인터페이스. 구현: JdbcAlarmRepository.
 * AlarmService 의 업무 로직이 필요로 하는 DB 동작만 메서드로 정의했다.
 */
public interface AlarmRepository {
    /**
     * 복구 처리 결과(알람 ID + 처리 후 상태). 감사 로그에 어떤 알람이 어떻게 바뀌었는지 남기기 위한 값.
     */
    record RecoveryResult(long alarmId, String status) {}

    /**
     * 동일 냉동고·동일 유형의 미해결 알람이 이미 있으면 empty (중복 알람 방지). 새로 만들었으면 생성된 ID.
     */
    Optional<Long> insertIfAbsent(long freezerId, String type, String severity, String message,
                                  Double temperatureC, long assigneeId);

    Optional<Alarm> findById(long id);

    /** filter: ACTIVE | ALL | OPEN | ESCALATED | ACKNOWLEDGED | RESOLVED */
    List<Alarm> find(String filter, int limit);

    /**
     * 확인 처리. newStatus 는 보통 ACKNOWLEDGED, 이미 센서가 복구된 알람이면 RESOLVED 로 바로 종료.
     */
    void acknowledge(long id, long userId, String comment, String newStatus);

    void resolve(long id, long userId, String comment);

    /**
     * 제한 시간 내 미확인인 격상 대상 알람 조회(행 잠금 포함). 최대 단계(maxLevel)에 도달한 알람은 제외.
     */
    List<Alarm> findEscalationCandidates(long timeoutSeconds, int maxLevel);

    void escalate(long id, int level, long assigneeId);

    /**
     * 센서 복구 표시: 확인된 알람은 종료, 미확인 알람은 recovered_at 만 기록(사람이 확인할 때까지 유지).
     */
    List<RecoveryResult> markRecovered(long freezerId);
}
