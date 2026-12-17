/**
 * [냉동고 카드] 한 대의 현재 상태를 요약해 보여준다. 대시보드가 냉동고마다 1개씩 그린다.
 *   입력(props): freezer(Java: 기본정보/점유율) + live(Python: 실시간 온도/탐지) + selected(선택 여부) + onSelect(클릭 콜백)
 *   심각도(NORMAL/WARNING/CRITICAL)에 따라 카드 색이 바뀌고 CRITICAL 은 깜빡인다(CSS animation).
 */
import { Badge } from '../../shared/ui/Badge'
import { fmtTemp } from '../../shared/lib/format'
import type { FreezerSummary, LiveStatus } from '../../shared/api/types'

// 시뮬레이션 시나리오 코드 → 한글 라벨
const SCENARIO_LABEL: Record<string, string> = {
  NORMAL: '정상 운전', DOOR_OPEN: '문 열림', REFRIGERANT_LEAK: '냉매 누설', COMPRESSOR_FAILURE: '컴프레서 고장',
}

interface Props {
  freezer: FreezerSummary
  live?: LiveStatus
  selected: boolean
  onSelect: () => void
}

export function FreezerCard({ freezer, live, selected, onSelect }: Props) {
  const severity = live?.severity ?? 'NORMAL'
  // 슬롯 점유율(%) = 보관 중 칸 수 / 전체 칸 수
  const pct = Math.round((freezer.occupiedSlots / freezer.totalSlots) * 100)
  return (
    <div className={`card freezer ${severity.toLowerCase()} ${selected ? 'selected' : ''}`} onClick={onSelect}>
      <div className="row between">
        <strong>{freezer.code}</strong>
        <Badge value={severity} />
      </div>
      <div className="muted small">{freezer.name} · {freezer.location}</div>
      <div className="temp">{fmtTemp(live?.temperature_c)}</div>
      <div className="small muted">
        목표 {freezer.targetTempC}℃ · 임계치 {freezer.alarmThresholdC}℃
        {live?.door_open && <span className="tag">🚪 문 열림</span>}
      </div>
      {live?.findings && live.findings.length > 0 && (
        <ul className="findings">{live.findings.map((f) => <li key={f}>{f}</li>)}</ul>
      )}
      <div className="small muted" style={{ marginTop: 8 }}>
        컴프레서 {live?.compressor_current_a?.toFixed(1) ?? '-'}A · 기울기 {live?.slope_c_per_min.toFixed(2) ?? '-'}℃/분
        {live?.eta_minutes != null && ` · 임계치까지 ${live.eta_minutes.toFixed(0)}분`}
      </div>
      <div className="bar"><div style={{ width: `${pct}%` }} /></div>
      <div className="row between small muted">
        <span>보관 {freezer.occupiedSlots}/{freezer.totalSlots} ({pct}%)</span>
        <span>활성 알람 {freezer.activeAlarms}건</span>
      </div>
      <div className="small muted">시뮬레이션: {SCENARIO_LABEL[live?.scenario ?? 'NORMAL']}</div>
    </div>
  )
}
