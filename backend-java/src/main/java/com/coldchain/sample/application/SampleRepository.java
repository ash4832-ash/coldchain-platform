package com.coldchain.sample.application;

import com.coldchain.sample.domain.SampleView;
import java.util.List;
import java.util.Optional;

/**
 * [Outbound Port] 시료 저장소 인터페이스. SampleService 는 이것만 알고 SQL 은 JdbcSampleRepository 가 담당.
 * 쓰기 메서드(insert/updateState)와 조회 메서드(findById/search)가 같은 포트에 있다.
 */
public interface SampleRepository {
    /**
     * 신규 시료 INSERT 후 생성된 ID 반환. 시료 코드(SMP-00001)는 DB 시퀀스로 채번. 같은 슬롯에 이미 보관 중이면 DuplicateKeyException.
     */
    long insert(String name, String cellLine, int passage, String notes, long slotId);

    Optional<SampleView> findById(long id);

    /**
     * 상태/슬롯 변경. 보관이 아니면 slotId=null (DB CHECK 제약: STORED 일 때만 슬롯 보유).
     */
    void updateState(long id, String status, Long slotId);

    /**
     * 검색: status/keyword/freezerId 는 null 이면 조건 무시(선택 필터).
     */
    List<SampleView> search(String status, String keyword, Long freezerId, int limit);

    boolean slotExists(long slotId);
}
