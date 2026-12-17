package com.coldchain.sample.domain;

import java.time.OffsetDateTime;

/**
 * 시료 + 현재 보관 위치를 합친 조회용 객체. (sample, rack_slot, freezer 테이블을 JOIN 한 결과)
 * status: STORED(보관중) / CHECKED_OUT(출고) / DISCARDED(폐기). 보관 중일 때만 위치 값이 있고 나머지는 null.
 */
public record SampleView(long id, String sampleCode, String name, String cellLine, int passage, String status,
                         Long slotId, String notes, OffsetDateTime createdAt,
                         String freezerCode, Integer rackNo, Integer shelfNo, Integer positionNo) {

    /**
     * 사람이 읽는 위치 문자열. 예: "ULT-01 / R2-S3-P5" = 2번 랙 3번 선반 5번 위치. 감사 로그 상세에 기록할 때 사용.
     */
    public String locationText() {
        return slotId == null ? "-" : "%s / R%d-S%d-P%d".formatted(freezerCode, rackNo, shelfNo, positionNo);
    }
}
