package com.coldchain.common;

import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * application.yml 의 `coldchain:` 아래 설정을 타입 안전하게 읽는 설정 객체.
 *
 * ■ 공부 포인트
 *   - @ConfigurationProperties(prefix = "coldchain") + record → 생성자 바인딩. 설정 키가 오타면 기동 시 오류가 난다.
 *   - yml 의 kebab-case(internal-api-key) 가 자바의 camelCase(internalApiKey) 로 자동 매핑된다.
 *   - 중첩 설정(escalation.timeout-seconds) 은 중첩 record(Escalation) 로 표현한다.
 *   - 사용처: WebConfig(CORS·내부키), AlarmService(에스컬레이션 제한 시간)
 */
@ConfigurationProperties(prefix = "coldchain")
public record ColdChainProperties(String internalApiKey, List<String> corsOrigins, Escalation escalation) {
    /**
     * 에스컬레이션 설정: timeoutSeconds = 미확인 시 다음 단계로 격상하기까지의 시간(초), pollIntervalMs = 스케줄러 점검 주기(ms)
     */
    public record Escalation(long timeoutSeconds, long pollIntervalMs) {}
}
