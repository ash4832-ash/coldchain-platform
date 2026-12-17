/**
 * 알람 API 함수 모음 (Java): 목록 조회(필터), 확인(acknowledge), 조치 완료(resolve). 사용처: AlarmsPage
 */
import { http } from '../../shared/api/http'
import type { Alarm } from '../../shared/api/types'

export const fetchAlarms = (filter: string) => http.get<Alarm[]>(`/api/alarms?filter=${filter}`)
export const acknowledge = (id: number, comment: string) => http.post<Alarm>(`/api/alarms/${id}/acknowledge`, { comment })
export const resolve = (id: number, comment: string) => http.post<Alarm>(`/api/alarms/${id}/resolve`, { comment })
