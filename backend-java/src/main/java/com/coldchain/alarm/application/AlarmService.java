package com.coldchain.alarm.application;

import com.coldchain.alarm.application.AlarmRepository.RecoveryResult;
import com.coldchain.alarm.domain.Alarm;
import com.coldchain.audit.application.AuditRecorder;
import com.coldchain.common.ColdChainProperties;
import com.coldchain.common.DomainExceptions.ConflictException;
import com.coldchain.common.DomainExceptions.NotFoundException;
import com.coldchain.common.SystemUser;
import com.coldchain.freezer.application.FreezerQuery;
import com.coldchain.user.application.UserRepository;
import com.coldchain.user.domain.AppUser;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * [알람 유스케이스] 알람 생성 / 확인 / 조치 / 복구 통지 / 자동 격상. 이 시스템의 가장 핵심적인 업무 로직.
 *
 * ■ 알람 상태 전이
 *    (생성) OPEN ──(제한시간 초과)──▶ ESCALATED ──(제한시간 초과)──▶ ESCALATED(다음 단계)
 *      │                                  │
 *      └────────── acknowledge ───────────┴──▶ ACKNOWLEDGED ──(조치 완료/센서 복구)──▶ RESOLVED
 *
 * ■ 에스컬레이션 체인 (LEVEL_ROLE)
 *    level 0  OPERATOR  냉동고의 owner (최초 담당자)
 *    level 1  MANAGER   팀장    ← 제한 시간(기본 60초) 내 미확인 시 격상
 *    level 2  DIRECTOR  책임자  ← 다시 제한 시간 내 미확인 시 격상 (최종 단계)
 *
 * ■ 규제 준수 관점의 핵심 규칙
 *    센서가 정상으로 돌아와도(markRecovered) 미확인 알람은 닫지 않는다. → 반드시 사람이 확인(acknowledge)해야 종료.
 *
 * ■ 협력 객체
 *    AlarmRepository   알람 DB 접근              FreezerQuery  냉동고 담당자(owner) 조회
 *    UserRepository    격상 대상자/알림 수신자     AuditRecorder  모든 변경을 감사 로그로 기록
 *    NotificationPort  알림 발송                  ColdChainProperties  격상 제한 시간 설정
 *
 * ■ 호출하는 쪽
 *    InternalAlarmController(Python) → raise, markRecovered      AlarmController(사람) → find, acknowledge, resolve
 *    EscalationScheduler(10초마다)  → escalateOverdue
 */
@Service
public class AlarmService {

    /**
     * Python 이 보내는 알람 생성 명령(냉동고, 유형, 심각도, 메시지, 당시 온도).
     */
    public record RaiseCommand(long freezerId, String type, String severity, String message, Double temperatureC) {}

    // 에스컬레이션 단계(배열 인덱스) → 담당 역할. MAX_LEVEL 은 마지막 인덱스(=2)로, 이 단계에서는 더 이상 격상하지 않는다.
    private static final String[] LEVEL_ROLE = {"OPERATOR", "MANAGER", "DIRECTOR"};
    private static final int MAX_LEVEL = LEVEL_ROLE.length - 1;

    private final AlarmRepository alarms;
    private final FreezerQuery freezers;
    private final UserRepository users;
    private final AuditRecorder audit;
    private final NotificationPort notifier;
    private final ColdChainProperties props;

    public AlarmService(AlarmRepository alarms, FreezerQuery freezers, UserRepository users,
                        AuditRecorder audit, NotificationPort notifier, ColdChainProperties props) {
        this.alarms = alarms;
        this.freezers = freezers;
        this.users = users;
        this.audit = audit;
        this.notifier = notifier;
        this.props = props;
    }

    /**
     * 알람 조회. 필터를 지정하지 않으면 미해결(ACTIVE) 알람만.
     */
    @Transactional(readOnly = true)
    public List<Alarm> find(String filter, int limit) {
        return alarms.find(filter == null || filter.isBlank() ? "ACTIVE" : filter, limit);
    }

    /**
     * 알람 생성 (Python 분석 엔진이 이상을 감지하면 호출).
     *   1) 냉동고의 owner 를 최초 담당자로 결정  2) INSERT ... ON CONFLICT DO NOTHING 으로 중복 방지
     *   3) 새로 만들어졌을 때만 감사 로그 + 담당자 알림.   반환이 empty 면 "이미 같은 유형의 미해결 알람이 있음".
     */
    @Transactional
    public Optional<Alarm> raise(RaiseCommand c) {
        long ownerId = freezers.findOwnerId(c.freezerId())
                .orElseThrow(() -> new NotFoundException("냉동고를 찾을 수 없습니다: " + c.freezerId()));
        Optional<Long> id = alarms.insertIfAbsent(c.freezerId(), c.type(), c.severity(), c.message(),
                c.temperatureC(), ownerId);
        if (id.isEmpty()) {
            return Optional.empty();
        }
        Alarm alarm = load(id.get());
        Map<String, Object> d = new LinkedHashMap<>();
        d.put("freezer", alarm.freezerCode());
        d.put("type", alarm.type());
        d.put("severity", alarm.severity());
        d.put("message", alarm.message());
        d.put("temperatureC", alarm.temperatureC());
        audit.record(SystemUser.ID, "ALARM_RAISED", "ALARM", String.valueOf(alarm.id()), d);
        users.findById(ownerId).ifPresent(u -> notifier.notify(u, alarm, "신규 알람 발생"));
        return Optional.of(alarm);
    }

    /**
     * 담당자가 알람을 "확인"(내가 인지했다)했을 때. 에스컬레이션이 멈춘다.
     * 이미 센서가 정상 복귀(recoveredAt)한 알람이면 확인과 동시에 RESOLVED 로 종료한다.
     */
    @Transactional
    public Alarm acknowledge(long actorId, long alarmId, String comment) {
        Alarm a = load(alarmId);
        if ("ACKNOWLEDGED".equals(a.status()) || "RESOLVED".equals(a.status())) {
            throw new ConflictException("이미 확인(또는 해결)된 알람입니다.");
        }
        boolean alreadyRecovered = a.recoveredAt() != null;   // 이미 정상 복귀했다면 확인과 동시에 종료
        alarms.acknowledge(alarmId, actorId, comment, alreadyRecovered ? "RESOLVED" : "ACKNOWLEDGED");
        Map<String, Object> d = new LinkedHashMap<>();
        d.put("freezer", a.freezerCode());
        d.put("type", a.type());
        d.put("comment", comment == null ? "" : comment);
        d.put("autoResolved", alreadyRecovered);
        audit.record(actorId, "ALARM_ACKNOWLEDGED", "ALARM", String.valueOf(alarmId), d);
        return load(alarmId);
    }

    /**
     * "조치 완료". 확인 단계를 건너뛰어도 되며(미확인이면 확인 정보도 함께 채움) 조치 내용(comment)은 필수.
     */
    @Transactional
    public Alarm resolve(long actorId, long alarmId, String comment) {
        Alarm a = load(alarmId);
        if ("RESOLVED".equals(a.status())) {
            throw new ConflictException("이미 해결된 알람입니다.");
        }
        alarms.resolve(alarmId, actorId, comment);
        Map<String, Object> d = new LinkedHashMap<>();
        d.put("freezer", a.freezerCode());
        d.put("type", a.type());
        d.put("comment", comment);
        audit.record(actorId, "ALARM_RESOLVED", "ALARM", String.valueOf(alarmId), d);
        return load(alarmId);
    }

    /**
     * 센서 정상 복귀 통지(Python 호출). 확인된 알람은 종료, 미확인 알람은 "복구됨" 표시만 하고 사람이 확인할 때까지 유지한다(규제 준수).
     */
    @Transactional
    public int markRecovered(long freezerId) {
        List<RecoveryResult> results = alarms.markRecovered(freezerId);
        for (RecoveryResult r : results) {
            audit.record(SystemUser.ID, "ALARM_RECOVERED", "ALARM", String.valueOf(r.alarmId()),
                    Map.of("status", r.status(), "freezerId", freezerId));
        }
        return results.size();
    }

    /**
     * 스케줄러가 10초마다 호출. 제한 시간 안에 확인되지 않은 알람을 다음 단계 담당자에게 격상한다.
     *   처리: 대상 조회(행 잠금) → 다음 단계 역할의 사용자 찾기 → 담당자/단계 갱신 → 감사 로그 → 알림 발송
     *   다음 단계 사용자가 없으면 그 알람은 건너뛴다. 반환값은 격상한 알람 수.
     */
    @Transactional
    public int escalateOverdue() {
        List<Alarm> overdue = alarms.findEscalationCandidates(props.escalation().timeoutSeconds(), MAX_LEVEL);
        int escalated = 0;
        for (Alarm a : overdue) {
            int next = a.escalationLevel() + 1;
            Optional<AppUser> target = users.findFirstByRole(LEVEL_ROLE[next]);
            if (target.isEmpty()) {
                continue;
            }
            alarms.escalate(a.id(), next, target.get().id());
            Map<String, Object> d = new LinkedHashMap<>();
            d.put("freezer", a.freezerCode());
            d.put("type", a.type());
            d.put("level", next);
            d.put("from", a.assigneeName());
            d.put("to", target.get().displayName());
            audit.record(SystemUser.ID, "ALARM_ESCALATED", "ALARM", String.valueOf(a.id()), d);
            notifier.notify(target.get(), a, "미확인 알람 격상 (단계 " + next + ")");
            escalated++;
        }
        return escalated;
    }

    /**
     * 알람 조회 + 없으면 404.
     */
    private Alarm load(long id) {
        return alarms.findById(id).orElseThrow(() -> new NotFoundException("알람을 찾을 수 없습니다: " + id));
    }
}
