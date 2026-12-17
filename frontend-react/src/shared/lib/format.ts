/**
 * 화면 표시용 포맷 함수 모음: 날짜/시간(한국 로케일, 24시간제), 차트 축용 시각, 온도(소수 1자리 + ℃). 값이 없으면 "-" 를 돌려준다.
 */
export const fmtTime = (iso?: string | null) =>
  iso ? new Date(iso).toLocaleString('ko-KR', { hour12: false, month: '2-digit', day: '2-digit', hour: '2-digit', minute: '2-digit', second: '2-digit' }) : '-'

export const fmtClock = (iso: string) =>
  new Date(iso).toLocaleTimeString('ko-KR', { hour12: false, hour: '2-digit', minute: '2-digit', second: '2-digit' })

export const fmtTemp = (v?: number | null) => (v == null ? '-' : `${v.toFixed(1)}℃`)
