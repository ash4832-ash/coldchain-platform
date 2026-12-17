/**
 * [시료 API] Java 시료/냉동고 API 호출 함수 모음. 사용처: SamplesPage, CheckInModal, SlotActionModal, SlotPicker, RackMap
 *   fetchFreezers/fetchSlots  냉동고 목록, 슬롯 맵      fetchSamples  상태/검색어 필터 조회 (검색어는 URL 인코딩)
 *   checkIn/checkOut/discard/moveSample/returnSample   시료 상태 변경(= 서버가 감사 로그를 함께 기록)
 */
import { http } from '../../shared/api/http'
import type { FreezerSummary, Sample, SlotView } from '../../shared/api/types'

export const fetchFreezers = () => http.get<FreezerSummary[]>('/api/freezers')
export const fetchSlots = (freezerId: number) => http.get<SlotView[]>(`/api/freezers/${freezerId}/slots`)
export const fetchSamples = (status: string, q: string) =>
  http.get<Sample[]>(`/api/samples?status=${encodeURIComponent(status)}&q=${encodeURIComponent(q)}`)

export interface CheckInBody { name: string; cellLine: string; passage: number; notes: string; slotId: number }
export const checkIn = (b: CheckInBody) => http.post<Sample>('/api/samples', b)
export const checkOut = (id: number, reason: string) => http.post<Sample>(`/api/samples/${id}/check-out`, { reason })
export const discard = (id: number, reason: string) => http.post<Sample>(`/api/samples/${id}/discard`, { reason })
export const moveSample = (id: number, slotId: number, reason: string) =>
  http.post<Sample>(`/api/samples/${id}/move`, { slotId, reason })
export const returnSample = (id: number, slotId: number, reason: string) =>
  http.post<Sample>(`/api/samples/${id}/return`, { slotId, reason })
