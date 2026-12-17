/**
 * [React 진입점] 브라우저가 가장 먼저 실행하는 파일. index.html 의 <div id="root"> 에 앱을 붙인다.
 *
 * ■ Provider 중첩 구조 (바깥 → 안쪽. 안쪽 컴포넌트는 바깥 Provider 의 기능을 모두 쓸 수 있다)
 *    React.StrictMode          개발 중 잠재적 문제 감지(렌더를 두 번 실행해 부작용 검사)
 *     └ QueryClientProvider    TanStack Query: 서버 데이터 캐시/자동 갱신(폴링) 관리자
 *        └ ActorProvider       "지금 누가 작업 중인가" 전역 상태 (X-User-Id 헤더로 서버에 전달)
 *           └ BrowserRouter    URL ↔ 화면 매핑 (react-router)
 *              └ App           상단 메뉴 + 라우트
 */
import React from 'react'
import ReactDOM from 'react-dom/client'
import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { BrowserRouter } from 'react-router-dom'
import { App } from './app/App'
import { ActorProvider } from './app/ActorContext'
import './styles.css'

// 서버 상태 캐시 설정: 실패 시 1번만 재시도, 창 포커스가 돌아올 때 자동 재조회는 끔(우리는 refetchInterval 로 주기 갱신).
// (서버 데이터는 useState 가 아니라 TanStack Query 가 관리한다 → 로딩/에러/캐시/폴링 코드를 직접 짜지 않아도 됨)
const queryClient = new QueryClient({
  defaultOptions: { queries: { retry: 1, refetchOnWindowFocus: false } },
})

ReactDOM.createRoot(document.getElementById('root')!).render(
  <React.StrictMode>
    <QueryClientProvider client={queryClient}>
      <ActorProvider>
        <BrowserRouter>
          <App />
        </BrowserRouter>
      </ActorProvider>
    </QueryClientProvider>
  </React.StrictMode>,
)
