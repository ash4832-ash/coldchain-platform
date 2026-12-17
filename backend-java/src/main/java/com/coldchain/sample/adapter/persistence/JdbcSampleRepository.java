package com.coldchain.sample.adapter.persistence;

import com.coldchain.sample.application.SampleRepository;
import com.coldchain.sample.domain.SampleView;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * SampleRepository 의 JDBC 구현체(Outbound Adapter). 조회는 sample ⟕ rack_slot ⟕ freezer 를 LEFT JOIN 하여 위치까지 한 번에 가져온다.
 */
@Repository
class JdbcSampleRepository implements SampleRepository {

    // 시료 조회 공통 SELECT. LEFT JOIN 이라 보관 중이 아닌(슬롯 없는) 시료도 조회되고 위치 컬럼만 NULL 이 된다.
    private static final String BASE = """
            SELECT sm.id, sm.sample_code, sm.name, sm.cell_line, sm.passage, sm.status, sm.slot_id, sm.notes, sm.created_at,
                   f.code AS freezer_code, rs.rack_no, rs.shelf_no, rs.position_no
            FROM sample sm
            LEFT JOIN rack_slot rs ON rs.id = sm.slot_id
            LEFT JOIN freezer f ON f.id = rs.freezer_id
            """;

    // ResultSet → SampleView. NULL 가능 컬럼(slot_id, rack_no ...)은 getObject(컬럼, 타입) 으로 읽어야 NULL 이 0 이 되지 않고 null 로 유지된다.
    private static final RowMapper<SampleView> MAPPER = (rs, i) -> new SampleView(
            rs.getLong("id"), rs.getString("sample_code"), rs.getString("name"), rs.getString("cell_line"),
            rs.getInt("passage"), rs.getString("status"), rs.getObject("slot_id", Long.class), rs.getString("notes"),
            rs.getObject("created_at", OffsetDateTime.class), rs.getString("freezer_code"),
            rs.getObject("rack_no", Integer.class), rs.getObject("shelf_no", Integer.class),
            rs.getObject("position_no", Integer.class));

    private final JdbcClient jdbc;

    JdbcSampleRepository(JdbcClient jdbc) { this.jdbc = jdbc; }

    /**
     * 시료 INSERT. 시료코드는 시퀀스 번호를 5자리 0 채움(SMP-00001)으로 만들고, RETURNING id 로 생성된 PK 를 바로 받는다.
     */
    @Override
    public long insert(String name, String cellLine, int passage, String notes, long slotId) {
        return jdbc.sql("""
                INSERT INTO sample (sample_code, name, cell_line, passage, status, slot_id, notes)
                VALUES ('SMP-' || lpad(CAST(nextval('sample_code_seq') AS text), 5, '0'),
                        :name, :cellLine, :passage, 'STORED', :slotId, :notes)
                RETURNING id
                """)
                .param("name", name).param("cellLine", cellLine).param("passage", passage)
                .param("slotId", slotId).param("notes", notes)
                .query(Long.class).single();
    }

    @Override
    public Optional<SampleView> findById(long id) {
        return jdbc.sql(BASE + " WHERE sm.id = :id").param("id", id).query(MAPPER).optional();
    }

    @Override
    public void updateState(long id, String status, Long slotId) {
        jdbc.sql("UPDATE sample SET status = :status, slot_id = :slotId, updated_at = now() WHERE id = :id")
                .param("status", status).param("slotId", slotId).param("id", id).update();
    }

    /**
     * "파라미터가 null 이면 그 조건 무시" 패턴: (값 IS NULL OR 컬럼 = 값). 동적 SQL 조립 없이 선택 필터를 구현한다. 검색어는 코드/이름/세포주 중 하나라도 일치하면 조회(ILIKE=대소문자 무시).
     */
    @Override
    public List<SampleView> search(String status, String keyword, Long freezerId, int limit) {
        return jdbc.sql(BASE + """
                WHERE (CAST(:status AS text) IS NULL OR sm.status = CAST(:status AS text))
                  AND (CAST(:kw AS text) IS NULL OR sm.sample_code ILIKE CAST(:kw AS text)
                       OR sm.name ILIKE CAST(:kw AS text) OR sm.cell_line ILIKE CAST(:kw AS text))
                  AND (CAST(:fid AS bigint) IS NULL OR rs.freezer_id = CAST(:fid AS bigint))
                ORDER BY sm.id DESC
                LIMIT :limit
                """)
                .param("status", status).param("kw", keyword).param("fid", freezerId).param("limit", limit)
                .query(MAPPER).list();
    }

    @Override
    public boolean slotExists(long slotId) {
        return jdbc.sql("SELECT count(*) FROM rack_slot WHERE id = :id").param("id", slotId)
                .query(Long.class).single() > 0;
    }
}
