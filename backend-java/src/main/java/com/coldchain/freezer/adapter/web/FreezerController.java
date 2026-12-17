package com.coldchain.freezer.adapter.web;

import com.coldchain.freezer.application.FreezerQuery;
import com.coldchain.freezer.application.FreezerQuery.FreezerSummary;
import com.coldchain.freezer.application.FreezerQuery.SlotView;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * [Inbound Adapter] 냉동고 REST API (읽기 전용)
 *   GET /api/freezers            냉동고 목록 + 점유율/알람 수
 *   GET /api/freezers/{id}/slots 해당 냉동고 슬롯 전체와 보관 시료 (랙 맵/슬롯 선택기에서 사용)
 */
@RestController
@RequestMapping("/api/freezers")
class FreezerController {
    private final FreezerQuery query;

    FreezerController(FreezerQuery query) { this.query = query; }

    @GetMapping
    List<FreezerSummary> list() { return query.findAll(); }

    @GetMapping("/{id}/slots")
    List<SlotView> slots(@PathVariable long id) { return query.findSlots(id); }
}
