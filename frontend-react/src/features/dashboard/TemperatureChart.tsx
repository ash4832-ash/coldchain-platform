/**
 * [온도 차트] Recharts 라인 차트. Python /ai/telemetry 응답(TelemetryResponse)을 그린다.
 *
 * ■ 그려지는 것
 *    파란 실선   측정 온도            회색 점선  이동평균(Rolling Mean, 노이즈 제거한 추세)
 *    빨간 점선   임계치 기준선(-70℃)   초록 점선  목표 온도 기준선(-80℃)
 *    빨간 점     이상 감지 지점(z-score 급상승 또는 임계치 초과) — anomalyTemp 는 이상일 때만 값이 있고 아니면 null
 */
import { CartesianGrid, Legend, Line, LineChart, ReferenceLine, ResponsiveContainer, Tooltip, XAxis, YAxis } from 'recharts'
import { fmtClock } from '../../shared/lib/format'
import type { TelemetryResponse } from '../../shared/api/types'

export function TemperatureChart({ data }: { data: TelemetryResponse }) {
  // x 축 라벨(t)과 "이상 지점만 값이 있는" 보조 필드(anomalyTemp)를 추가해 차트용 데이터로 변환.
  const points = data.points.map((p) => ({ ...p, t: fmtClock(p.recorded_at), anomalyTemp: p.anomaly ? p.temperature_c : null }))
  const temps = points.map((p) => p.temperature_c)
  // Y 축 범위: 임계치/목표선과 실제 값이 모두 보이도록 최소·최대에 여유를 둔다.
  const max = Math.max(data.threshold + 2, ...temps)
  const min = Math.min(data.target - 3, ...temps)

  return (
    <ResponsiveContainer width="100%" height={320}>
      <LineChart data={points} margin={{ top: 10, right: 20, bottom: 0, left: 0 }}>
        <CartesianGrid strokeDasharray="3 3" stroke="#e5e7eb" />
        <XAxis dataKey="t" minTickGap={60} fontSize={12} />
        <YAxis domain={[Math.floor(min), Math.ceil(max)]} unit="℃" fontSize={12} width={55} />
        <Tooltip formatter={(v: number | string) => (typeof v === 'number' ? `${v.toFixed(2)}℃` : v)} />
        <Legend />
        <ReferenceLine y={data.threshold} stroke="#dc2626" strokeDasharray="6 4" label={{ value: `임계치 ${data.threshold}℃`, fill: '#dc2626', fontSize: 12, position: 'insideTopRight' }} />
        <ReferenceLine y={data.target} stroke="#16a34a" strokeDasharray="2 4" label={{ value: `목표 ${data.target}℃`, fill: '#16a34a', fontSize: 12, position: 'insideBottomRight' }} />
        <Line name="온도" dataKey="temperature_c" stroke="#2563eb" dot={false} strokeWidth={2} isAnimationActive={false} />
        <Line name="이동평균" dataKey="rolling_mean" stroke="#9ca3af" dot={false} strokeWidth={1.5} strokeDasharray="4 3" isAnimationActive={false} />
        <Line name="이상 감지" dataKey="anomalyTemp" stroke="transparent" dot={{ r: 3, fill: '#dc2626', stroke: '#dc2626' }} activeDot={false} isAnimationActive={false} legendType="circle" />
      </LineChart>
    </ResponsiveContainer>
  )
}
