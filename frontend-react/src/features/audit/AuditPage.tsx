/**
 * [감사 로그 화면] 시료/알람에 대한 모든 행위 기록(누가·언제·무엇을·어떤 값으로)을 보여준다.
 *   - "무결성 검증" 버튼 → GET /api/audit/verify → DB 의 SHA-256 해시 체인이 끊기지 않았는지 확인
 *   - 해시 앞 10자리를 표시: 각 행의 해시는 이전 행의 해시를 포함해 계산되므로, 한 줄이라도 변조되면 이후 전체가 어긋난다.
 *   - seed 필드는 초기 데이터 표시용이라 상세 목록에서 숨긴다.
 */
import { useState } from 'react'
import { useMutation, useQuery } from '@tanstack/react-query'
import { http } from '../../shared/api/http'
import { fmtTime } from '../../shared/lib/format'
import type { AuditEntry } from '../../shared/api/types'

// 감사 로그 action 코드 → 한글 라벨 (서버 SampleService/AlarmService 가 기록하는 값들)
const ACTION_LABEL: Record<string, string> = {
  SAMPLE_CHECK_IN: '시료 입고', SAMPLE_CHECK_OUT: '시료 출고', SAMPLE_RETURN: '시료 재입고',
  SAMPLE_MOVE: '시료 이동', SAMPLE_DISCARD: '시료 폐기', ALARM_RAISED: '알람 발생',
  ALARM_ESCALATED: '알람 격상', ALARM_ACKNOWLEDGED: '알람 확인', ALARM_RESOLVED: '알람 해결', ALARM_RECOVERED: '센서 복귀',
}

export function AuditPage() {
  const [entityType, setEntityType] = useState('')
  const logs = useQuery({
    queryKey: ['audit', entityType],
    queryFn: () => http.get<AuditEntry[]>(`/api/audit?limit=150&entityType=${entityType}`),
    refetchInterval: 10000,
  })
  // 조회(GET)지만 "버튼을 눌렀을 때만 실행" 하고 싶어서 useQuery 대신 useMutation 을 사용.
  const verify = useMutation({ mutationFn: () => http.get<{ valid: boolean }>('/api/audit/verify') })

  return (
    <div>
      <div className="row between wrap">
        <h2>감사 로그 (Audit Trail)</h2>
        <div className="row gap">
          <select value={entityType} onChange={(e) => setEntityType(e.target.value)}>
            <option value="">전체</option>
            <option value="SAMPLE">시료</option>
            <option value="ALARM">알람</option>
          </select>
          <button className="btn" onClick={() => verify.mutate()} disabled={verify.isPending}>🔒 무결성 검증</button>
        </div>
      </div>
      {verify.data && (
        <p className={verify.data.valid ? 'ok' : 'error'}>
          {verify.data.valid ? '✔ 해시 체인 검증 통과: 감사 로그가 변조되지 않았습니다.' : '✖ 해시 체인 불일치: 감사 로그 변조가 의심됩니다!'}
        </p>
      )}
      <p className="muted small">수정·삭제가 DB 트리거로 차단되며, 각 행은 이전 행의 해시를 포함한 SHA-256 체인으로 연결됩니다.</p>
      <section className="card">
        <div className="table-wrap">
          <table>
            <thead><tr><th>#</th><th>일시</th><th>수행자</th><th>행위</th><th>대상</th><th>상세</th><th>해시</th></tr></thead>
            <tbody>
              {(logs.data ?? []).map((l) => (
                <tr key={l.id}>
                  <td>{l.id}</td>
                  <td>{fmtTime(l.occurredAt)}</td>
                  <td>{l.actorName}</td>
                  <td>{ACTION_LABEL[l.action] ?? l.action}</td>
                  <td>{l.entityType} #{l.entityId}</td>
                  <td className="detail">{Object.entries(l.detail).filter(([k]) => k !== 'seed').map(([k, v]) => `${k}: ${String(v)}`).join(' · ')}</td>
                  <td className="mono small">{l.hash.slice(0, 10)}…</td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      </section>
    </div>
  )
}
