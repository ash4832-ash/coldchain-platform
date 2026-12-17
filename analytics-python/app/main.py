"""
[애플리케이션 진입점] FastAPI 앱을 만들고, 시작/종료 시 필요한 객체를 조립(Composition Root)한다.

■ 실행:  uvicorn app.main:app --port 8000

■ 조립 순서 (lifespan 의 yield 이전 = 시작 / 이후 = 종료)
    1) DB 커넥션 풀 생성 + 파티션 보장          (infra/db.py)
    2) DB 에서 냉동고 목록 로드                 (infra/repository.py)
    3) Java 알람 클라이언트 생성                (infra/alarm_client.py)
    4) Pipeline 생성 → app.state 에 저장 → 백그라운드 루프 시작 (services/pipeline.py)
    5) (종료 시) 루프 정지 → HTTP 클라이언트/DB 풀 닫기

  '무엇을 어떤 순서로 만들어 서로 연결하는가'는 이 파일만 보면 된다. (의존성 조립을 한곳에 모으는 패턴)
"""
import logging
from contextlib import asynccontextmanager

from fastapi import FastAPI
from fastapi.middleware.cors import CORSMiddleware

from app.api.routes import router
from app.infra import db, repository
from app.infra.alarm_client import AlarmClient
from app.services.pipeline import Pipeline

logging.basicConfig(level=logging.INFO, format="%(asctime)s %(levelname)s %(name)s - %(message)s")


@asynccontextmanager
async def lifespan(app: FastAPI):
    # ── 시작 ──
    await db.init_pool()
    specs = await repository.load_freezers()
    client = AlarmClient()
    pipeline = Pipeline(specs, client)
    app.state.pipeline = pipeline     # 라우터에서 request.app.state.pipeline 으로 접근
    pipeline.start()
    yield
    # ── 종료 ──
    await pipeline.stop()
    await client.close()
    await db.close_pool()


app = FastAPI(title="ColdChain Analytics", version="1.0.0", lifespan=lifespan)
# 개발 편의를 위한 CORS 허용 (프론트는 보통 Vite 프록시를 쓰므로 직접 호출 시에만 필요)
app.add_middleware(CORSMiddleware, allow_origins=["http://localhost:5173"], allow_methods=["*"], allow_headers=["*"])
app.include_router(router)
