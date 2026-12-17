"""
[Java 알람 API 클라이언트] Python 이 이상을 감지하면 Java 서버에 알람 생성을 요청한다. (Outbound Adapter)

■ 서비스 간 역할 분담
    Python : '이상인가?' 판단만 한다 (분석)
    Java   : 알람 저장, 담당자 지정, 에스컬레이션, 감사 로그 (업무/규제 처리)
  → 두 서비스는 HTTP 로 대화한다. 이 클래스가 그 통로.

■ 호출되는 Java 엔드포인트 (Java 의 InternalAlarmController)
    POST /api/internal/alarms            새 알람 (같은 유형 미해결 알람이 있으면 Java 가 무시)
    POST /api/internal/alarms/recovered  센서가 정상 복귀했음을 통지

■ 공부 포인트
  - 반환값이 bool: 성공하면 True. 실패(Java 가 꺼져 있음 등)하면 예외를 던지지 않고 False 를 돌려
    Pipeline 이 '다음 tick 에 재시도' 하도록 한다. → 일시 장애에도 수집 루프가 죽지 않는다.
  - X-Internal-Key 헤더: Java 쪽 인터셉터가 검사하는 내부 호출용 비밀 키.
"""
from __future__ import annotations

import logging

import httpx

from app.config import settings

log = logging.getLogger("alarm-client")


class AlarmClient:
    def __init__(self) -> None:
        # AsyncClient 를 1개 만들어 재사용 (연결 재사용으로 효율적). base_url/헤더를 공통 설정.
        self._http = httpx.AsyncClient(
            base_url=settings.java_base_url,
            headers={"X-Internal-Key": settings.internal_api_key},
            timeout=5.0,
        )

    async def raise_alarm(self, freezer_id: int, type_: str, severity: str, message: str, temperature_c: float) -> bool:
        """알람 생성 요청. 성공 True / 실패 False."""
        try:
            r = await self._http.post("/api/internal/alarms", json={
                "freezerId": freezer_id, "type": type_, "severity": severity,
                "message": message, "temperatureC": temperature_c})
            r.raise_for_status()      # 4xx/5xx 면 예외 발생 → 아래 except 로
            return True
        except httpx.HTTPError as e:
            log.warning("알람 전송 실패(다음 tick 에 재시도): %s", e)
            return False

    async def notify_recovered(self, freezer_id: int) -> bool:
        """'센서가 정상으로 돌아왔다'고 Java 에 통지. (미확인 알람은 사람이 확인해야 종료됨)"""
        try:
            r = await self._http.post("/api/internal/alarms/recovered", json={"freezerId": freezer_id})
            r.raise_for_status()
            return True
        except httpx.HTTPError as e:
            log.warning("복구 통지 실패(다음 tick 에 재시도): %s", e)
            return False

    async def close(self) -> None:
        await self._http.aclose()
