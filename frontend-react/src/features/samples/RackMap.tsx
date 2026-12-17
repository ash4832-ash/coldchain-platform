/**
 * [랙 맵] 냉동고 내부를 칸 단위로 시각화. 랙(5) × 선반(4) × 위치(10) = 200칸을 그리드로 표시한다.
 *
 *   □ 빈 칸 클릭 → onPickEmpty(slotId)   (부모가 그 슬롯이 미리 선택된 입고 모달을 연다)
 *   ■ 찬 칸 클릭 → onPickSample(sampleId) (부모가 목록 탭으로 이동해 해당 시료를 보여준다)
 *   데이터: /api/freezers/{id}/slots 한 번 호출로 슬롯 + 보관 시료 정보를 모두 받아 랙별로 묶는다.
 */
import { useState } from 'react'
import { useQuery } from '@tanstack/react-query'
import { fetchFreezers, fetchSlots } from './api'
import type { SlotView } from '../../shared/api/types'

interface Props {
  onPickEmpty: (slotId: number) => void
  onPickSample: (sampleId: number) => void
}

/** 냉동고 랙 맵: 랙 > 선반(행) × 위치(열). 빈 칸 클릭 → 입고, 채워진 칸 클릭 → 시료 선택 */
export function RackMap({ onPickEmpty, onPickSample }: Props) {
  const freezers = useQuery({ queryKey: ['freezers'], queryFn: fetchFreezers })
  const [freezerId, setFreezerId] = useState<number | null>(null)
  const fid = freezerId ?? freezers.data?.[0]?.id ?? null
  const slots = useQuery({ queryKey: ['slots', fid], queryFn: () => fetchSlots(fid!), enabled: fid != null })

  // 슬롯 목록을 랙 번호별로 묶는다: Map<랙번호, 슬롯[]> (한 랙이 하나의 그리드가 된다)
  const racks = new Map<number, SlotView[]>()
  ;(slots.data ?? []).forEach((s) => racks.set(s.rackNo, [...(racks.get(s.rackNo) ?? []), s]))

  return (
    <div>
      <div className="row gap" style={{ marginBottom: 12 }}>
        <select value={fid ?? ''} onChange={(e) => setFreezerId(Number(e.target.value))}>
          {(freezers.data ?? []).map((f) => <option key={f.id} value={f.id}>{f.code} - {f.name}</option>)}
        </select>
        <span className="muted small">□ 빈 칸(클릭하여 입고) · ■ 시료 보관(클릭하여 조회)</span>
      </div>
      <div className="racks">
        {[...racks.entries()].map(([rackNo, list]) => (
          <div key={rackNo} className="rack">
            <div className="small"><strong>랙 {rackNo}</strong></div>
            <div className="rack-grid">
              {list.map((s) => (
                <button key={s.slotId} className={`cell ${s.sampleId ? 'full' : ''}`}
                        title={s.sampleId ? `${s.sampleCode} · ${s.sampleName}` : `선반 ${s.shelfNo}-${s.positionNo} (비어있음)`}
                        onClick={() => (s.sampleId ? onPickSample(s.sampleId) : onPickEmpty(s.slotId))} />
              ))}
            </div>
          </div>
        ))}
      </div>
    </div>
  )
}
