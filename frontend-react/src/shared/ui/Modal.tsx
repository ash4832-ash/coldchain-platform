/**
 * [공용 UI] 모달(팝업) 껍데기. 배경 클릭 또는 ✕ 로 닫힌다.
 *   - 배경(backdrop) 클릭 → onClose.  안쪽 박스는 e.stopPropagation() 으로 클릭이 배경까지 올라가 닫히는 것을 막는다.
 *   - children 으로 내용을 받는 '합성(composition)' 패턴: 입고/이동/사유 입력 모달이 모두 이 컴포넌트를 감싼다.
 */
import type { ReactNode } from 'react'

export function Modal({ title, onClose, children }: { title: string; onClose: () => void; children: ReactNode }) {
  return (
    <div className="modal-backdrop" onClick={onClose}>
      <div className="modal" onClick={(e) => e.stopPropagation()}>
        <div className="modal-head">
          <h3>{title}</h3>
          <button className="btn ghost" onClick={onClose}>✕</button>
        </div>
        {children}
      </div>
    </div>
  )
}
