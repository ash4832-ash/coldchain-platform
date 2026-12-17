package com.coldchain.alarm.application;

import com.coldchain.alarm.domain.Alarm;
import com.coldchain.user.domain.AppUser;

/**
 * [Outbound Port] 알림 발송 추상화. 지금은 로그만 남기는 LoggingNotifier 가 구현하지만,
 * 이메일/SMS/Slack 구현체로 교체해도 AlarmService 는 수정할 필요가 없다. (포트/어댑터의 장점)
 */
public interface NotificationPort {
    void notify(AppUser to, Alarm alarm, String reason);
}
