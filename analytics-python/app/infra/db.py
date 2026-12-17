"""
[DB 연결 풀] asyncpg 커넥션 풀을 앱 시작 시 1번 만들고 모든 저장소 코드가 공유한다.

■ 공부 포인트
  - 커넥션 풀: 요청마다 DB 연결을 새로 맺으면 느리므로, 미리 연결 몇 개를 만들어 두고 빌려 쓴다.
  - 모듈 전역 변수 _pool 에 풀을 보관하고 pool() 함수로 꺼내 쓰는 단순한 싱글턴 패턴.
  - 호출 순서: main.py 의 lifespan 시작 → init_pool() / 종료 → close_pool()
"""
import asyncpg

from app.config import settings

_pool: asyncpg.Pool | None = None


async def init_pool() -> asyncpg.Pool:
    """풀 생성 + 센서 데이터 월 파티션 보장. (앱 기동 시 1회 호출)"""
    global _pool
    _pool = await asyncpg.create_pool(settings.database_url, min_size=1, max_size=5)
    async with _pool.acquire() as conn:
        # 현재월/다음달 파티션 보장 (파티션이 없으면 INSERT 가 실패하기 때문)
        await conn.execute("SELECT ensure_telemetry_partition(now())")
        await conn.execute("SELECT ensure_telemetry_partition(now() + interval '1 month')")
    return _pool


def pool() -> asyncpg.Pool:
    """초기화된 풀을 돌려준다. 초기화 전에 호출하면 AssertionError."""
    assert _pool is not None, "DB pool not initialised"
    return _pool


async def close_pool() -> None:
    if _pool:
        await _pool.close()
