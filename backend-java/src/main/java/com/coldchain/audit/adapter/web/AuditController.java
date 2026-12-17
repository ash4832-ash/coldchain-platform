package com.coldchain.audit.adapter.web;

import com.coldchain.audit.application.AuditQuery;
import com.coldchain.audit.application.AuditQuery.AuditEntry;
import java.util.List;
import java.util.Map;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * [Inbound Adapter] 감사 로그 REST API.
 *   GET /api/audit?entityType=&limit=   최신순 조회 (최대 500건)
 *   GET /api/audit/verify               해시 체인 무결성 검증 → {"valid": true/false}
 */
@RestController
@RequestMapping("/api/audit")
class AuditController {
    private final AuditQuery query;

    AuditController(AuditQuery query) { this.query = query; }

    @GetMapping
    List<AuditEntry> search(@RequestParam(required = false) String entityType,
                            @RequestParam(defaultValue = "100") int limit) {
        return query.search(entityType == null || entityType.isBlank() ? null : entityType, Math.min(limit, 500));
    }

    /** 해시 체인 무결성 검증 */
    /**
     * 해시 체인 무결성 검증 (화면의 "무결성 검증" 버튼)
     */
    @GetMapping("/verify")
    Map<String, Boolean> verify() {
        return Map.of("valid", query.verifyChain());
    }
}
