# ❄ ColdChain — 초저온 냉동고 시료 관리 & 이상 탐지 플랫폼
> 센서 시뮬레이터 기반의 **개인 학습 프로젝트(PoC)** 입니다. 실제 장비 연동과 규제 밸리데이션은 범위에 포함하지 않았습니다.
> 센서 데이터는 모두 시뮬레이터가 만든 가상 데이터입니다.

▶ [실행 화면 영상 보기](docs/demo/demo.mp4)

| 프로젝트 | 폴더 | 기술 | 포트 |
|---|---|---|---|
| 핵심 비즈니스 / 감사 추적(Audit Trail) 엔진 | `backend-java` | Java 21, Spring Boot 3.3 | 8080 |
| 센서 수집 · 지능형 분석 | `analytics-python` | Python 3.10+, FastAPI, Pandas/NumPy, asyncpg | 8000 |
| 대시보드 | `frontend-react` | React 18, TypeScript, Vite, TanStack Query, Recharts | 5173 |
| 통합 저장소 | `db` | PostgreSQL 13+ (이미 설치된 로컬 DB 사용) | 5432 |

```
 ┌────────────┐  /api  ┌──────────────────────┐          ┌──────────────┐
 │  React SPA │ ─────▶ │ Spring Boot (Java)   │ ◀──────▶ │              │
 │  (5173)    │        │ 시료·랙·감사·알람     │          │  PostgreSQL  │
 │            │  /ai   ├──────────────────────┤  알람 POST│  coldchain   │
 │            │ ─────▶ │ FastAPI (Python)     │ ───────▶ │              │
 └────────────┘        │ 시뮬레이터·이상탐지   │ ◀──────▶ │              │
                       └──────────────────────┘ 텔레메트리 └──────────────┘
```

> 📚 **설계 문서**: [`docs/ARCHITECTURE.md`](docs/ARCHITECTURE.md) — 클래스 상관관계, 시퀀스 다이어그램, ERD, 학습 순서, 설계 의사결정 Q&A.
> 모든 소스 파일 상단과 주요 로직에는 한글 주석이 달려 있습니다.

---------------------------------------------------------------------------
## 1. 사전 준비물

* JDK **21** 과 Maven **3.9+** (`java -version`, `mvn -v` 로 확인)
* Python **3.10 이상**
* Node.js **18 이상** (npm 포함)
* 로컬 PostgreSQL (psql 명령어 사용 가능해야 함)

> DB 계정이 `postgres / postgres` 가 아니라면 아래 **환경변수**로 바꿔 주세요.
> Java: `DB_USER`, `DB_PASSWORD` / Python: `analytics-python/.env` 의 `DATABASE_URL`

---------------------------------------------------------------------------
## 2. DB 생성 및 가상 데이터 적재 (최초 1회)

프로젝트 루트(`coldchain/`)에서 실행합니다. (Windows 는 `set PGCLIENTENCODING=UTF8` 를 먼저 실행하면 한글이 깨지지 않습니다.)

```bash
psql -U postgres -f db/01_create_database.sql              # DB 생성 (이미 있으면 생략)
psql -U postgres -d coldchain -f db/02_schema.sql          # 테이블/트리거/파티션 생성
psql -U postgres -d coldchain -f db/03_seed.sql            # 가상 데이터 적재
```

마지막에 건수 요약과 `audit_chain_valid = t` 가 나오면 성공입니다.
(냉동고 4대 / 슬롯 800칸 / 시료 약 450개 / 감사로그 / 최근 6시간 센서 이력)
스키마를 초기화하고 싶으면 `02_schema.sql` → `03_seed.sql` 을 다시 실행하세요.

---------------------------------------------------------------------------
## 3. 서비스 실행 (터미널 3개)

**순서: Java → Python → React** (Python 이 알람을 Java 로 보내므로 Java 가 먼저 떠 있어야 합니다)

### ① Java 백엔드
```bash
cd backend-java
# 필요 시: export DB_PASSWORD=내비밀번호   (Windows: set DB_PASSWORD=내비밀번호)
mvn spring-boot:run
```
확인: http://localhost:8080/actuator/health → `{"status":"UP"}`, http://localhost:8080/api/freezers

### ② Python 분석 서비스
```bash
cd analytics-python
python -m venv .venv
source .venv/bin/activate            # Windows: .venv\Scripts\activate
pip install -r requirements.txt
cp .env.example .env                 # Windows: copy .env.example .env  → DATABASE_URL 비밀번호 수정
uvicorn app.main:app --port 8000
```
확인: http://localhost:8000/docs (Swagger), http://localhost:8000/ai/status
기동하면 **5초마다** 냉동고 4대의 센서값을 생성해 DB 에 적재하고 이상 탐지를 수행합니다.

테스트: `pytest` (탐지기 단위 테스트 5건)

### ③ React 프론트엔드
```bash
cd frontend-react
npm install
npm run dev
```
접속: **http://localhost:5173**
(Vite 프록시가 `/api` → 8080, `/ai` → 8000 으로 전달하므로 CORS 설정이 필요 없습니다.)

---------------------------------------------------------------------------
## 4. 데모 시나리오

1. **대시보드** 에서 냉동고 카드를 클릭 → 온도 추이 차트(목표/임계치 선, 이동평균, 이상 지점 표시)
2. 차트 아래 **장애 시나리오 주입** 버튼 (장애는 약 20분에 한 번씩 자동으로도 발생)
   * 🚪 문 열림: 일시 상승 후 복구 → 30초 이상 열려 있으면 "문 장시간 열림" 경고. 정상 회복 곡선은 오탐하지 않음
   * 💧 냉매 누설: 분당 약 1.2℃ 완만한 상승 → **임계치(-70℃) 도달 수 분 전에 "고장 전조" 경고** (임계치까지 예상 시간 표시)
   * ⚙ 컴프레서 고장: 전류 급감 + 온도 급상승 → 위험(CRITICAL)
3. **알람 센터**: 알람이 뜨면 60초 안에 [확인] 을 누르지 않을 경우 담당자 → 팀장 → 책임자 순으로 **자동 격상** (Java 로그에 `[NOTIFY]` 출력). 상단 "작업자" 드롭다운으로 사용자를 바꿔 가며 확인/조치할 수 있습니다.
4. **시료 관리**: 목록/랙 맵에서 입고·출고·재입고·이동·폐기. 이중 입고는 DB 유니크 인덱스로 차단됩니다.
5. **감사 로그**: 모든 행위가 기록됨. `🔒 무결성 검증` 버튼으로 SHA-256 해시 체인 검증.
   DB 에서 `UPDATE audit_log ...` / `DELETE` 를 시도하면 트리거가 막습니다.

---------------------------------------------------------------------------
## 5. 아키텍처 포인트

**Java — 헥사고날(Ports & Adapters) + 기능(Feature)별 패키지 + CQRS-lite**
```
com.coldchain.<feature>/
  domain/                 순수 도메인 레코드
  application/            유스케이스(Service) + Port 인터페이스 (SampleRepository, AuditRecorder, NotificationPort ...)
  adapter/web/            REST 컨트롤러 (Inbound Adapter)
  adapter/persistence/    JdbcClient 구현체 (Outbound Adapter)
  adapter/scheduler|notification/   에스컬레이션 스케줄러, 알림(로그→메일/SMS 로 교체 가능)
```
* 모든 시료 상태 변경은 **같은 트랜잭션**에서 Audit Trail 을 기록 (업무 변경 ↔ 감사 원자성)
* `audit_log`: 추가 전용(UPDATE/DELETE/TRUNCATE 트리거 차단) + 이전 행 해시를 잇는 **해시 체인**
* 알람 중복 방지: `(freezer_id, type) WHERE status <> 'RESOLVED'` 부분 유니크 인덱스 + `ON CONFLICT DO NOTHING`
* 에스컬레이션: `FOR UPDATE SKIP LOCKED` 로 서버 다중화 시에도 중복 격상 방지
* 센서가 정상으로 돌아와도 **미확인 알람은 사람이 확인해야 종료** (규제 환경의 추적성 요구를 참고한 설계)
* `/api/internal/**` 는 `X-Internal-Key` 헤더로 보호 (Python 전용)

**Python — 클린 아키텍처**
```
app/domain/      Reading, Detection, AnomalyDetector (프레임워크 무관 순수 로직, 단위 테스트 대상)
app/services/    FreezerSimulator(상태기계), Pipeline(수집→적재→탐지→알람)
app/infra/       asyncpg 저장소, Java 알람 API 클라이언트
app/api/         FastAPI 라우터 (상태 조회, 시나리오 주입, Pandas 기반 텔레메트리 분석)
```
탐지 규칙: 고정 임계치 · Rolling Z-score · 3분 선형회귀 기울기와 임계치 도달 예상시간(ETA) · 컴프레서 전류 + 온도 추세 · 문 열림 지속시간

**React — Feature-Sliced 구조**
`features/{dashboard,samples,alarms,audit}` 별로 api / 컴포넌트 / 페이지를 묶고, 공통은 `shared/` 에 둡니다. 서버 상태는 TanStack Query(자동 폴링), 로컬 상태는 React state.

**PostgreSQL**
* `sensor_telemetry` 는 **월별 RANGE 파티션** (PK = `freezer_id, recorded_at` 로 장비별 시계열 조회 최적화, BRIN 보조 인덱스)
* 파티션 자동 보장: `ensure_telemetry_partition()` 함수 (Python 이 기동 시 이번 달/다음 달 생성). 월 파티션을 `DROP` 하면 오래된 데이터 보관 정책이 즉시 처리됩니다.

---------------------------------------------------------------------------
## 6. 자주 겪는 문제

| 증상 | 해결 |
|---|---|
| Java 기동 시 `password authentication failed` | `DB_USER` / `DB_PASSWORD` 환경변수 설정 |
| Python 기동 시 DB 연결 오류 | `analytics-python/.env` 의 `DATABASE_URL` 수정 |
| 대시보드에 온도가 `-` | Python 서비스(8000) 미기동 |
| 알람이 안 생김 | Java(8080) 먼저 기동. Python 로그에 `알람 전송 실패` 가 있는지 확인 |
| 포트 충돌 | Java `server.port`, uvicorn `--port`, `vite.config.ts` 프록시를 함께 변경 |
| `mvn` 에서 release 21 오류 | JDK 21 설치 필요 (`pom.xml` 의 `java.version` 을 17 로 낮춰도 동작) |
| 한글이 `???` 로 보임 | `PGCLIENTENCODING=UTF8` 설정 후 SQL 재실행 |

## 7. 확장 아이디어
* Python 탐지기에 scikit-learn `IsolationForest` / CatBoost 분류 모델 추가 (`AnomalyDetector` 와 같은 인터페이스로 교체)
* 인증(JWT/OIDC) 도입 — 현재는 데모용으로 `X-User-Id` 헤더로 작업자를 구분
* 알림 어댑터(메일/SMS/Slack), 시료 라벨 바코드, 텔레메트리 롤업(1분/1시간 집계) 테이블
