"""
[가상 센서 시뮬레이터] 실제 장비 없이 냉동고 센서값을 만들어 내는 '상태 기계(State Machine)'.

■ 상태 전이
    NORMAL ──start()──▶ DOOR_OPEN | REFRIGERANT_LEAK | COMPRESSOR_FAILURE
                              │  (정해진 tick 수 동안 증상 진행)
                              ▼
                         _recovering=True  (편차가 지수적으로 감소)
                              ▼
                           NORMAL

■ 핵심 변수: _offset
  '목표온도(-80℃) 대비 얼마나 벗어났는가(℃)'. 최종 온도 = 목표 + _offset + 물결(sin) + 노이즈.
  시나리오마다 _offset 을 올리는 방식이 다르다.
    - 문 열림   : 목표값(+7℃)을 향해 35% 씩 접근(빠르게 오르다 포화) → 문 닫으면 서서히 복구
    - 냉매 누설 : 매 tick 약 +0.10℃ (5초 기준 → 분당 1.2℃ 정도의 완만한 상승)
    - 컴프레서  : 매 tick 약 +0.9℃ (분당 ~11℃, 급상승) + 전류 0.3A 로 급감

■ 클래스 관계
    Pipeline ─ 냉동고마다 1개 생성 ─▶ FreezerSimulator ─ step() ─▶ Reading
    (API 의 시나리오 주입 버튼 → Pipeline.trigger() → FreezerSimulator.start())
"""
from __future__ import annotations

import math
import random
from datetime import datetime, timezone

from app.domain.models import FreezerSpec, Reading, Scenario


class FreezerSimulator:
    def __init__(self, spec: FreezerSpec, rng: random.Random | None = None):
        self.spec = spec
        # rng 를 외부에서 주입할 수 있게 한 이유: 테스트에서 seed 고정 → 같은 결과 재현
        self.rng = rng or random.Random()
        self.scenario = Scenario.NORMAL
        self._ticks = 0            # 현재 시나리오가 시작된 뒤 지난 tick 수
        self._duration = 0         # 증상이 지속되는 tick 수 (지나면 복구 단계로)
        self._offset = 0.0         # 목표온도 대비 편차(℃)
        self._recovering = False   # 복구(편차 감소) 중인지
        self._door_open = False
        self._current = 5.0
        # 냉동고마다 약한 주기 물결의 위상을 다르게 해서 4대가 똑같은 그래프가 되지 않도록 함
        self._phase = self.rng.random() * 6.28

    # ── 시나리오 제어 ──
    def start(self, scenario: Scenario) -> None:
        """시나리오를 시작한다. NORMAL 을 주면 '강제 복구'(진행 중인 장애를 복구 단계로 전환)."""
        self._ticks = 0
        self._recovering = False
        self._door_open = False
        if scenario == Scenario.NORMAL:       # 강제 복구
            self.scenario = Scenario.NORMAL if self._offset < 0.3 else self.scenario
            self._recovering = self.scenario != Scenario.NORMAL
            return
        self.scenario = scenario
        # 시나리오별 지속 시간(tick). 5초 x tick = 실제 지속 시간
        self._duration = {
            Scenario.DOOR_OPEN: self.rng.randint(7, 10),
            Scenario.REFRIGERANT_LEAK: 200,    # 약 17분 뒤 수리된 것으로 간주
            Scenario.COMPRESSOR_FAILURE: 60,   # 약 5분 뒤 복구
        }[scenario]

    @property
    def is_idle(self) -> bool:
        """장애 없이 정상 운전 중인가? (자동 장애 주입 대상 판단에 사용)"""
        return self.scenario == Scenario.NORMAL

    # ── 1 tick 진행 ──
    def step(self, now: datetime | None = None) -> Reading:
        """시간을 한 칸(5초) 진행시키고 그 시점의 센서값을 만들어 돌려준다."""
        rng = self.rng
        self._ticks += 1
        current = 5.0 + rng.gauss(0, 0.12)      # 정상 컴프레서 전류: 평균 5A, 표준편차 0.12
        sc = self.scenario

        # ① 시나리오별로 편차(_offset), 전류, 문 상태를 갱신
        if sc == Scenario.DOOR_OPEN:
            if self._ticks <= self._duration and not self._recovering:
                self._door_open = True
                self._offset += (7.0 - self._offset) * 0.35    # 목표(+7℃)로 35% 씩 접근
                current += 0.8                                  # 더운 공기 유입 → 컴프레서가 힘들게 일함
            else:
                self._door_open = False
                self._recovering = True
        elif sc == Scenario.REFRIGERANT_LEAK:
            if self._ticks <= self._duration and not self._recovering:
                self._offset += 0.10 + rng.gauss(0, 0.02)       # 꾸준히 조금씩 상승(드리프트)
                current += min(self._offset * 0.03, 0.8)        # 냉각이 약해져 전류가 약간 증가
            else:
                self._recovering = True
        elif sc == Scenario.COMPRESSOR_FAILURE:
            if self._ticks <= self._duration and not self._recovering:
                self._offset = min(self._offset + 0.9 + rng.gauss(0, 0.1), 45.0)   # 급상승(상한 45℃)
                current = 0.3 + abs(rng.gauss(0, 0.05))                            # 전류 급감 = 컴프레서 정지
            else:
                self._recovering = True

        # ② 복구 단계: 매 tick 편차를 10% 씩 줄여 지수적으로 목표온도로 되돌린다
        if self._recovering:
            self._offset *= 0.9
            if self._offset < 0.3:        # 충분히 가까워지면 완전히 정상 복귀
                self._offset = 0.0
                self.scenario = Scenario.NORMAL
                self._recovering = False
                self._door_open = False

        # ③ 최종 온도 = 목표 + 편차 + 느린 물결(±0.3℃) + 센서 노이즈(σ=0.2℃)
        wave = 0.3 * math.sin(self._ticks / 40 + self._phase)
        temp = self.spec.target_temp_c + self._offset + wave + rng.gauss(0, 0.2)
        return Reading(
            freezer_id=self.spec.id,
            recorded_at=now or datetime.now(timezone.utc),
            temperature_c=round(temp, 2),
            door_open=self._door_open,
            compressor_current_a=round(max(current, 0.0), 2),
        )
