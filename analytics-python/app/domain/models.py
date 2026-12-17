"""
[도메인 모델] 프레임워크(FastAPI)나 DB 에 전혀 의존하지 않는 '순수한 데이터 객체' 모음.

■ 클린 아키텍처에서의 위치
    domain (가장 안쪽, 아무것도 import 하지 않음)
      ▲
    services (simulator, pipeline) ── domain 을 사용
      ▲
    infra / api (DB, HTTP)         ── 가장 바깥쪽

  → 안쪽 계층(domain)은 바깥쪽을 몰라야 한다. 그래서 detector 를 DB 없이 단위 테스트할 수 있다.

■ 데이터 흐름에서의 역할
    FreezerSpec  (냉동고 기준 정보)  ─┐
    Reading      (센서 1회 측정값)   ─┼─▶ AnomalyDetector.evaluate() ─▶ Detection(Finding 들)
"""
from __future__ import annotations

from dataclasses import dataclass, field
from datetime import datetime
from enum import Enum


class Scenario(str, Enum):
    """시뮬레이터가 재현하는 장애 시나리오. (str 을 상속해서 JSON 으로 바로 직렬화된다)"""
    NORMAL = "NORMAL"
    DOOR_OPEN = "DOOR_OPEN"                    # 문 열림 (일시 상승 후 복구)
    REFRIGERANT_LEAK = "REFRIGERANT_LEAK"      # 냉매 누설 (완만한 우상향 드리프트)
    COMPRESSOR_FAILURE = "COMPRESSOR_FAILURE"  # 컴프레서 고장 (급격한 상승)


class Severity(str, Enum):
    """탐지 결과의 심각도. Java 알람 테이블의 severity(WARNING/CRITICAL) 와 같은 값을 쓴다."""
    NORMAL = "NORMAL"
    WARNING = "WARNING"
    CRITICAL = "CRITICAL"


class AnomalyType(str, Enum):
    """탐지된 이상 유형. Java alarm.type 컬럼에 그대로 저장되며 화면의 한글 라벨과 매핑된다."""
    THRESHOLD_EXCEEDED = "THRESHOLD_EXCEEDED"  # 고정 임계치(-70℃) 초과
    COMPRESSOR_FAILURE = "COMPRESSOR_FAILURE"  # 컴프레서 전류 급감 + 온도 상승
    PRECURSOR_DRIFT = "PRECURSOR_DRIFT"        # 고장 전조: 완만한 상승 추세
    SUDDEN_RISE = "SUDDEN_RISE"                # Z-score 기반 급상승
    DOOR_OPEN_LONG = "DOOR_OPEN_LONG"          # 문이 오래 열려 있음


@dataclass(frozen=True)
class FreezerSpec:
    """냉동고 1대의 기준 정보 (DB freezer 테이블의 한 행). frozen=True → 생성 후 변경 불가(불변 객체)."""
    id: int
    code: str
    name: str
    target_temp_c: float       # 목표 온도 (예: -80)
    alarm_threshold_c: float   # 알람 임계 온도 (예: -70)


@dataclass(frozen=True)
class Reading:
    """센서 1회 측정값 (DB sensor_telemetry 테이블의 한 행)."""
    freezer_id: int
    recorded_at: datetime
    temperature_c: float
    door_open: bool
    compressor_current_a: float   # 컴프레서 전류(A). 정상 약 5A, 정지하면 0 에 가까움


@dataclass(frozen=True)
class Finding:
    """탐지기가 찾아낸 '이상 소견' 1건. 한 번의 평가에서 여러 건이 동시에 나올 수 있다."""
    type: AnomalyType
    severity: Severity
    message: str               # 사용자에게 보여줄 한글 설명


@dataclass
class Detection:
    """Reading 1건을 평가한 최종 결과. (이 객체는 평가 중에 값을 채우므로 frozen 이 아니다)"""
    freezer_id: int
    severity: Severity = Severity.NORMAL     # findings 중 가장 높은 심각도
    z_score: float = 0.0                     # 직전 베이스라인 대비 현재값의 이탈 정도
    slope_c_per_min: float = 0.0             # 최근 3분 온도 변화율(℃/분)
    eta_minutes: float | None = None         # 이 속도로 오르면 임계치까지 남은 시간(분)
    findings: list[Finding] = field(default_factory=list)
