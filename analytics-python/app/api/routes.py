"""
[REST API 라우터] 프론트엔드(React)가 호출하는 Python 서비스의 HTTP 엔드포인트. (Inbound Adapter)

    GET  /ai/health                          상태 확인
    GET  /ai/status                          냉동고별 실시간 상태 (대시보드 카드, 3초 폴링)
    POST /ai/simulator/{id}/scenario         (데모) 장애 시나리오 주입
    GET  /ai/telemetry/{id}?minutes=30       Pandas 로 계산한 차트 데이터 (5초 폴링)

■ 클래스 관계
    routes ──▶ request.app.state.pipeline (Pipeline)   : 실시간 상태/시나리오 주입
    routes ──▶ repository.fetch_recent                  : 차트용 과거 데이터 조회
  라우터는 '요청 받기/응답 만들기'만 하고 실제 업무는 Pipeline/Repository 에 위임한다.
"""
from __future__ import annotations

from datetime import datetime, timedelta, timezone

import pandas as pd
from fastapi import APIRouter, HTTPException, Query, Request
from pydantic import BaseModel

from app.domain.models import Scenario
from app.infra import repository

router = APIRouter(prefix="/ai", tags=["analytics"])


def _pipeline(request: Request):
    """main.py 의 lifespan 에서 app.state 에 넣어 둔 Pipeline 을 꺼내는 헬퍼."""
    return request.app.state.pipeline


@router.get("/health")
async def health():
    return {"status": "UP"}


@router.get("/status")
async def live_status(request: Request):
    """냉동고별 실시간 상태 (최신 온도, 탐지 결과, 현재 시뮬레이션 시나리오)."""
    return list(_pipeline(request).status.values())


class ScenarioBody(BaseModel):
    """요청 본문 검증용 모델. scenario 가 Scenario enum 값이 아니면 FastAPI 가 자동으로 422 응답."""
    scenario: Scenario


@router.post("/simulator/{freezer_id}/scenario")
async def inject_scenario(freezer_id: int, body: ScenarioBody, request: Request):
    """데모용: 장애 시나리오를 즉시 주입 (NORMAL 은 강제 복구)."""
    p = _pipeline(request)
    if freezer_id not in p.sims:
        raise HTTPException(404, "unknown freezer")
    p.trigger(freezer_id, body.scenario)
    return {"freezerId": freezer_id, "scenario": body.scenario}


@router.get("/telemetry/{freezer_id}")
async def telemetry(freezer_id: int, request: Request, minutes: int = Query(30, ge=1, le=360)):
    """Pandas 로 Rolling Mean/Std, Z-score 를 계산해 차트용 데이터로 반환."""
    p = _pipeline(request)
    spec = p.specs.get(freezer_id)
    if spec is None:
        raise HTTPException(404, "unknown freezer")
    rows = await repository.fetch_recent(freezer_id, datetime.now(timezone.utc) - timedelta(minutes=minutes))
    if not rows:
        return {"freezerId": freezer_id, "target": spec.target_temp_c, "threshold": spec.alarm_threshold_c, "points": []}

    # ── Pandas 분석 ──
    # DB 조회 결과(딕셔너리 리스트)를 DataFrame(표) 으로 만들어 이동통계를 계산한다.
    df = pd.DataFrame(rows)
    # 이동평균: 최근 12개 점(약 1분)의 평균. 데이터가 3개 미만인 초반부는 NaN
    df["rolling_mean"] = df["temperature_c"].rolling(12, min_periods=3).mean()
    # 이동표준편차. clip(lower=0.15): 편차가 너무 작을 때 Z-score 가 폭주하지 않도록 하한 설정
    std = df["temperature_c"].rolling(12, min_periods=3).std().clip(lower=0.15)
    # shift(1): 현재 행이 아니라 '직전까지의' 평균/표준편차와 비교 (현재값이 평균을 끌어당기지 않도록)
    prev_mean, prev_std = df["rolling_mean"].shift(1), std.shift(1)
    df["z_score"] = (df["temperature_c"] - prev_mean) / prev_std
    # 이상 표시: 급상승(z>3.5)이거나 임계치 초과 → 차트에 빨간 점으로 그려짐
    df["anomaly"] = (df["z_score"] > 3.5) | (df["temperature_c"] > spec.alarm_threshold_c)
    df["recorded_at"] = df["recorded_at"].map(lambda t: t.isoformat())
    # NaN 은 JSON 으로 표현할 수 없으므로 None(null) 으로 바꾼다
    df = df.astype(object).where(df.notnull(), None)
    return {
        "freezerId": freezer_id,
        "target": spec.target_temp_c,
        "threshold": spec.alarm_threshold_c,
        "points": [
            {k: (round(v, 2) if isinstance(v, float) else v) for k, v in row.items()}
            for row in df.to_dict(orient="records")
        ],
    }
