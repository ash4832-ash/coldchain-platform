package com.coldchain.freezer.adapter.persistence;

import com.coldchain.freezer.application.FreezerQuery;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * FreezerQuery 의 JDBC 구현체. 화면에 필요한 집계(슬롯 수/점유 수/알람 수)를 서브쿼리로 한 번에 가져온다.
 */
@Repository
class JdbcFreezerQuery implements FreezerQuery {

    private final JdbcClient jdbc;

    JdbcFreezerQuery(JdbcClient jdbc) { this.jdbc = jdbc; }

    /**
     * 냉동고 목록 + 집계. 전체 슬롯 수 / 보관 중 시료 수 / 미해결 알람 수는 냉동고 행마다 계산하는 상관 서브쿼리로 구한다.
     */
    @Override
    public List<FreezerSummary> findAll() {
        return jdbc.sql("""
                SELECT f.id, f.code, f.name, f.location, f.target_temp_c, f.alarm_threshold_c,
                       f.owner_user_id, u.display_name AS owner_name,
                       (SELECT count(*) FROM rack_slot s WHERE s.freezer_id = f.id) AS total_slots,
                       (SELECT count(*) FROM sample sm JOIN rack_slot s ON s.id = sm.slot_id
                         WHERE s.freezer_id = f.id AND sm.status = 'STORED') AS occupied_slots,
                       (SELECT count(*) FROM alarm a WHERE a.freezer_id = f.id AND a.status <> 'RESOLVED') AS active_alarms
                FROM freezer f JOIN app_user u ON u.id = f.owner_user_id
                ORDER BY f.id
                """)
                .query((rs, i) -> new FreezerSummary(
                        rs.getLong("id"), rs.getString("code"), rs.getString("name"), rs.getString("location"),
                        rs.getDouble("target_temp_c"), rs.getDouble("alarm_threshold_c"),
                        rs.getLong("owner_user_id"), rs.getString("owner_name"),
                        rs.getInt("total_slots"), rs.getInt("occupied_slots"), rs.getInt("active_alarms")))
                .list();
    }

    /**
     * 랙 맵용 슬롯 조회. LEFT JOIN 이라 시료가 없는 빈 슬롯도 결과에 포함된다(빈 칸으로 그리기 위해).
     */
    @Override
    public List<SlotView> findSlots(long freezerId) {
        return jdbc.sql("""
                SELECT s.id, s.rack_no, s.shelf_no, s.position_no, sm.id AS sample_id, sm.sample_code, sm.name, sm.cell_line
                FROM rack_slot s
                LEFT JOIN sample sm ON sm.slot_id = s.id AND sm.status = 'STORED'
                WHERE s.freezer_id = :fid
                ORDER BY s.rack_no, s.shelf_no, s.position_no
                """)
                .param("fid", freezerId)
                .query((rs, i) -> {
                    long sid = rs.getLong("sample_id");
                    // getLong 은 NULL 이면 0 을 돌려주므로 wasNull() 로 진짜 NULL(빈 슬롯)인지 구분한다.
                    boolean has = !rs.wasNull();
                    return new SlotView(rs.getLong("id"), rs.getInt("rack_no"), rs.getInt("shelf_no"),
                            rs.getInt("position_no"), has ? sid : null, rs.getString("sample_code"),
                            rs.getString("name"), rs.getString("cell_line"));
                }).list();
    }

    @Override
    public Optional<Long> findOwnerId(long freezerId) {
        return jdbc.sql("SELECT owner_user_id FROM freezer WHERE id = :id").param("id", freezerId)
                .query(Long.class).optional();
    }
}
