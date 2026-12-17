package com.coldchain.alarm.adapter.scheduler;

import com.coldchain.alarm.application.AlarmService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * [Inbound Adapter - 스케줄러] 주기 실행으로 AlarmService.escalateOverdue() 를 호출한다.
 *   ColdChainApplication 의 @EnableScheduling 덕분에 동작하며, 주기는 application.yml 의
 *   coldchain.escalation.poll-interval-ms (기본 10초)로 조정한다. (웹 요청이 아닌 '시간'이 트리거인 진입점)
 */
@Component
class EscalationScheduler {
    private static final Logger log = LoggerFactory.getLogger(EscalationScheduler.class);

    private final AlarmService service;

    EscalationScheduler(AlarmService service) { this.service = service; }

    /**
     * fixedDelay: 이전 실행이 끝난 뒤 N ms 후에 다시 실행(겹쳐 실행되지 않음). 예외가 나도 스케줄러가 죽지 않도록 catch 후 로그만 남긴다.
     */
    @Scheduled(fixedDelayString = "${coldchain.escalation.poll-interval-ms:10000}")
    void tick() {
        try {
            int n = service.escalateOverdue();
            if (n > 0) {
                log.info("미확인 알람 {}건 격상", n);
            }
        } catch (RuntimeException e) {
            log.error("에스컬레이션 처리 실패", e);
        }
    }
}
