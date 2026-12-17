/**
 * [이동/재입고 모달] 새 보관 슬롯을 골라 서버에 요청한다. kind 로 두 동작을 하나의 컴포넌트가 처리한다.
 *    kind = 'move'   보관 중인 시료의 위치 변경 (POST /move)
 *    kind = 'return' 출고된 시료를 다시 보관 (POST /return)
 */
import { useState } from 'react'
import { useMutation, useQueryClient } from '@tanstack/react-query'
import { Modal } from '../../shared/ui/Modal'
import { SlotPicker } from './SlotPicker'
import { moveSample, returnSample } from './api'

/** 이동(보관중) / 재입고(출고) 시 새 슬롯 선택 */
export function SlotActionModal({ kind, sampleId, onClose }: { kind: 'move' | 'return'; sampleId: number; onClose: () => void }) {
  const qc = useQueryClient()
  const [slotId, setSlotId] = useState<number | null>(null)
  const [reason, setReason] = useState('')
  const m = useMutation({
    // kind 에 따라 호출할 API 함수를 고른다(같은 인자 형태이므로 함수 자체를 선택).
    mutationFn: () => (kind === 'move' ? moveSample : returnSample)(sampleId, slotId!, reason),
    onSuccess: () => {
      qc.invalidateQueries({ queryKey: ['samples'] })
      qc.invalidateQueries({ queryKey: ['slots'] })
      qc.invalidateQueries({ queryKey: ['freezers'] })
      onClose()
    },
  })
  return (
    <Modal title={kind === 'move' ? '시료 이동' : '시료 재입고'} onClose={onClose}>
      <div className="field"><span>새 보관 위치 *</span><SlotPicker value={slotId} onChange={setSlotId} /></div>
      <label className="field"><span>사유</span><input value={reason} onChange={(e) => setReason(e.target.value)} /></label>
      {m.isError && <p className="error">{(m.error as Error).message}</p>}
      <div className="modal-actions">
        <button className="btn ghost" onClick={onClose}>취소</button>
        <button className="btn primary" disabled={slotId == null || m.isPending} onClick={() => m.mutate()}>확인</button>
      </div>
    </Modal>
  )
}
