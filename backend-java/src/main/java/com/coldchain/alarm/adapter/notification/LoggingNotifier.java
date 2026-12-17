package com.coldchain.alarm.adapter.notification;

import com.coldchain.alarm.application.NotificationPort;
import com.coldchain.alarm.domain.Alarm;
import com.coldchain.user.domain.AppUser;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * NotificationPort 의 데모 구현체: 실제 발송 대신 WARN 로그로 "누구에게 무슨 알람을 보냈는지" 출력한다.
 * Java 콘솔에서 [NOTIFY] 로그를 보면 에스컬레이션이 동작하는 것을 확인할 수 있다.
 * 운영 적용 시 이메일/SMS/Slack 구현 클래스로 교체하면 된다.
 */
@Component
class LoggingNotifier implements NotificationPort {
    private static final Logger log = LoggerFactory.getLogger(LoggingNotifier.class);

    @Override
    public void notify(AppUser to, Alarm alarm, String reason) {
        log.warn("[NOTIFY] to={}({}) reason={} | {} {} {} - {}", to.displayName(), to.role(), reason,
                alarm.freezerCode(), alarm.severity(), alarm.type(), alarm.message());
    }
}
