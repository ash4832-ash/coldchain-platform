"""
[설정] 환경변수 / .env 파일을 읽어 애플리케이션 설정을 한곳에서 관리한다.

■ 공부 포인트
  - pydantic-settings 의 BaseSettings 는 '환경변수 > .env > 기본값' 순서로 값을 채운다.
    (예: 환경변수 DATABASE_URL 이 있으면 아래 database_url 기본값보다 우선한다)
  - 필드 이름은 소문자 snake_case 로 써도 환경변수는 대소문자를 구분하지 않고 매칭된다.
  - 모듈 맨 아래의 `settings` 객체를 다른 파일에서 import 해서 공유한다. (싱글턴처럼 사용)

■ 이 파일을 사용하는 곳
  infra/db.py(DB 접속), infra/alarm_client.py(Java 주소/키), services/pipeline.py(주기, 복구 판단)
"""
from pydantic_settings import BaseSettings, SettingsConfigDict


class Settings(BaseSettings):
    # .env 파일을 읽고, 정의되지 않은 환경변수는 무시한다(extra="ignore")
    model_config = SettingsConfigDict(env_file=".env", extra="ignore")

    # PostgreSQL 접속 주소 (asyncpg 형식)
    database_url: str = "postgresql://postgres:postgres@localhost:5432/coldchain"
    # 알람을 보낼 Java(Spring Boot) 서버 주소와, 내부 호출용 공유 키(Java 의 X-Internal-Key 검사와 짝)
    java_base_url: str = "http://localhost:8080"
    internal_api_key: str = "dev-internal-key"
    tick_seconds: float = 5.0          # 센서 생성/탐지 주기
    auto_scenarios: bool = True        # 장애 시나리오 무작위 자동 주입
    recovery_ticks: int = 12           # 정상 상태가 이만큼 연속되면 '복구'로 판단 (5초 x 12 = 1분)


# 앱 전체에서 공유하는 설정 객체
settings = Settings()
