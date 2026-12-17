/**
 * [대시보드 API] 서버 호출 함수 모음. 컴포넌트는 URL 을 직접 알지 않고 이 함수만 사용한다. (호출처는 DashboardPage)
 *   fetchFreezers    → Java   : 냉동고 목록 + 슬롯 점유율 + 알람 수
 *   fetchLiveStatus  → Python : 냉동고별 실시간 상태(최신 온도, 탐지 결과)   ※ /ai/* 는 Vite 프록시가 8000 으로 전달
 *   fetchTelemetry   → Python : Pandas 로 계산한 차트 데이터 (이동평균, z-score, 이상 여부)
 *   injectScenario   → Python : (데모) 장애 시나리오 주입
 */
import { http } from '../../shared/api/http'
import type { FreezerSummary, LiveStatus, TelemetryResponse } from '../../shared/api/types'

export const fetchFreezers = () => http.get<FreezerSummary[]>('/api/freezers')
export const fetchLiveStatus = () => http.get<LiveStatus[]>('/ai/status')
export const fetchTelemetry = (id: number, minutes: number) =>
  http.get<TelemetryResponse>(`/ai/telemetry/${id}?minutes=${minutes}`)
export const injectScenario = (id: number, scenario: string) =>
  http.post(`/ai/simulator/${id}/scenario`, { scenario })
