"""
[저장소(Repository)] DB 에 접근하는 SQL 을 한곳에 모아 둔다. (Outbound Adapter)

■ 왜 분리하는가?
  services/pipeline.py 같은 업무 로직이 SQL 을 직접 알면, DB 가 바뀔 때 업무 코드까지 고쳐야 한다.
  '데이터를 읽고 쓰는 방법'만 이 파일이 책임지고, 위쪽은 함수 이름만 사용한다.

■ 사용처
  load_freezers  → main.py (기동 시 냉동고 목록 로드)
  insert_readings → pipeline.tick() (5초마다 4건 배치 저장)
  fetch_recent   → api/routes.py 의 /ai/telemetry (차트 데이터)

■ 공부 포인트
  - SQL 의 $1, $2 는 asyncpg 의 바인드 파라미터 (SQL 인젝션 방지).
  - ::float8 캐스팅: PostgreSQL numeric 은 파이썬 Decimal 로 오므로 float 로 바꿔 받는다.
"""
from __future__ import annotations

from datetime import datetime

from app.domain.models import FreezerSpec, Reading
from app.infra.db import pool


async def load_freezers() -> list[FreezerSpec]:
    """freezer 테이블 → FreezerSpec 목록"""
    rows = await pool().fetch(
        "SELECT id, code, name, target_temp_c::float8 AS t, alarm_threshold_c::float8 AS a FROM freezer ORDER BY id")
    return [FreezerSpec(r["id"], r["code"], r["name"], r["t"], r["a"]) for r in rows]


async def insert_readings(readings: list[Reading]) -> None:
    """센서값 여러 건을 한 번에 INSERT (executemany = 배치). 같은 시각 중복이면 무시."""
    await pool().executemany(
        """INSERT INTO sensor_telemetry (freezer_id, recorded_at, temperature_c, door_open, compressor_current_a)
           VALUES ($1, $2, $3, $4, $5) ON CONFLICT DO NOTHING""",
        [(r.freezer_id, r.recorded_at, r.temperature_c, r.door_open, r.compressor_current_a) for r in readings],
    )


async def fetch_recent(freezer_id: int, since: datetime) -> list[dict]:
    """특정 냉동고의 since 이후 센서값을 시간순으로 조회. (PK 가 freezer_id+recorded_at 이라 빠름)"""
    rows = await pool().fetch(
        """SELECT recorded_at, temperature_c::float8 AS temperature_c, door_open,
                  compressor_current_a::float8 AS compressor_current_a
           FROM sensor_telemetry WHERE freezer_id = $1 AND recorded_at >= $2 ORDER BY recorded_at""",
        freezer_id, since)
    return [dict(r) for r in rows]
