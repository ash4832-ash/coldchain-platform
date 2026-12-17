"""
[이상 탐지기] 센서값 1건씩 받아 '지금 이상한가?'를 판단하는 순수 도메인 로직.

■ 핵심 아이디어 — 왜 고정 임계치(-70℃)만 쓰지 않는가?
  임계치 초과를 보면 이미 늦다(시료가 녹기 시작). 그래서 '임계치에 도달하기 전의 징후'를 같이 본다.
    1. Rolling Mean / Std 기반 Z-score  → 급격한 상승(SUDDEN_RISE)
    2. 최근 3분 선형회귀 기울기(℃/분)   → 완만한 드리프트(PRECURSOR_DRIFT) + 임계치 도달 예상 시간(ETA)
    3. 컴프레서 전류 + 온도 추세        → 컴프레서 정지(COMPRESSOR_FAILURE)
    4. 문 열림 지속 시간                → DOOR_OPEN_LONG
    5. 고정 임계치                      → THRESHOLD_EXCEEDED

■ 클래스 관계
    Pipeline ──(냉동고마다 1개 생성)──▶ AnomalyDetector ──(결과)──▶ Detection ─ 포함 ─▶ Finding[]
                                            │
                                            └─ 입력: Reading(측정값), FreezerSpec(목표/임계 온도)
  - 탐지기는 '상태(최근 측정값 deque)'를 가진 객체다. 냉동고 1대당 탐지기 1개를 유지해야
    냉동고끼리 데이터가 섞이지 않는다.
"""
from __future__ import annotations

from collections import deque

import numpy as np

from .models import AnomalyType, Detection, Finding, FreezerSpec, Reading, Severity

BASELINE_POINTS = 60      # 5초 x 60 = 5분 베이스라인
SLOPE_POINTS = 36         # 5초 x 36 = 3분 기울기 창
MIN_STD = 0.15            # 센서 노이즈 하한 (std 가 0에 가까울 때 z 폭주 방지)
Z_LIMIT = 3.5             # Z-score 가 이 값을 넘으면 '평소와 다른 급상승'으로 본다
DRIFT_SLOPE_C_PER_MIN = 0.4   # 분당 0.4℃ 이상 꾸준히 오르면 드리프트 후보
DRIFT_ETA_LIMIT_MIN = 30.0    # 임계치까지 30분 이내로 남았을 때만 경고 (너무 먼 미래는 경고하지 않음)
DOOR_OPEN_LIMIT_TICKS = 6  # 30초 (5초 x 6)
LOW_CURRENT_A = 1.0        # 이 값 미만이면 컴프레서가 멈춘 것으로 본다


class AnomalyDetector:
    def __init__(self, spec: FreezerSpec, tick_seconds: float = 5.0):
        self.spec = spec
        self.tick_minutes = tick_seconds / 60.0   # 기울기를 '℃/분' 단위로 만들기 위한 환산값
        # deque(maxlen=N): 가득 차면 오래된 값이 자동으로 밀려나는 '슬라이딩 윈도우'
        self._temps: deque[float] = deque(maxlen=BASELINE_POINTS + 1)   # 최근 온도들 (+1 은 현재값 몫)
        self._doors: deque[bool] = deque(maxlen=SLOPE_POINTS + 4)       # 최근 문 열림 여부
        self._door_streak = 0           # 문이 연속으로 열려 있는 tick 수
        self._low_current_streak = 0    # 컴프레서 전류가 연속으로 낮은 tick 수 (일시적 노이즈 배제용)

    def evaluate(self, r: Reading) -> Detection:
        """측정값 1건을 평가해 Detection 을 돌려준다. (5초마다 호출됨)"""
        x = r.temperature_c
        spec = self.spec

        # ── 0) 내부 상태(윈도우, 연속 카운터) 갱신 ──
        self._temps.append(x)
        self._doors.append(r.door_open)
        # 조건이 이어지면 +1, 끊기면 0 으로 리셋 → '연속 N회' 판정에 사용
        self._door_streak = self._door_streak + 1 if r.door_open else 0
        self._low_current_streak = self._low_current_streak + 1 if r.compressor_current_a < LOW_CURRENT_A else 0

        det = Detection(freezer_id=r.freezer_id)
        temps = np.asarray(self._temps, dtype=float)

        # ── 1) Z-score: 현재값을 '직전 5분 베이스라인'과 비교 ──
        #   z = (현재값 - 평균) / 표준편차.  z=3.5 면 평소 변동폭의 3.5배만큼 튀었다는 뜻.
        #   베이스라인에 현재값을 섞으면 평균이 끌려가므로 마지막 값을 뺀(temps[:-1]) 과거만 사용한다.
        if len(temps) >= 20:   # 데이터가 너무 적을 땐 통계가 불안정하므로 계산하지 않음
            base = temps[:-1]
            det.z_score = float((x - base.mean()) / max(float(base.std()), MIN_STD))

        # ── 2) 기울기(℃/분)와 임계치 도달 예상 시간 ──
        #   최근 3분(36개) 점에 직선을 맞추면(np.polyfit 1차) 그 직선의 기울기가 '온도 변화 속도'.
        if len(temps) >= SLOPE_POINTS:
            y = temps[-SLOPE_POINTS:]
            t = np.arange(SLOPE_POINTS) * self.tick_minutes     # x 축을 '분' 단위 시간으로
            det.slope_c_per_min = float(np.polyfit(t, y, 1)[0])
            if det.slope_c_per_min > 0.05:   # 0.05 이하는 센서 노이즈 수준이므로 ETA 를 계산하지 않음
                # ETA = (임계치 - 현재온도) / 상승속도.  예: (-70 - -76) / 1.2 = 5분
                det.eta_minutes = max(0.0, (spec.alarm_threshold_c - x) / det.slope_c_per_min)

        # 최근 몇 분 안에 문이 열린 적이 있는지 → 문을 열면 온도가 정상적으로 올랐다 내려가므로
        # 그 회복 곡선을 '이상'으로 오탐하지 않기 위한 장치
        recent_door = any(self._doors)
        findings: list[Finding] = []

        # ── 3) 규칙 평가: 각 규칙이 해당되면 Finding 을 추가 ──
        # (a) 고정 임계치 초과 → 위험
        if x > spec.alarm_threshold_c:
            findings.append(Finding(AnomalyType.THRESHOLD_EXCEEDED, Severity.CRITICAL,
                                    f"온도 {x:.1f}℃ 가 임계치 {spec.alarm_threshold_c:.0f}℃ 를 초과했습니다."))

        # (b) 컴프레서 정지: 전류가 3회 연속 낮고, 동시에 온도가 오르는 중 → 위험
        #     (전류만 낮은 건 일시적 센서 노이즈일 수 있으므로 온도 상승을 함께 요구)
        if self._low_current_streak >= 3 and (det.slope_c_per_min > 0.5 or x > spec.target_temp_c + 3):
            findings.append(Finding(AnomalyType.COMPRESSOR_FAILURE, Severity.CRITICAL,
                                    f"컴프레서 전류가 {r.compressor_current_a:.1f}A 로 떨어지고 온도가 상승 중입니다."))

        # (c) 문이 30초 이상 연속으로 열려 있음 → 주의
        if self._door_streak >= DOOR_OPEN_LIMIT_TICKS:
            sec = int(self._door_streak * self.tick_minutes * 60)
            findings.append(Finding(AnomalyType.DOOR_OPEN_LONG, Severity.WARNING,
                                    f"문이 {sec}초 이상 열려 있습니다."))

        # (d)(e) 통계 기반 규칙은 '최근 문 열림이 없을 때만' 적용 (문 열림 직후 변동은 정상 현상)
        if not recent_door:
            # (d) 급상승: z-score 가 크고, 실제로 목표보다 1℃ 넘게 올라 있을 때
            if det.z_score > Z_LIMIT and x > spec.target_temp_c + 1:
                findings.append(Finding(AnomalyType.SUDDEN_RISE, Severity.WARNING,
                                        f"온도가 평소 대비 급상승했습니다. (z={det.z_score:.1f})"))
            # (e) 고장 전조(드리프트): 분당 0.4℃ 이상 꾸준히 오르고, 임계치까지 30분 이내
            #     → 임계치를 넘기 '전에' 미리 경고하는 것이 이 시스템의 핵심 가치
            if (det.slope_c_per_min >= DRIFT_SLOPE_C_PER_MIN and x > spec.target_temp_c + 1.5
                    and det.eta_minutes is not None and det.eta_minutes <= DRIFT_ETA_LIMIT_MIN):
                findings.append(Finding(AnomalyType.PRECURSOR_DRIFT, Severity.WARNING,
                                        f"온도가 서서히 상승 중입니다. ({det.slope_c_per_min:.1f}℃/분, "
                                        f"임계치 도달 예상 {det.eta_minutes:.0f}분)"))

        # ── 4) 최종 심각도 = 소견 중 가장 높은 것 (CRITICAL > WARNING > NORMAL) ──
        det.findings = findings
        if any(f.severity == Severity.CRITICAL for f in findings):
            det.severity = Severity.CRITICAL
        elif findings:
            det.severity = Severity.WARNING
        return det
