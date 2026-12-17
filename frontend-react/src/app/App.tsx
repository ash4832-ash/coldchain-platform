/**
 * [앱 껍데기] 상단 바(메뉴 + 작업자 선택) + 라우트(주소별 화면).
 *
 * ■ 화면 구성 (features/ 폴더별로 1개 화면)
 *    /dashboard  DashboardPage  냉동고 실시간 모니터링 + 온도 차트 (Python API + Java API)
 *    /samples    SamplesPage    시료 목록·랙 맵·입고/출고/이동/폐기 (Java API)
 *    /alarms     AlarmsPage     알람 확인/조치 (Java API)
 *    /audit      AuditPage      감사 로그·무결성 검증 (Java API)
 *
 * ■ 이 컴포넌트가 직접 하는 일
 *    - 사용자 목록(/api/users)을 읽어 작업자 드롭다운을 만든다
 *    - 미해결 알람(5초마다 갱신)을 읽어 메뉴의 "알람" 옆 빨간/주황 숫자 배지를 표시한다
 */
import { NavLink, Navigate, Route, Routes } from 'react-router-dom'
import { useQuery } from '@tanstack/react-query'
import { http } from '../shared/api/http'
import { useActor } from './ActorContext'
import { DashboardPage } from '../features/dashboard/DashboardPage'
import { SamplesPage } from '../features/samples/SamplesPage'
import { AlarmsPage } from '../features/alarms/AlarmsPage'
import { AuditPage } from '../features/audit/AuditPage'
import type { Alarm, AppUser } from '../shared/api/types'

export function App() {
  // 전역 작업자 상태. 드롭다운에서 바꾸면 이후 모든 요청의 작업자가 바뀐다.
  const { actorId, setActor } = useActor()
  // useQuery({ queryKey, queryFn }): 서버 데이터 조회. queryKey 는 캐시 이름표(같은 키는 캐시를 공유하고, 키가 바뀌면 다시 조회).
  const users = useQuery({ queryKey: ['users'], queryFn: () => http.get<AppUser[]>('/api/users') })
  // refetchInterval: 5000 → 5초마다 자동 재조회(폴링). 알람 화면과 같은 queryKey 를 써서 캐시를 공유한다.
  const active = useQuery({
    queryKey: ['alarms', 'ACTIVE'],
    queryFn: () => http.get<Alarm[]>('/api/alarms?filter=ACTIVE'),
    refetchInterval: 5000,
  })
  // 위험(CRITICAL) 알람이 하나라도 있으면 배지를 빨간색, 아니면 주황색으로 표시하기 위한 계산.
  const critical = (active.data ?? []).filter((a) => a.severity === 'CRITICAL').length
  const total = active.data?.length ?? 0

  return (
    <div className="layout">
      <header className="topbar">
        <h1>❄ ColdChain</h1>
        <nav>
          <NavLink to="/dashboard">대시보드</NavLink>
          <NavLink to="/samples">시료 관리</NavLink>
          <NavLink to="/alarms">
            알람 {total > 0 && <span className={`pill ${critical ? 'red' : 'amber'}`}>{total}</span>}
          </NavLink>
          <NavLink to="/audit">감사 로그</NavLink>
        </nav>
        <div className="actor">
          <span>작업자</span>
          <select value={actorId} onChange={(e) => setActor(Number(e.target.value))}>
            {(users.data ?? []).map((u) => (
              <option key={u.id} value={u.id}>{u.displayName} ({u.role})</option>
            ))}
          </select>
        </div>
      </header>
      <main>
        <Routes>
          <Route path="/" element={<Navigate to="/dashboard" replace />} />
          <Route path="/dashboard" element={<DashboardPage />} />
          <Route path="/samples" element={<SamplesPage />} />
          <Route path="/alarms" element={<AlarmsPage />} />
          <Route path="/audit" element={<AuditPage />} />
        </Routes>
      </main>
    </div>
  )
}
