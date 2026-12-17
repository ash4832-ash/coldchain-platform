/**
 * [대시보드 화면] 냉동고 카드 4개 + 선택한 냉동고의 온도 차트 + 장애 시나리오 주입 버튼.
 *
 * ■ 데이터 흐름 (모두 TanStack Query 의 자동 폴링)
 *    freezers  (10초)  Java   → 카드의 기본 정보/점유율/알람 수
 *    live      (3초)   Python → 카드의 실시간 온도/상태.  freezer_id 로 freezers 와 합쳐서(liveById Map) 카드에 전달
 *    telemetry (5초)   Python → 선택된 냉동고의 차트 데이터 (최근 N분)
 * ■ 컴포넌트 관계
 *    DashboardPage ─ 렌더 ─▶ FreezerCard (카드)  /  TemperatureChart (차트)
 * ■ 장애 주입 버튼: useMutation 으로 POST 후 live 캐시를 무효화(invalidate) → 즉시 최신 상태 재조회
 */
import { useState } from 'react'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { fetchFreezers, fetchLiveStatus, fetchTelemetry, injectScenario } from './api'
import { FreezerCard } from './FreezerCard'
import { TemperatureChart } from './TemperatureChart'

// 주입 가능한 시나리오 버튼 목록 (key 는 서버 Scenario enum 값과 같아야 한다)
const SCENARIOS = [
  { key: 'DOOR_OPEN', label: '🚪 문 열림' },
  { key: 'REFRIGERANT_LEAK', label: '💧 냉매 누설' },
  { key: 'COMPRESSOR_FAILURE', label: '⚙ 컴프레서 고장' },
  { key: 'NORMAL', label: '✅ 복구' },
]

export function DashboardPage() {
  // 캐시를 직접 조작하기 위한 클라이언트(아래 mutation 성공 후 invalidateQueries 에 사용)
  const qc = useQueryClient()
  // 사용자가 클릭한 냉동고 ID. 아직 아무것도 선택하지 않았다면(null) 아래에서 첫 번째 냉동고를 기본 선택한다.
  const [selectedId, setSelectedId] = useState<number | null>(null)
  const [minutes, setMinutes] = useState(30)

  const freezers = useQuery({ queryKey: ['freezers'], queryFn: fetchFreezers, refetchInterval: 10000 })
  const live = useQuery({ queryKey: ['live'], queryFn: fetchLiveStatus, refetchInterval: 3000 })
  // 실제로 차트에 보여줄 냉동고 ID = 사용자가 선택한 것 ?? 목록의 첫 번째.
  const currentId = selectedId ?? freezers.data?.[0]?.id ?? null
  // enabled: 냉동고가 정해진 뒤에만 조회. queryKey 에 id/기간을 넣어 선택/기간이 바뀌면 자동으로 새로 조회한다.
  const telemetry = useQuery({
    queryKey: ['telemetry', currentId, minutes],
    queryFn: () => fetchTelemetry(currentId!, minutes),
    enabled: currentId != null,
    refetchInterval: 5000,
  })
  // useMutation: 서버 데이터를 "변경"하는 요청(POST). 성공하면 live 캐시를 무효화해 화면을 바로 갱신.
  const inject = useMutation({
    mutationFn: (scenario: string) => injectScenario(currentId!, scenario),
    onSuccess: () => qc.invalidateQueries({ queryKey: ['live'] }),
  })

  // Python 실시간 상태를 freezer_id 로 빠르게 찾기 위한 Map. (Java 의 냉동고 목록과 id 로 결합)
  const liveById = new Map((live.data ?? []).map((l) => [l.freezer_id, l]))
  const current = freezers.data?.find((f) => f.id === currentId)

  return (
    <div>
      <h2>실시간 냉동고 모니터링</h2>
      {live.isError && (
        <p className="error">Python 분석 서비스(8000)에 연결할 수 없습니다. 온도 정보가 표시되지 않습니다.</p>
      )}
      {freezers.isError && <p className="error">Java 백엔드(8080)에 연결할 수 없습니다.</p>}
      <div className="grid cards">
        {(freezers.data ?? []).map((f) => (
          <FreezerCard key={f.id} freezer={f} live={liveById.get(f.id)} selected={f.id === currentId}
                       onSelect={() => setSelectedId(f.id)} />
        ))}
      </div>

      {current && (
        <section className="card">
          <div className="row between wrap">
            <h3>{current.code} 온도 추이</h3>
            <div className="row gap">
              <select value={minutes} onChange={(e) => setMinutes(Number(e.target.value))}>
                <option value={10}>최근 10분</option>
                <option value={30}>최근 30분</option>
                <option value={120}>최근 2시간</option>
                <option value={360}>최근 6시간</option>
              </select>
            </div>
          </div>
          {telemetry.data && telemetry.data.points.length > 0
            ? <TemperatureChart data={telemetry.data} />
            : <p className="muted">데이터를 불러오는 중이거나 아직 수집된 값이 없습니다.</p>}
          <div className="demo-box">
            <span className="muted small">데모 · 장애 시나리오 주입 ({current.code})</span>
            <div className="row gap wrap">
              {SCENARIOS.map((s) => (
                <button key={s.key} className="btn" disabled={inject.isPending} onClick={() => inject.mutate(s.key)}>
                  {s.label}
                </button>
              ))}
            </div>
          </div>
        </section>
      )}
    </div>
  )
}
