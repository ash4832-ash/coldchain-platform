"""
[수집 파이프라인] 이 서비스의 '심장'. 5초마다 아래 흐름을 반복한다.

    ┌─────────────┐   ┌──────────┐   ┌──────────────┐   ┌─────────────────┐
    │ Simulator   │──▶│ DB 적재   │──▶│ Detector     │──▶│ Java 알람 API    │
    │ (센서값 생성)│   │(repository)│  │ (이상 판단)   │   │ (AlarmClient)   │
    └─────────────┘   └──────────┘   └──────────────┘   └─────────────────┘

■ 클래스 관계 (Pipeline 이 모든 것을 '조립'하는 오케스트레이터)
    Pipeline
      ├─ sims      {freezer_id: FreezerSimulator}   냉동고별 시뮬레이터
      ├─ detectors {freezer_id: AnomalyDetector}    냉동고별 탐지기 (각자 최근 데이터 윈도우 보유)
      ├─ status    {freezer_id: LiveStatus}         화면에 보여줄 최신 상태 (메모리)
      ├─ alarms    AlarmClient                      Java 호출
      └─ repository (모듈 함수)                      DB 저장

■ 알람 중복 방지 로직 (_handle_alarms)
  같은 이상이 계속되는 동안 5초마다 알람을 보내면 폭주한다. 그래서
    _active[냉동고] = 이미 알람을 보낸 이상 유형의 집합  → 새로운 유형일 때만 전송
    _normal_streak  = 정상이 연속된 횟수               → 12회(1분) 연속 정상이면 '복구'로 판단
  (Java 서버도 같은 (냉동고,유형) 미해결 알람이 있으면 무시하므로 이중으로 안전하다)
"""
from __future__ import annotations

import asyncio
import logging
import random
import time
from dataclasses import dataclass

from app.config import settings
from app.domain.detector import AnomalyDetector
from app.domain.models import AnomalyType, Detection, FreezerSpec, Reading, Scenario, Severity
from app.infra import repository
from app.infra.alarm_client import AlarmClient
from app.services.simulator import FreezerSimulator

log = logging.getLogger("pipeline")


@dataclass
class LiveStatus:
    """대시보드 카드에 표시할 냉동고별 최신 상태 (GET /ai/status 응답 형태)."""
    freezer_id: int
    code: str
    temperature_c: float | None = None
    door_open: bool = False
    compressor_current_a: float | None = None
    severity: str = Severity.NORMAL.value
    scenario: str = Scenario.NORMAL.value
    z_score: float = 0.0
    slope_c_per_min: float = 0.0
    eta_minutes: float | None = None
    findings: list[str] | None = None
    updated_at: str | None = None


class Pipeline:
    def __init__(self, specs: list[FreezerSpec], alarm_client: AlarmClient):
        self.specs = {s.id: s for s in specs}
        # 냉동고 1대당 시뮬레이터/탐지기/상태를 1개씩 만든다 (dict 컴프리헨션)
        self.sims = {s.id: FreezerSimulator(s) for s in specs}
        self.detectors = {s.id: AnomalyDetector(s, settings.tick_seconds) for s in specs}
        self.status = {s.id: LiveStatus(s.id, s.code) for s in specs}
        self._active: dict[int, set[AnomalyType]] = {s.id: set() for s in specs}   # 이미 알린 이상 유형
        self._normal_streak: dict[int, int] = {s.id: 0 for s in specs}             # 정상 연속 횟수
        self._pending_recovery: set[int] = set()    # '복구 통지'를 보내야 하는데 아직 못 보낸 냉동고
        self.alarms = alarm_client
        self._rng = random.Random()
        self._task: asyncio.Task | None = None

    # ── 라이프사이클 ──
    def start(self) -> None:
        """백그라운드 태스크로 루프 시작. (FastAPI 가 요청을 받는 동안 옆에서 계속 돈다)"""
        self._task = asyncio.create_task(self._run(), name="telemetry-pipeline")

    async def stop(self) -> None:
        """앱 종료 시 루프를 취소하고 끝날 때까지 기다린다."""
        if self._task:
            self._task.cancel()
            try:
                await self._task
            except asyncio.CancelledError:
                pass

    def trigger(self, freezer_id: int, scenario: Scenario) -> None:
        """(데모) 화면의 '시나리오 주입' 버튼이 호출. 해당 냉동고 시뮬레이터에 장애를 시작시킨다."""
        self.sims[freezer_id].start(scenario)

    # ── 메인 루프 ──
    async def _run(self) -> None:
        log.info("pipeline started (tick=%ss, freezers=%d)", settings.tick_seconds, len(self.sims))
        while True:
            started = time.monotonic()
            try:
                await self.tick()
            except asyncio.CancelledError:
                raise
            except Exception:  # noqa: BLE001 - 루프는 죽지 않아야 한다
                # DB 일시 오류 등이 나도 로그만 남기고 다음 tick 에서 계속한다 (모니터링 시스템은 멈추면 안 됨)
                log.exception("tick 처리 중 오류")
            # 처리에 걸린 시간만큼 빼고 쉰다 → 항상 일정한 주기(5초) 유지
            await asyncio.sleep(max(0.0, settings.tick_seconds - (time.monotonic() - started)))

    async def tick(self) -> None:
        """1주기 처리: 자동 장애 주입 → 센서값 생성 → DB 저장 → 냉동고별 탐지/알람."""
        if settings.auto_scenarios:
            self._maybe_inject()
        readings = [sim.step() for sim in self.sims.values()]
        await repository.insert_readings(readings)
        for r in readings:
            det = self.detectors[r.freezer_id].evaluate(r)
            self._update_status(r, det)
            await self._handle_alarms(r, det)

    def _maybe_inject(self) -> None:
        """정상 운전 중인 냉동고에 낮은 확률로 장애를 자동 주입 (데모가 저절로 살아 움직이게)."""
        for sim in self.sims.values():
            # 확률 0.4%/tick → 5초 주기에서 냉동고당 평균 약 20분에 1회
            if sim.is_idle and self._rng.random() < 0.004:
                sc = self._rng.choices(
                    [Scenario.DOOR_OPEN, Scenario.REFRIGERANT_LEAK, Scenario.COMPRESSOR_FAILURE],
                    weights=[0.6, 0.25, 0.15])[0]    # 문 열림이 가장 흔하고 컴프레서 고장은 드물게
                log.info("[auto] %s ← %s", sim.spec.code, sc.value)
                sim.start(sc)

    def _update_status(self, r: Reading, det: Detection) -> None:
        """최신 측정/탐지 결과를 메모리 상태(LiveStatus)에 반영 → /ai/status 가 이 값을 돌려준다."""
        s = self.status[r.freezer_id]
        s.temperature_c, s.door_open, s.compressor_current_a = r.temperature_c, r.door_open, r.compressor_current_a
        s.severity = det.severity.value
        s.scenario = self.sims[r.freezer_id].scenario.value
        s.z_score, s.slope_c_per_min, s.eta_minutes = round(det.z_score, 2), round(det.slope_c_per_min, 2), (
            round(det.eta_minutes, 1) if det.eta_minutes is not None else None)
        s.findings = [f.message for f in det.findings]
        s.updated_at = r.recorded_at.isoformat()

    async def _handle_alarms(self, r: Reading, det: Detection) -> None:
        """탐지 결과를 알람 이벤트로 변환한다. (새로 생긴 이상만 전송, 복구는 1분 연속 정상일 때 통지)"""
        fid = r.freezer_id
        active = self._active[fid]
        # ① 아직 알리지 않은 새로운 유형의 이상이면 Java 로 전송. 전송에 성공했을 때만 '알림 완료'로 기록.
        for f in det.findings:
            if f.type not in active and await self.alarms.raise_alarm(
                    fid, f.type.value, f.severity.value, f.message, r.temperature_c):
                active.add(f.type)
                log.info("ALARM %s %s: %s", self.specs[fid].code, f.severity.value, f.message)

        # ② 이상이 하나라도 있으면 '정상 연속' 카운터와 복구 대기를 초기화하고 끝
        if det.findings:
            self._normal_streak[fid] = 0
            self._pending_recovery.discard(fid)
            return
        # ③ 이상이 없으면 정상 연속 횟수 +1. 12회(=1분) 연속 정상이면 '복구'로 판단해 Java 에 통지.
        #    (일시적으로 정상 값이 나온 것을 복구로 오판하지 않기 위한 완충 장치)
        self._normal_streak[fid] += 1
        if (active or fid in self._pending_recovery) and self._normal_streak[fid] >= settings.recovery_ticks:
            if await self.alarms.notify_recovered(fid):
                active.clear()    # 다음에 같은 이상이 또 생기면 새 알람을 보낼 수 있게 초기화
                self._pending_recovery.discard(fid)
                log.info("RECOVERED %s", self.specs[fid].code)
            else:
                self._pending_recovery.add(fid)    # 통지 실패 → 다음 tick 에 다시 시도
