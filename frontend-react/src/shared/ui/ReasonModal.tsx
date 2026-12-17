/**
 * [공용 UI] 사유/코멘트 입력 모달. 출고 사유, 폐기 사유, 알람 확인 코멘트, 조치 내용에 공통으로 사용.
 *
 * ■ 동작 흐름
 *   제출 클릭 → (required 인데 비었으면 오류 표시) → onSubmit(텍스트) 호출(서버 요청)
 *     성공 → onClose() 로 닫힘 / 실패 → 서버 오류 메시지를 모달 안에 표시하고 다시 시도 가능
 * ■ props: required(필수 입력 여부), danger(폐기처럼 위험한 동작의 빨간 버튼), busy 상태로 중복 클릭 방지
 */
import { useState } from 'react'
import { Modal } from './Modal'

interface Props {
  title: string
  label: string
  required?: boolean
  submitText: string
  danger?: boolean
  onSubmit: (text: string) => Promise<unknown>
  onClose: () => void
}

/** 사유/코멘트 입력 공용 모달 */
export function ReasonModal({ title, label, required, submitText, danger, onSubmit, onClose }: Props) {
  const [text, setText] = useState('')
  const [error, setError] = useState<string | null>(null)
  const [busy, setBusy] = useState(false)

  // 제출 처리: 입력 검증 → 서버 호출 → 성공 시 닫기, 실패 시 오류 표시(busy 를 풀어 재시도 가능).
  const submit = async () => {
    if (required && !text.trim()) return setError(`${label}을(를) 입력해 주세요.`)
    setBusy(true)
    try {
      await onSubmit(text.trim())
      onClose()
    } catch (e) {
      setError((e as Error).message)
      setBusy(false)
    }
  }

  return (
    <Modal title={title} onClose={onClose}>
      <label className="field">
        <span>{label}{required && ' *'}</span>
        <textarea rows={3} value={text} onChange={(e) => setText(e.target.value)} autoFocus />
      </label>
      {error && <p className="error">{error}</p>}
      <div className="modal-actions">
        <button className="btn ghost" onClick={onClose}>취소</button>
        <button className={`btn ${danger ? 'danger' : 'primary'}`} disabled={busy} onClick={submit}>{submitText}</button>
      </div>
    </Modal>
  )
}
