/**
 * [슬롯 선택기] 냉동고 → 랙 → 빈 슬롯 3단 드롭다운. 선택 결과를 slotId 로 부모에게 전달(onChange).
 *   - 부모가 값을 소유하는 "제어 컴포넌트(controlled component)": value 를 받고 onChange 로 올려준다.
 *   - 사용처: CheckInModal(입고), SlotActionModal(이동/재입고)
 *   - 냉동고나 랙을 바꾸면 이전 슬롯 선택이 의미가 없어지므로 useEffect 로 선택을 초기화(null)한다.
 */
import { useEffect, useState } from 'react'
import { useQuery } from '@tanstack/react-query'
import { fetchFreezers, fetchSlots } from './api'

/** 냉동고 → 랙 → 빈 슬롯 선택 (선택 결과를 slotId 로 올려준다) */
export function SlotPicker({ value, onChange }: { value: number | null; onChange: (slotId: number | null) => void }) {
  const freezers = useQuery({ queryKey: ['freezers'], queryFn: fetchFreezers })
  const [freezerId, setFreezerId] = useState<number | null>(null)
  const [rack, setRack] = useState(1)
  // 사용자가 고른 냉동고 ?? 목록의 첫 번째
  const fid = freezerId ?? freezers.data?.[0]?.id ?? null
  const slots = useQuery({ queryKey: ['slots', fid], queryFn: () => fetchSlots(fid!), enabled: fid != null })

  // 냉동고/랙이 바뀌면 이전에 고른 슬롯을 취소한다. (eslint 경고 억제 주석은 onChange 를 의존성에 넣지 않으려는 의도)
  useEffect(() => { onChange(null) }, [fid, rack]) // eslint-disable-line react-hooks/exhaustive-deps

  // 선택한 랙에서 "비어 있는(sampleId 없음)" 슬롯만 후보로 표시
  const empty = (slots.data ?? []).filter((s) => s.rackNo === rack && s.sampleId == null)
  const racks = Array.from(new Set((slots.data ?? []).map((s) => s.rackNo)))

  return (
    <div className="row gap wrap">
      <select value={fid ?? ''} onChange={(e) => setFreezerId(Number(e.target.value))}>
        {(freezers.data ?? []).map((f) => <option key={f.id} value={f.id}>{f.code}</option>)}
      </select>
      <select value={rack} onChange={(e) => setRack(Number(e.target.value))}>
        {racks.map((r) => <option key={r} value={r}>랙 {r}</option>)}
      </select>
      <select value={value ?? ''} onChange={(e) => onChange(e.target.value ? Number(e.target.value) : null)}>
        <option value="">빈 슬롯 선택 ({empty.length}칸)</option>
        {empty.map((s) => <option key={s.slotId} value={s.slotId}>선반 {s.shelfNo} - 위치 {s.positionNo}</option>)}
      </select>
    </div>
  )
}
