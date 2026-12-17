package com.coldchain.sample.adapter.web;

import com.coldchain.sample.application.SampleService;
import com.coldchain.sample.application.SampleService.CheckInCommand;
import com.coldchain.sample.domain.SampleView;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * [Inbound Adapter] 시료 REST API. 컨트롤러는 '요청 검증 + Service 호출 + 응답' 만 하고 업무 규칙은 SampleService 에 있다.
 *
 *   GET  /api/samples?status=&q=&freezerId=   검색
 *   POST /api/samples                         신규 입고 (201)
 *   POST /api/samples/{id}/check-out          출고
 *   POST /api/samples/{id}/return             재입고 (slotId 필요)
 *   POST /api/samples/{id}/move               슬롯 이동 (slotId 필요)
 *   POST /api/samples/{id}/discard            폐기
 *
 * 작업자: X-User-Id 헤더(프론트 상단 드롭다운). 감사 로그의 '누가' 로 기록된다. (데모용 — 운영에서는 JWT 등 인증으로 대체)
 */
@RestController
@RequestMapping("/api/samples")
class SampleController {

    /**
     * 요청 DTO(record) + Bean Validation. 검증 실패는 GlobalExceptionHandler 가 400 으로 응답.
     */
    record CheckInRequest(@NotBlank String name, @NotBlank String cellLine, @Min(1) int passage,
                          String notes, @NotNull Long slotId) {}

    record ReasonRequest(String reason) {}

    record SlotRequest(@NotNull Long slotId, String reason) {}

    // 작업자 식별 헤더명. 프론트 http.ts 가 모든 요청에 자동으로 붙인다.
    private static final String ACTOR = "X-User-Id";

    private final SampleService service;

    SampleController(SampleService service) { this.service = service; }

    @GetMapping
    List<SampleView> search(@RequestParam(required = false) String status,
                            @RequestParam(required = false) String q,
                            @RequestParam(required = false) Long freezerId,
                            @RequestParam(defaultValue = "200") int limit) {
        return service.search(status, q, freezerId, Math.min(limit, 500));
    }

    /**
     * 신규 입고. 201 Created. 입력 검증(@Valid) → SampleService.checkIn
     */
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    SampleView checkIn(@RequestHeader(value = ACTOR, defaultValue = "2") long actor, @Valid @RequestBody CheckInRequest r) {
        return service.checkIn(actor, new CheckInCommand(r.name(), r.cellLine(), r.passage(), r.notes(), r.slotId()));
    }

    /**
     * 출고. 요청 본문(사유)은 선택이라 required=false.
     */
    @PostMapping("/{id}/check-out")
    SampleView checkOut(@RequestHeader(value = ACTOR, defaultValue = "2") long actor, @PathVariable long id,
                        @RequestBody(required = false) ReasonRequest r) {
        return service.checkOut(actor, id, r == null ? null : r.reason());
    }

    /**
     * 재입고. 새 보관 슬롯(slotId) 필수.
     */
    @PostMapping("/{id}/return")
    SampleView returnToStorage(@RequestHeader(value = ACTOR, defaultValue = "2") long actor, @PathVariable long id,
                               @Valid @RequestBody SlotRequest r) {
        return service.returnToStorage(actor, id, r.slotId(), r.reason());
    }

    /**
     * 슬롯 이동. 새 슬롯(slotId) 필수.
     */
    @PostMapping("/{id}/move")
    SampleView move(@RequestHeader(value = ACTOR, defaultValue = "2") long actor, @PathVariable long id,
                    @Valid @RequestBody SlotRequest r) {
        return service.move(actor, id, r.slotId(), r.reason());
    }

    /**
     * 폐기. 사유는 감사 로그에 기록된다.
     */
    @PostMapping("/{id}/discard")
    SampleView discard(@RequestHeader(value = ACTOR, defaultValue = "2") long actor, @PathVariable long id,
                       @RequestBody(required = false) ReasonRequest r) {
        return service.discard(actor, id, r == null ? null : r.reason());
    }
}
