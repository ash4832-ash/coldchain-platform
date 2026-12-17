# ColdChain 아키텍처 & 클래스 상관관계 (학습 정리)

> 다이어그램은 Mermaid 로 작성했습니다. GitHub, VS Code(Markdown Preview Mermaid Support 확장), IntelliJ 에서 그림으로 보입니다.
> 소스 코드 각 파일 상단에도 같은 내용이 한글 주석으로 들어 있습니다.

## 1. 전체 구성

```mermaid
flowchart LR
  subgraph Browser
    R[React SPA :5173]
  end
  subgraph Java["Spring Boot :8080"]
    JC[Controller] --> JS[Service] --> JP[Port] --> JA[Jdbc Adapter]
    SCH[EscalationScheduler] --> JS
  end
  subgraph Py["FastAPI :8000"]
    PR[Router] --> PP[Pipeline]
    PP --> SIM[Simulator]
    PP --> DET[AnomalyDetector]
  end
  DB[(PostgreSQL coldchain)]
  R -- "/api (프록시)" --> JC
  R -- "/ai (프록시)" --> PR
  JA --> DB
  PP -- "센서값 INSERT(5초)" --> DB
  PP -- "POST /api/internal/alarms" --> JC
```

| 서비스 | 맡은 일 | 이유 |
|---|---|---|
| Java | 시료·랙, 감사 로그, 알람 상태/에스컬레이션 | 트랜잭션·추적성(Audit Trail) 로직 |
| Python | 센서 생성, 이상 탐지, 통계 분석(Pandas) | 데이터 분석/ML 생태계 |
| React | 모니터링/시료/알람/감사 화면 | |
| PostgreSQL | 업무 데이터 + 시계열 통합 저장 | 파티셔닝, 트리거, 부분 인덱스 활용 |

## 2. Java 클래스 상관관계 (헥사고날: Controller → Service → Port ← Adapter)

```mermaid
classDiagram
  direction LR
  class SampleController
  class SampleService {
    +checkIn() +checkOut()
    +returnToStorage() +move() +discard()
  }
  class SampleRepository { <<interface>> }
  class JdbcSampleRepository
  class AuditRecorder { <<interface>> }
  class JdbcAudit
  SampleController --> SampleService
  SampleService --> SampleRepository
  SampleService --> AuditRecorder
  JdbcSampleRepository ..|> SampleRepository
  JdbcAudit ..|> AuditRecorder
  JdbcAudit ..|> AuditQuery

  class AlarmController
  class InternalAlarmController
  class EscalationScheduler
  class AlarmService {
    +raise() +acknowledge() +resolve()
    +markRecovered() +escalateOverdue()
  }
  class AlarmRepository { <<interface>> }
  class JdbcAlarmRepository
  class FreezerQuery { <<interface>> }
  class UserRepository { <<interface>> }
  class NotificationPort { <<interface>> }
  class LoggingNotifier
  AlarmController --> AlarmService
  InternalAlarmController --> AlarmService
  EscalationScheduler --> AlarmService
  AlarmService --> AlarmRepository
  AlarmService --> FreezerQuery
  AlarmService --> UserRepository
  AlarmService --> AuditRecorder
  AlarmService --> NotificationPort
  JdbcAlarmRepository ..|> AlarmRepository
  LoggingNotifier ..|> NotificationPort
```

- `FreezerController → FreezerQuery ← JdbcFreezerQuery`, `UserController → UserRepository ← JdbcUserRepository`, `AuditController → AuditQuery ← JdbcAudit` 는 쓰기 로직이 없는 **조회 전용(CQRS-lite)** 흐름이라 Service 없이 Port 를 직접 사용합니다.
- 공통: `WebConfig`(CORS, 내부키 인터셉터), `GlobalExceptionHandler`(예외 → HTTP), `ColdChainProperties`(설정).

## 3. Python 클래스 상관관계

```mermaid
classDiagram
  direction LR
  class Pipeline {
    +start() +stop() +trigger()
    +tick()
    -_handle_alarms()
  }
  class FreezerSimulator { +start(scenario) +step() Reading }
  class AnomalyDetector { +evaluate(Reading) Detection }
  class AlarmClient { +raise_alarm() +notify_recovered() }
  class Repository { <<module>> insert_readings() fetch_recent() }
  class Reading
  class Detection
  class Finding
  Pipeline "1" o-- "N" FreezerSimulator : 냉동고당 1개
  Pipeline "1" o-- "N" AnomalyDetector : 냉동고당 1개
  Pipeline --> AlarmClient
  Pipeline --> Repository
  FreezerSimulator ..> Reading : 생성
  AnomalyDetector ..> Detection : 반환
  Detection "1" *-- "N" Finding
  Router --> Pipeline : 상태/시나리오
  Router --> Repository : 차트 데이터
```

의존 방향: `api / infra` → `services` → `domain` (domain 은 아무것도 import 하지 않음 → 단위 테스트 용이)

## 4. React 컴포넌트 트리

```mermaid
flowchart TD
  main["main.tsx (Providers)"] --> App
  App --> Dash[DashboardPage] --> FC[FreezerCard] & TC[TemperatureChart]
  App --> Samples[SamplesPage] --> RM[RackMap] & CIM[CheckInModal] & SAM[SlotActionModal] & RSM[ReasonModal]
  CIM --> SP[SlotPicker]
  SAM --> SP
  App --> Alarms[AlarmsPage] --> RSM
  App --> Audit[AuditPage]
```

폴더 규칙: `features/<기능>/` 에 api · 화면 · 하위 컴포넌트를 묶고, 공용 요소는 `shared/` 에 둡니다.

## 5. 핵심 시퀀스 ① 이상 감지 → 알람 → 자동 격상 → 확인

```mermaid
sequenceDiagram
  participant P as Python Pipeline
  participant J as Java AlarmService
  participant DB as PostgreSQL
  participant S as EscalationScheduler
  participant U as 담당자(React)
  loop 5초마다
    P->>DB: 센서값 INSERT
    P->>P: AnomalyDetector.evaluate()
  end
  P->>J: POST /api/internal/alarms (새 유형 이상)
  J->>DB: INSERT alarm (ON CONFLICT DO NOTHING) + audit_log
  J-->>U: (화면 5초 폴링으로 표시) 담당자에게 알림
  S->>J: escalateOverdue() (10초마다)
  J->>DB: 60초 미확인 → 팀장으로 격상 + audit_log
  U->>J: POST /acknowledge
  J->>DB: status=ACKNOWLEDGED + audit_log
  P->>J: POST /recovered (1분 연속 정상)
  J->>DB: 확인된 알람 → RESOLVED
```

## 6. 핵심 시퀀스 ② 시료 이동 (업무 변경과 감사 기록의 원자성)

```mermaid
sequenceDiagram
  participant UI as React
  participant C as SampleController
  participant S as SampleService
  participant DB as PostgreSQL
  UI->>C: POST /api/samples/{id}/move (X-User-Id)
  C->>S: move(actor, id, slotId, reason)
  Note over S,DB: @Transactional 시작
  S->>DB: SELECT 시료 (상태 검증)
  S->>DB: UPDATE sample SET slot_id
  S->>DB: INSERT audit_log (트리거가 해시 체인 생성)
  Note over S,DB: COMMIT (실패하면 둘 다 ROLLBACK)
  S-->>UI: 이동 후 시료 정보
```

## 7. DB ERD

```mermaid
erDiagram
  app_user ||--o{ freezer : "owner"
  freezer ||--o{ rack_slot : has
  rack_slot ||--o| sample : "보관(STORED)"
  freezer ||--o{ alarm : has
  app_user ||--o{ audit_log : actor
  freezer ||--o{ sensor_telemetry : "월별 파티션"
```

| 설계 포인트 | 구현 위치 |
|---|---|
| 한 슬롯에 보관 시료 1개 (동시 입고 방지) | `ux_sample_slot_stored` 부분 유니크 인덱스 |
| 중복 알람 방지 | `ux_alarm_active` + `ON CONFLICT DO NOTHING` |
| 감사 로그 변조 불가 | UPDATE/DELETE/TRUNCATE 차단 트리거 + 해시 체인 + `verify_audit_chain()` |
| 대용량 시계열 | `sensor_telemetry` 월별 RANGE 파티션, PK(freezer_id, recorded_at), BRIN |
| 중복 격상 방지 | `FOR UPDATE SKIP LOCKED` |

## 8. 코드 학습 순서

1. `db/02_schema.sql` — 데이터 구조와 제약조건(트리거/인덱스)부터 이해
2. Python `domain/detector.py` → `services/simulator.py` → `services/pipeline.py` — 데이터가 만들어지고 판단되는 흐름
3. Java `sample` 패키지 (가장 단순한 Controller → Service → Port → Adapter 한 바퀴)
4. Java `alarm` + `audit` — 상태 전이, 에스컬레이션, 감사 기록
5. React `main.tsx` → `App.tsx` → `features/dashboard` → `features/samples`

## 9. 설계 의사결정 Q&A

* **왜 Java 와 Python 을 나눴나?** 추적성·트랜잭션 로직(Java)과 데이터 분석(Python)이 각각 강점을 가진 영역이 다르기 때문. 서비스 사이는 내부 키로 보호된 HTTP API 로만 연결.
* **고정 임계치만 쓰면 안 되는 이유는?** 임계치 초과는 이미 늦음 → 기울기/ETA/Z-score 로 전조를 포착 (`test_leak_is_detected_before_threshold`).
* **감사 로그의 무결성을 어떻게 보장하나?** 같은 트랜잭션 기록 + DB 트리거 차단 + 해시 체인 검증.
* **동시성은?** 슬롯 이중 입고는 부분 유니크 인덱스, 다중 서버 격상은 `SKIP LOCKED`.
* **개선 아이디어:** IsolationForest/CatBoost 도입, JWT 인증, 메일/SMS 알림 어댑터, 텔레메트리 롤업 테이블, Testcontainers 통합 테스트.
