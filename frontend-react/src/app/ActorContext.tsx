/**
 * [전역 상태] "현재 작업자(actorId)" 를 Context 로 앱 전체에 공유한다.
 *
 * ■ 왜 Context 인가? 상단 드롭다운(App)에서 바꾼 값을 여러 화면이 알아야 하기 때문 (props 로 일일이 내려주지 않으려고).
 * ■ 값이 바뀌면 두 곳이 함께 갱신된다
 *    1) setActorId (http.ts)  → 이후 모든 API 요청의 X-User-Id 헤더가 바뀜 (서버 감사 로그의 행위자)
 *    2) setId (React state)   → 화면을 다시 그려 드롭다운 선택값을 갱신
 * ■ 사용법: const { actorId, setActor } = useActor()
 */
import { createContext, useContext, useState, type ReactNode } from 'react'
import { getActorId, setActorId } from '../shared/api/http'

const Ctx = createContext<{ actorId: number; setActor: (id: number) => void }>({ actorId: 2, setActor: () => {} })

export function ActorProvider({ children }: { children: ReactNode }) {
  const [actorId, setId] = useState(getActorId())
  const setActor = (id: number) => {
    setActorId(id)
    setId(id)
  }
  return <Ctx.Provider value={{ actorId, setActor }}>{children}</Ctx.Provider>
}

export const useActor = () => useContext(Ctx)
