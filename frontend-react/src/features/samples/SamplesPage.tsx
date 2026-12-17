/**
 * [시료 관리 화면] 두 개의 탭 — 목록(검색/필터/작업 버튼) · 랙 맵(시각적 위치).
 *
 * ■ 컴포넌트 관계
 *    SamplesPage ─ 탭 ─▶ 목록 테이블(직접 렌더)  /  RackMap
 *                ─ 모달 ─▶ CheckInModal(입고) · ReasonModal(출고/폐기 사유) · SlotActionModal(이동/재입고)
 * ■ 상태 설계
 *    status/q       목록 필터 (바뀌면 queryKey 가 바뀌어 서버에서 다시 조회)
 *    dialog         지금 열린 모달 하나만 표현하는 "구별된 유니온(discriminated union)" → 동시에 두 모달이 열릴 수 없음
 * ■ 버튼 노출 규칙(서버 상태 전이와 동일)
 *    STORED       → 이동 / 출고 / 폐기       CHECKED_OUT → 재입고 / 폐기       DISCARDED → 없음
 * ■ 모든 변경 성공 후 refresh() 로 시료·슬롯·냉동고 요약 캐시를 무효화 → 화면 전체가 최신 상태로 맞춰진다.
 */
import { useState } from 'react'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { Badge } from '../../shared/ui/Badge'
import { ReasonModal } from '../../shared/ui/ReasonModal'
import { fmtTime } from '../../shared/lib/format'
import type { Sample } from '../../shared/api/types'
import { checkOut, discard, fetchSamples } from './api'
import { CheckInModal } from './CheckInModal'
import { RackMap } from './RackMap'
import { SlotActionModal } from './SlotActionModal'

// 현재 열려 있는 모달의 종류와 필요한 데이터를 하나의 타입으로 표현 (null = 모달 없음)
type Dialog =
  | { kind: 'checkin'; slotId?: number }
  | { kind: 'checkout' | 'discard'; sample: Sample }
  | { kind: 'move' | 'return'; sample: Sample }
  | null

export function SamplesPage() {
  const qc = useQueryClient()
  const [tab, setTab] = useState<'list' | 'rack'>('list')
  const [status, setStatus] = useState('STORED')
  const [q, setQ] = useState('')
  const [dialog, setDialog] = useState<Dialog>(null)

  const samples = useQuery({ queryKey: ['samples', status, q], queryFn: () => fetchSamples(status, q) })
  const refresh = () => {
    qc.invalidateQueries({ queryKey: ['samples'] })
    qc.invalidateQueries({ queryKey: ['slots'] })
    qc.invalidateQueries({ queryKey: ['freezers'] })
  }
  // 출고/폐기 같은 "변경 요청"을 실행하는 공용 mutation. 성공하면 캐시를 갱신(refresh).
  const run = useMutation({ mutationFn: async (fn: () => Promise<unknown>) => fn(), onSuccess: refresh })

  // 랙 맵에서 찬 칸을 클릭하면: 시료 코드를 찾아 검색어로 넣고 목록 탭으로 전환해 해당 시료를 바로 보여준다.
  const openFromRack = async (id: number) => {
    setQ(String(id)); // 랙 맵에서 시료 클릭 → 목록 탭에서 해당 시료 확인
    const all = await fetchSamples('ALL', '')
    const found = all.find((s) => s.id === id)
    if (found) { setQ(found.sampleCode); setStatus('STORED'); setTab('list') }
  }

  return (
    <div>
      <div className="row between wrap">
        <h2>시료 관리</h2>
        <button className="btn primary" onClick={() => setDialog({ kind: 'checkin' })}>＋ 신규 입고</button>
      </div>
      <div className="tabs">
        <button className={tab === 'list' ? 'active' : ''} onClick={() => setTab('list')}>목록</button>
        <button className={tab === 'rack' ? 'active' : ''} onClick={() => setTab('rack')}>랙 맵</button>
      </div>

      {tab === 'rack' && (
        <section className="card">
          <RackMap onPickEmpty={(slotId) => setDialog({ kind: 'checkin', slotId })} onPickSample={openFromRack} />
        </section>
      )}

      {tab === 'list' && (
        <section className="card">
          <div className="row gap wrap" style={{ marginBottom: 12 }}>
            <select value={status} onChange={(e) => setStatus(e.target.value)}>
              <option value="ALL">전체</option>
              <option value="STORED">보관중</option>
              <option value="CHECKED_OUT">출고</option>
              <option value="DISCARDED">폐기</option>
            </select>
            <input placeholder="시료코드 / 이름 / 세포주 검색" value={q} onChange={(e) => setQ(e.target.value)} style={{ width: 260 }} />
          </div>
          {run.isError && <p className="error">{(run.error as Error).message}</p>}
          <div className="table-wrap">
            <table>
              <thead>
                <tr><th>코드</th><th>시료명</th><th>세포주</th><th>P</th><th>상태</th><th>위치</th><th>입고일</th><th></th></tr>
              </thead>
              <tbody>
                {(samples.data ?? []).map((s) => (
                  <tr key={s.id}>
                    <td>{s.sampleCode}</td>
                    <td>{s.name}</td>
                    <td>{s.cellLine}</td>
                    <td>{s.passage}</td>
                    <td><Badge value={s.status} /></td>
                    <td>{s.freezerCode ? `${s.freezerCode} R${s.rackNo}-S${s.shelfNo}-P${s.positionNo}` : '-'}</td>
                    <td>{fmtTime(s.createdAt)}</td>
                    <td className="actions">
                      {s.status === 'STORED' && <>
                        <button className="btn sm" onClick={() => setDialog({ kind: 'move', sample: s })}>이동</button>
                        <button className="btn sm" onClick={() => setDialog({ kind: 'checkout', sample: s })}>출고</button>
                      </>}
                      {s.status === 'CHECKED_OUT' &&
                        <button className="btn sm" onClick={() => setDialog({ kind: 'return', sample: s })}>재입고</button>}
                      {s.status !== 'DISCARDED' &&
                        <button className="btn sm danger" onClick={() => setDialog({ kind: 'discard', sample: s })}>폐기</button>}
                    </td>
                  </tr>
                ))}
                {samples.data?.length === 0 && <tr><td colSpan={8} className="muted center">조건에 맞는 시료가 없습니다.</td></tr>}
              </tbody>
            </table>
          </div>
        </section>
      )}

      {dialog?.kind === 'checkin' && <CheckInModal presetSlotId={dialog.slotId} onClose={() => setDialog(null)} />}
      {dialog?.kind === 'checkout' && (
        <ReasonModal title={`출고 - ${dialog.sample.sampleCode}`} label="출고 사유" submitText="출고"
          onSubmit={(t) => run.mutateAsync(() => checkOut(dialog.sample.id, t))} onClose={() => setDialog(null)} />
      )}
      {dialog?.kind === 'discard' && (
        <ReasonModal title={`폐기 - ${dialog.sample.sampleCode}`} label="폐기 사유" required danger submitText="폐기"
          onSubmit={(t) => run.mutateAsync(() => discard(dialog.sample.id, t))} onClose={() => setDialog(null)} />
      )}
      {(dialog?.kind === 'move' || dialog?.kind === 'return') && (
        <SlotActionModal kind={dialog.kind} sampleId={dialog.sample.id} onClose={() => setDialog(null)} />
      )}
    </div>
  )
}
