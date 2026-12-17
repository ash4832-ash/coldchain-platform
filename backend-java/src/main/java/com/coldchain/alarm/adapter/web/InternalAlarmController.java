package com.coldchain.alarm.adapter.web;

import com.coldchain.alarm.application.AlarmService;
import com.coldchain.alarm.application.AlarmService.RaiseCommand;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.util.Map;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * [Inbound Adapter] Python 분석 엔진 전용 내부 API. WebConfig 의 인터셉터가 X-Internal-Key 가 없는 요청을 401 로 차단한다.
 *   POST /api/internal/alarms            이상 감지 → 알람 생성 요청.  응답 {"created": true/false}
 *                                        (false = 이미 같은 유형의 미해결 알람이 있어 새로 만들지 않음)
 *   POST /api/internal/alarms/recovered  센서 정상 복귀 통지.        응답 {"updated": 처리된 알람 수}
 */
@RestController
@RequestMapping("/api/internal/alarms")
class InternalAlarmController {

    record RaiseRequest(@NotNull Long freezerId, @NotBlank String type, @NotBlank String severity,
                        @NotBlank String message, Double temperatureC) {}

    record RecoveredRequest(@NotNull Long freezerId) {}

    private final AlarmService service;

    InternalAlarmController(AlarmService service) { this.service = service; }

    @PostMapping
    Map<String, Object> raise(@Valid @RequestBody RaiseRequest r) {
        var created = service.raise(new RaiseCommand(r.freezerId(), r.type(), r.severity(), r.message(), r.temperatureC()));
        return Map.of("created", created.isPresent());
    }

    @PostMapping("/recovered")
    Map<String, Object> recovered(@Valid @RequestBody RecoveredRequest r) {
        return Map.of("updated", service.markRecovered(r.freezerId()));
    }
}
