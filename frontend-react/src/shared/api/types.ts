/**
 * [API 응답 타입 정의] 서버(Java/Python)가 돌려주는 JSON 의 모양을 TypeScript 인터페이스로 선언.
 *   - Java 응답(camelCase): AppUser, FreezerSummary, SlotView, Sample, Alarm, AuditEntry
 *   - Python 응답(snake_case): LiveStatus, TelemetryPoint, TelemetryResponse  ← 필드 이름 규칙이 다른 점에 주의
 * 서버 응답 형식이 바뀌면 여기를 먼저 수정하면 컴파일러가 영향 받는 화면을 모두 알려준다.
 */
export interface AppUser { id: number; username: string; displayName: string; role: string; email: string | null }

export interface FreezerSummary {
  id: number; code: string; name: string; location: string; targetTempC: number; alarmThresholdC: number
  ownerUserId: number; ownerName: string; totalSlots: number; occupiedSlots: number; activeAlarms: number
}
export interface SlotView {
  slotId: number; rackNo: number; shelfNo: number; positionNo: number
  sampleId: number | null; sampleCode: string | null; sampleName: string | null; cellLine: string | null
}
export interface Sample {
  id: number; sampleCode: string; name: string; cellLine: string; passage: number
  status: 'STORED' | 'CHECKED_OUT' | 'DISCARDED'; slotId: number | null; notes: string | null; createdAt: string
  freezerCode: string | null; rackNo: number | null; shelfNo: number | null; positionNo: number | null
}
export interface Alarm {
  id: number; freezerId: number; freezerCode: string; type: string; severity: 'WARNING' | 'CRITICAL'; message: string
  temperatureC: number | null; status: 'OPEN' | 'ESCALATED' | 'ACKNOWLEDGED' | 'RESOLVED'; escalationLevel: number
  assigneeId: number | null; assigneeName: string | null; detectedAt: string; lastEscalatedAt: string
  acknowledgedAt: string | null; acknowledgedByName: string | null; recoveredAt: string | null
  resolvedAt: string | null; comment: string | null
}
export interface AuditEntry {
  id: number; occurredAt: string; actorId: number; actorName: string; action: string
  entityType: string; entityId: string | null; detail: Record<string, unknown>; hash: string
}
export interface LiveStatus {
  freezer_id: number; code: string; temperature_c: number | null; door_open: boolean
  compressor_current_a: number | null; severity: 'NORMAL' | 'WARNING' | 'CRITICAL'; scenario: string
  z_score: number; slope_c_per_min: number; eta_minutes: number | null; findings: string[] | null
}
export interface TelemetryPoint {
  recorded_at: string; temperature_c: number; door_open: boolean; compressor_current_a: number | null
  rolling_mean: number | null; z_score: number | null; anomaly: boolean
}
export interface TelemetryResponse { freezerId: number; target: number; threshold: number; points: TelemetryPoint[] }
