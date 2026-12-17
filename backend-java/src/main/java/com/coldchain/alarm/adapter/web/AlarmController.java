package com.coldchain.alarm.adapter.web;

import com.coldchain.alarm.application.AlarmService;
import com.coldchain.alarm.domain.Alarm;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * [Inbound Adapter] 사람(운영자)이 사용하는 알람 REST API.
 *   GET  /api/alarms?filter=ACTIVE|ALL|RESOLVED   알람 목록 (화면 5초 폴링)
 *   POST /api/alarms/{id}/acknowledge             확인
 *   POST /api/alarms/{id}/resolve                 조치 완료 (조치 내용 필수)
 */
@RestController
@RequestMapping("/api/alarms")
class AlarmController {

    record AckRequest(String comment) {}

    record ResolveRequest(@NotBlank String comment) {}

    private final AlarmService service;

    AlarmController(AlarmService service) { this.service = service; }

    @GetMapping
    List<Alarm> list(@RequestParam(defaultValue = "ACTIVE") String filter,
                     @RequestParam(defaultValue = "100") int limit) {
        return service.find(filter, Math.min(limit, 300));
    }

    @PostMapping("/{id}/acknowledge")
    Alarm acknowledge(@RequestHeader(value = "X-User-Id", defaultValue = "2") long actor, @PathVariable long id,
                      @RequestBody(required = false) AckRequest r) {
        return service.acknowledge(actor, id, r == null ? null : r.comment());
    }

    @PostMapping("/{id}/resolve")
    Alarm resolve(@RequestHeader(value = "X-User-Id", defaultValue = "2") long actor, @PathVariable long id,
                  @Valid @RequestBody ResolveRequest r) {
        return service.resolve(actor, id, r.comment());
    }
}
