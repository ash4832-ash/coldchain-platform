package com.coldchain.sample.application;

import com.coldchain.audit.application.AuditRecorder;
import com.coldchain.common.DomainExceptions.ConflictException;
import com.coldchain.common.DomainExceptions.NotFoundException;
import com.coldchain.sample.domain.SampleView;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * [시료 유스케이스] 입고 / 출고 / 재입고 / 이동 / 폐기.
 *
 * ■ 시료 상태 전이도 (허용되지 않는 전이는 ConflictException → 409)
 *    (신규) ──checkIn──▶ STORED ──checkOut──▶ CHECKED_OUT ──return──▶ STORED
 *                          │  ▲                    │
 *                          │  └──── move(슬롯 변경) ┘(STORED 에서만)
 *                          └─────── discard ───────▶ DISCARDED (되돌릴 수 없음; STORED/CHECKED_OUT 에서 가능)
 *
 * ■ 모든 변경 메서드의 공통 패턴
 *    1) 현재 상태 조회(load) → 2) 상태 전이 가능 검증 → 3) DB 변경 → 4) 감사 로그 기록 → 5) 변경 후 상태 반환
 *    @Transactional 이라 3)과 4)는 한 트랜잭션: 하나라도 실패하면 전부 롤백된다.
 *
 * ■ 협력 객체
 *    SampleRepository(Port)  시료 DB 접근
 *    AuditRecorder(Port)     감사 로그 기록
 */
@Service
public class SampleService {

    /**
     * 입고 요청 데이터(컨트롤러 DTO 가 아닌 서비스 전용 명령 객체) — 웹 계층과 업무 계층을 분리하기 위함.
     */
    public record CheckInCommand(String name, String cellLine, int passage, String notes, long slotId) {}

    private final SampleRepository samples;
    private final AuditRecorder audit;

    public SampleService(SampleRepository samples, AuditRecorder audit) {
        this.samples = samples;
        this.audit = audit;
    }

    /**
     * 조회 전용. 화면의 "ALL"/빈 문자열은 null(조건 없음)로, 검색어는 LIKE 용 %검색어% 로 변환한다.
     */
    @Transactional(readOnly = true)
    public List<SampleView> search(String status, String keyword, Long freezerId, int limit) {
        String kw = (keyword == null || keyword.isBlank()) ? null : "%" + keyword.trim() + "%";
        String st = (status == null || status.isBlank() || "ALL".equals(status)) ? null : status;
        return samples.search(st, kw, freezerId, limit);
    }

    /** 신규 시료 입고 */
    /**
     * 신규 시료 입고. 슬롯이 존재하는지 확인 → INSERT → 감사 기록.
     * 동시에 두 사람이 같은 슬롯에 입고하면 DB 의 부분 유니크 인덱스(ux_sample_slot_stored)가 한쪽을 막고,
     * 여기서 DuplicateKeyException 을 업무 예외(409)로 바꿔 사용자에게 알려준다. (동시성 제어를 DB 에 맡기는 방식)
     */
    @Transactional
    public SampleView checkIn(long actorId, CheckInCommand c) {
        requireSlot(c.slotId());
        long id;
        try {
            id = samples.insert(c.name(), c.cellLine(), c.passage(), c.notes(), c.slotId());
        } catch (DuplicateKeyException e) {
            throw new ConflictException("해당 슬롯에는 이미 시료가 보관되어 있습니다.");
        }
        SampleView v = load(id);
        audit.record(actorId, "SAMPLE_CHECK_IN", "SAMPLE", String.valueOf(id),
                detail(v, "location", v.locationText()));
        return v;
    }

    /** 출고 (보관 중 → 출고) */
    /**
     * 출고(STORED → CHECKED_OUT). 보관 중인 시료만 가능. 슬롯이 비워지며, 이전 위치를 감사 로그 detail.from 에 남긴다.
     */
    @Transactional
    public SampleView checkOut(long actorId, long id, String reason) {
        SampleView before = load(id);
        if (!"STORED".equals(before.status())) {
            throw new ConflictException("보관 중인 시료만 출고할 수 있습니다. (현재 상태: " + before.status() + ")");
        }
        samples.updateState(id, "CHECKED_OUT", null);
        audit.record(actorId, "SAMPLE_CHECK_OUT", "SAMPLE", String.valueOf(id),
                detail(before, "from", before.locationText(), "reason", nz(reason)));
        return load(id);
    }

    /** 재입고 (출고 → 보관 중) */
    /**
     * 재입고(CHECKED_OUT → STORED). 새 슬롯을 지정해야 하며, 이미 찬 슬롯이면 409.
     */
    @Transactional
    public SampleView returnToStorage(long actorId, long id, long slotId, String reason) {
        SampleView before = load(id);
        if (!"CHECKED_OUT".equals(before.status())) {
            throw new ConflictException("출고된 시료만 재입고할 수 있습니다. (현재 상태: " + before.status() + ")");
        }
        requireSlot(slotId);
        try {
            samples.updateState(id, "STORED", slotId);
        } catch (DuplicateKeyException e) {
            throw new ConflictException("해당 슬롯에는 이미 시료가 보관되어 있습니다.");
        }
        SampleView after = load(id);
        audit.record(actorId, "SAMPLE_RETURN", "SAMPLE", String.valueOf(id),
                detail(after, "to", after.locationText(), "reason", nz(reason)));
        return after;
    }

    /** 슬롯 이동 (보관 중 → 다른 슬롯) */
    /**
     * 슬롯 이동(STORED → STORED, 위치만 변경). 감사 로그에 from/to 위치를 모두 남겨 추적 가능하게 한다.
     */
    @Transactional
    public SampleView move(long actorId, long id, long slotId, String reason) {
        SampleView before = load(id);
        if (!"STORED".equals(before.status())) {
            throw new ConflictException("보관 중인 시료만 이동할 수 있습니다. (현재 상태: " + before.status() + ")");
        }
        requireSlot(slotId);
        try {
            samples.updateState(id, "STORED", slotId);
        } catch (DuplicateKeyException e) {
            throw new ConflictException("이동할 슬롯에는 이미 시료가 보관되어 있습니다.");
        }
        SampleView after = load(id);
        audit.record(actorId, "SAMPLE_MOVE", "SAMPLE", String.valueOf(id),
                detail(after, "from", before.locationText(), "to", after.locationText(), "reason", nz(reason)));
        return after;
    }

    /** 폐기 (보관 중/출고 → 폐기, 되돌릴 수 없음) */
    /**
     * 폐기(→ DISCARDED). 되돌릴 수 없고 이미 폐기된 시료는 409. 폐기 사유는 감사 로그에 남는다.
     */
    @Transactional
    public SampleView discard(long actorId, long id, String reason) {
        SampleView before = load(id);
        if ("DISCARDED".equals(before.status())) {
            throw new ConflictException("이미 폐기된 시료입니다.");
        }
        samples.updateState(id, "DISCARDED", null);
        audit.record(actorId, "SAMPLE_DISCARD", "SAMPLE", String.valueOf(id),
                detail(before, "from", before.locationText(), "reason", nz(reason)));
        return load(id);
    }

    // ── helpers ──
    /**
     * 시료 조회 + 없으면 NotFoundException(404). 상태 변경 후 "최신 상태"를 응답에 돌려줄 때도 재사용.
     */
    private SampleView load(long id) {
        return samples.findById(id).orElseThrow(() -> new NotFoundException("시료를 찾을 수 없습니다: " + id));
    }

    private void requireSlot(long slotId) {
        if (!samples.slotExists(slotId)) {
            throw new NotFoundException("슬롯을 찾을 수 없습니다: " + slotId);
        }
    }

    private static String nz(String s) {
        return s == null ? "" : s;
    }

    /**
     * 감사 로그 detail(JSON) 생성기. 기본값(시료코드/이름) + 가변 인자 key,value 쌍(from/to/reason 등)을 순서 유지(LinkedHashMap)로 담는다.
     */
    private static Map<String, Object> detail(SampleView v, Object... kv) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("sampleCode", v.sampleCode());
        m.put("name", v.name());
        for (int i = 0; i + 1 < kv.length; i += 2) {
            m.put(String.valueOf(kv[i]), kv[i + 1]);
        }
        return m;
    }
}
