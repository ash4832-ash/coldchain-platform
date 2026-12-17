/**
 * [신규 시료 입고 모달] 시료명/세포주/Passage/비고 + 보관 위치를 입력받아 POST /api/samples 호출.
 *
 *   - presetSlotId 가 있으면(랙 맵의 빈 칸을 클릭해서 열린 경우) 위치 선택기를 숨기고 그 슬롯으로 고정
 *   - 성공하면 시료 목록/슬롯 맵/냉동고 요약 캐시를 모두 무효화 → 어느 화면이든 최신 점유 상태로 갱신
 *   - 같은 슬롯에 동시에 입고하면 서버가 409(이미 사용 중)를 돌려주며 그 메시지가 모달에 표시된다.
 */
import { useState } from 'react'
import { useMutation, useQueryClient } from '@tanstack/react-query'
import { Modal } from '../../shared/ui/Modal'
import { SlotPicker } from './SlotPicker'
import { checkIn } from './api'

// 입고 시 선택 가능한 세포주 목록(데모용 고정값)
const CELL_LINES = ['HEK293', 'CHO-K1', 'HeLa', 'Jurkat', 'NIH3T3', 'Vero', 'A549', 'MCF-7']

export function CheckInModal({ onClose, presetSlotId }: { onClose: () => void; presetSlotId?: number }) {
  const qc = useQueryClient()
  const [name, setName] = useState('')
  const [cellLine, setCellLine] = useState(CELL_LINES[0])
  const [passage, setPassage] = useState(1)
  const [notes, setNotes] = useState('')
  const [slotId, setSlotId] = useState<number | null>(presetSlotId ?? null)

  const m = useMutation({
    mutationFn: () => checkIn({ name, cellLine, passage, notes, slotId: slotId! }),
    onSuccess: () => {
      qc.invalidateQueries({ queryKey: ['samples'] })
      qc.invalidateQueries({ queryKey: ['slots'] })
      qc.invalidateQueries({ queryKey: ['freezers'] })
      onClose()
    },
  })
  // 필수값(시료명, 슬롯) 이 채워져야 입고 버튼이 활성화된다.
  const valid = name.trim() && slotId != null

  return (
    <Modal title="신규 시료 입고" onClose={onClose}>
      <label className="field"><span>시료명 *</span><input value={name} onChange={(e) => setName(e.target.value)} autoFocus /></label>
      <div className="row gap">
        <label className="field grow"><span>세포주</span>
          <select value={cellLine} onChange={(e) => setCellLine(e.target.value)}>
            {CELL_LINES.map((c) => <option key={c}>{c}</option>)}
          </select>
        </label>
        <label className="field"><span>Passage</span>
          <input type="number" min={1} value={passage} onChange={(e) => setPassage(Number(e.target.value))} style={{ width: 80 }} />
        </label>
      </div>
      <label className="field"><span>비고</span><input value={notes} onChange={(e) => setNotes(e.target.value)} /></label>
      <div className="field"><span>보관 위치 *</span>
        {presetSlotId != null ? <div className="muted small">랙 맵에서 선택한 슬롯 (ID {presetSlotId})</div>
          : <SlotPicker value={slotId} onChange={setSlotId} />}
      </div>
      {m.isError && <p className="error">{(m.error as Error).message}</p>}
      <div className="modal-actions">
        <button className="btn ghost" onClick={onClose}>취소</button>
        <button className="btn primary" disabled={!valid || m.isPending} onClick={() => m.mutate()}>입고</button>
      </div>
    </Modal>
  )
}
