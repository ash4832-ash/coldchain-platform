package com.coldchain;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * [Spring Boot 진입점] main() 이 실행되면 컴포넌트 스캔으로 com.coldchain 하위의 모든 Bean 이 만들어진다.
 *
 * ■ 어노테이션 의미
 *   @SpringBootApplication        = @Configuration + @EnableAutoConfiguration + @ComponentScan
 *   @ConfigurationPropertiesScan  = application.yml 의 설정을 @ConfigurationProperties 레코드에 바인딩
 *   @EnableScheduling             = @Scheduled 메서드(EscalationScheduler)를 주기적으로 실행
 *
 * ■ 전체 패키지 구조 (기능별 패키지 + 헥사고날 아키텍처)
 *   com.coldchain
 *    ├─ common    공통: 설정 프로퍼티, 예외→HTTP 변환, CORS/내부키 인터셉터, 시스템 사용자 상수
 *    ├─ user      사용자(작업자/팀장/책임자)
 *    ├─ freezer   냉동고/랙 슬롯 조회 (읽기 전용: CQRS-lite)
 *    ├─ sample    시료 입고·출고·재입고·이동·폐기 (쓰기 + 감사 기록)
 *    ├─ alarm     알람 생성·확인·조치·자동 에스컬레이션
 *    └─ audit     감사 로그 기록(추가 전용 + 해시 체인) / 조회 / 무결성 검증
 *
 *   각 기능 패키지 내부 구조
 *    domain/              순수 데이터 객체 (record)
 *    application/         유스케이스(Service) + Port(인터페이스)   ← 업무 규칙이 여기에 있다
 *    adapter/web/         REST 컨트롤러 (Inbound Adapter: 밖 → 안)
 *    adapter/persistence/ JdbcClient 로 SQL 실행 (Outbound Adapter: 안 → 밖)
 *
 * ■ 의존 방향 (화살표 방향으로만 의존한다)
 *    Controller ──▶ Service ──▶ Port(interface) ◀── Jdbc 구현체
 *   → Service 는 'JDBC' 를 모른다. Port 인터페이스만 안다. (DB/알림 채널을 교체해도 Service 는 그대로)
 *
 * ■ 기능 간 호출 관계
 *    SampleController ─▶ SampleService ─┬▶ SampleRepository ◀─ JdbcSampleRepository
 *                                       └▶ AuditRecorder   ◀─ JdbcAudit
 *    AlarmController / InternalAlarmController ─▶ AlarmService ─┬▶ AlarmRepository ◀─ JdbcAlarmRepository
 *    EscalationScheduler ─(10초마다)──────────────▶ AlarmService ├▶ FreezerQuery    (냉동고 담당자 조회)
 *                                                               ├▶ UserRepository  (격상 대상자 조회)
 *                                                               ├▶ AuditRecorder   (감사 기록)
 *                                                               └▶ NotificationPort ◀─ LoggingNotifier
 *
 * ■ 외부(Python) 연동
 *    Python 분석 서비스 ─ POST /api/internal/alarms ─▶ InternalAlarmController (X-Internal-Key 필요)
 */
@SpringBootApplication
@ConfigurationPropertiesScan
@EnableScheduling
public class ColdChainApplication {
    public static void main(String[] args) {
        SpringApplication.run(ColdChainApplication.class, args);
    }
}
