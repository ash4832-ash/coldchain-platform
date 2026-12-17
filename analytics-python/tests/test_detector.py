"""
[탐지기 단위 테스트] DB/네트워크 없이 시뮬레이터 + 탐지기만 연결해 '시나리오별로 기대한 탐지가 나오는가'를 검증한다.

■ 실행: analytics-python 폴더에서  pytest
■ 공부 포인트
  - seed 를 고정한 random.Random(7) 로 시뮬레이터를 만들어 항상 같은 결과가 나오게 한다(재현성).
  - run(): '정상 80 tick(워밍업) → 시나리오 시작 → N tick' 을 돌려 (시나리오 기준 tick, 측정값, 탐지결과) 목록을 반환.
  - 도메인 로직이 프레임워크에 의존하지 않기 때문에 이렇게 빠르게(0.15초) 테스트할 수 있다.
"""
import random
from datetime import datetime, timedelta, timezone

from app.domain.detector import AnomalyDetector
from app.domain.models import AnomalyType, FreezerSpec, Scenario, Severity
from app.services.simulator import FreezerSimulator

SPEC = FreezerSpec(1, "ULT-01", "test", -80.0, -70.0)


def run(scenario: Scenario | None, ticks: int, warmup: int = 80, seed: int = 7):
    sim = FreezerSimulator(SPEC, random.Random(seed))
    det = AnomalyDetector(SPEC)
    t0 = datetime(2026, 12, 16, tzinfo=timezone.utc)
    results = []
    for i in range(warmup + ticks):
        if i == warmup and scenario:
            sim.start(scenario)
        r = sim.step(t0 + timedelta(seconds=5 * i))
        results.append((i - warmup, r, det.evaluate(r)))
    return results


def types(results):
    return {f.type for _, _, d in results for f in d.findings}


def test_normal_has_no_alarms():
    # 장애 없이 400 tick(약 33분) 돌려도 오탐(거짓 알람)이 없어야 한다
    assert types(run(None, 400)) == set()


def test_door_open_has_no_false_threshold_or_drift():
    # 문 열림은 정상적인 일시 상승이므로 임계치/드리프트/급상승 알람이 나오면 안 된다 (오탐 방지 검증)
    res = run(Scenario.DOOR_OPEN, 120)
    assert AnomalyType.THRESHOLD_EXCEEDED not in types(res)
    assert AnomalyType.PRECURSOR_DRIFT not in types(res)
    assert AnomalyType.SUDDEN_RISE not in types(res)


def test_leak_is_detected_before_threshold():
    # 핵심 가치 검증: 냉매 누설을 '임계치 초과보다 먼저(1분 이상)' 전조로 잡아내는가
    res = run(Scenario.REFRIGERANT_LEAK, 180)
    first_drift = next(i for i, _, d in res if any(f.type == AnomalyType.PRECURSOR_DRIFT for f in d.findings))
    first_thr = next(i for i, _, d in res if any(f.type == AnomalyType.THRESHOLD_EXCEEDED for f in d.findings))
    assert first_drift < first_thr          # 전조 경보가 임계치 초과보다 먼저
    assert (first_thr - first_drift) * 5 >= 60  # 최소 1분 이상 먼저


def test_compressor_failure_is_critical():
    # 컴프레서 정지 → COMPRESSOR_FAILURE 소견이 나오고 전체 심각도가 CRITICAL 이어야 한다
    res = run(Scenario.COMPRESSOR_FAILURE, 60)
    assert AnomalyType.COMPRESSOR_FAILURE in types(res)
    assert any(d.severity == Severity.CRITICAL for _, _, d in res)


def test_recovers_to_normal():
    # 장애가 끝나 복구된 뒤에는 탐지 결과가 다시 NORMAL 로 돌아와야 한다
    res = run(Scenario.COMPRESSOR_FAILURE, 400)
    assert res[-1][2].severity == Severity.NORMAL
