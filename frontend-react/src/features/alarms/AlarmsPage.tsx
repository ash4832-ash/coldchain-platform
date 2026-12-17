/**
 * [알람 센터 화면] 미해결/전체/해결 알람 목록과 [확인]·[조치 완료] 처리.
 *
 * ■ 업무 흐름 (서버 AlarmService 와 대응)
 *    Python 이상 감지 → Java 알람 생성(OPEN) → 60초 내 미확인이면 팀장→책임자로 자동 격상(ESCALATED)
 *    → [확인] → ACKNOWLEDGED → [조치 완료](내용 필수) → RESOLVED
 *    센서가 정상 복귀해도 "확인 필요" 문구가 남고, 사람이 확인해야 종료된다.
 * ■ 5초마다 자동 갱신(refetchInterval) → 격상/복구가 화면에 거의 실시간으로 반영된다.
 * ■ 확인/조치 클릭 → 공용 ReasonModal 로 코멘트를 받고 → useMutation 이 서버 호출 → 성공 시 알람 캐시 무효화
 */
import { useState } from 'react'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { Badge } from '../../shared/ui/Badge'
import { ReasonModal } from '../../shared/ui/ReasonModal'
import { fmtTime, fmtTemp } from '../../shared/lib/format'
import type { Alarm } from '../../shared/api/types'
import { acknowledge, fetchAlarms, resolve } from './api'

// 알람 유형 코드(서버/Python AnomalyType) → 한글 라벨
const TYPE_LABEL: Record<string, string> = {
  THRESHOLD_EXCEEDED: '임계치 초과', COMPRESSOR_FAILURE: '컴프레서 이상', PRECURSOR_DRIFT: '고장 전조(드리프트)',
  SUDDEN_RISE: '급격한 상승', DOOR_OPEN_LONG: '문 장시간 열림',
}
// 에스컬레이션 단계(0/1/2) → 담당 직급 라벨
const LEVEL_LABEL = ['담당자', '팀장', '책임자']

export function AlarmsPage() {
  const qc = useQueryClient()
  const [filter, setFilter] = useState('ACTIVE')
  // 현재 열려 있는 모달: 어떤 동작(확인/조치)을 어떤 알람에 대해 하는지. null 이면 모달 없음.
  const [dialog, setDialog] = useState<{ kind: 'ack' | 'resolve'; alarm: Alarm } | null>(null)
  const alarms = useQuery({ queryKey: ['alarms', filter], queryFn: () => fetchAlarms(filter), refetchInterval: 5000 })
  // 처리 후 모든 알람 목록 캐시를 무효화 → 최신 상태로 다시 조회
  const refresh = () => qc.invalidateQueries({ queryKey: ['alarms'] })
  const ack = useMutation({ mutationFn: ({ id, c }: { id: number; c: string }) => acknowledge(id, c), onSuccess: refresh })
  const res = useMutation({ mutationFn: ({ id, c }: { id: number; c: string }) => resolve(id, c), onSuccess: refresh })

  return (
    <div>
      <div className="row between wrap">
        <h2>알람 센터</h2>
        <select value={filter} onChange={(e) => setFilter(e.target.value)}>
          <option value="ACTIVE">미해결</option>
          <option value="ALL">전체(이력 포함)</option>
          <option value="RESOLVED">해결됨</option>
        </select>
      </div>
      <p className="muted small">
        미확인 알람은 일정 시간(기본 60초) 안에 확인되지 않으면 담당자 → 팀장 → 책임자 순으로 자동 격상됩니다.
        센서가 정상 복귀해도 사람이 확인해야 종료됩니다.
      </p>
      <section className="card">
        <div className="table-wrap">
          <table>
            <thead>
              <tr><th>발생</th><th>냉동고</th><th>심각도</th><th>유형</th><th>내용</th><th>온도</th><th>상태</th><th>현재 담당</th><th></th></tr>
            </thead>
            <tbody>
              {(alarms.data ?? []).map((a) => (
                <tr key={a.id} className={a.severity === 'CRITICAL' && a.status !== 'RESOLVED' ? 'row-critical' : ''}>
                  <td>{fmtTime(a.detectedAt)}</td>
                  <td>{a.freezerCode}</td>
                  <td><Badge value={a.severity} /></td>
                  <td>{TYPE_LABEL[a.type] ?? a.type}</td>
                  <td>
                    {a.message}
                    {a.recoveredAt && a.status !== 'RESOLVED' && <div className="muted small">✔ 센서 정상 복귀됨 ({fmtTime(a.recoveredAt)}) · 확인 필요</div>}
                    {a.comment && <div className="muted small">💬 {a.comment}</div>}
                  </td>
                  <td>{fmtTemp(a.temperatureC)}</td>
                  <td>
                    <Badge value={a.status} />
                    {a.escalationLevel > 0 && <div className="small muted">격상 {a.escalationLevel}단계</div>}
                  </td>
                  <td>
                    {a.assigneeName ?? '-'}
                    <div className="small muted">{LEVEL_LABEL[a.escalationLevel]}</div>
                    {a.acknowledgedByName && <div className="small muted">확인: {a.acknowledgedByName}</div>}
                  </td>
                  <td className="actions">
                    {(a.status === 'OPEN' || a.status === 'ESCALATED') &&
                      <button className="btn sm primary" onClick={() => setDialog({ kind: 'ack', alarm: a })}>확인</button>}
                    {a.status !== 'RESOLVED' &&
                      <button className="btn sm" onClick={() => setDialog({ kind: 'resolve', alarm: a })}>조치 완료</button>}
                  </td>
                </tr>
              ))}
              {alarms.data?.length === 0 && <tr><td colSpan={9} className="muted center">알람이 없습니다.</td></tr>}
            </tbody>
          </table>
        </div>
      </section>

      {dialog?.kind === 'ack' && (
        <ReasonModal title={`알람 확인 - ${dialog.alarm.freezerCode}`} label="확인 코멘트" submitText="확인 처리"
          onSubmit={(c) => ack.mutateAsync({ id: dialog.alarm.id, c })} onClose={() => setDialog(null)} />
      )}
      {dialog?.kind === 'resolve' && (
        <ReasonModal title={`조치 완료 - ${dialog.alarm.freezerCode}`} label="조치 내용" required submitText="조치 완료"
          onSubmit={(c) => res.mutateAsync({ id: dialog.alarm.id, c })} onClose={() => setDialog(null)} />
      )}
    </div>
  )
}
