package com.coldchain.freezer.application;

import java.util.List;
import java.util.Optional;

/**
 * [Read-side Port] 냉동고 조회 전용 포트 (CQRS-lite).
 * 냉동고는 이 시스템에서 '수정'하는 대상이 아니라 읽기만 하므로 쓰기용 Service 없이 조회 포트만 둔다.
 * 사용처: FreezerController(화면), AlarmService(냉동고 담당자 조회 → findOwnerId)
 */
public interface FreezerQuery {
    /**
     * 대시보드 카드용 요약: 냉동고 기본 정보 + 담당자 + 슬롯 점유율(totalSlots/occupiedSlots) + 미해결 알람 수
     */
    record FreezerSummary(long id, String code, String name, String location, double targetTempC,
                          double alarmThresholdC, long ownerUserId, String ownerName,
                          int totalSlots, int occupiedSlots, int activeAlarms) {}

    /**
     * 랙 맵 1칸: 슬롯 위치(랙/선반/위치 번호) + 그 칸에 보관 중인 시료(없으면 sampleId 등이 null)
     */
    record SlotView(long slotId, int rackNo, int shelfNo, int positionNo,
                    Long sampleId, String sampleCode, String sampleName, String cellLine) {}

    List<FreezerSummary> findAll();

    List<SlotView> findSlots(long freezerId);

    /**
     * 냉동고의 1차 알람 담당자(owner) ID. 새 알람의 최초 담당자를 정할 때 사용.
     */
    Optional<Long> findOwnerId(long freezerId);
}
