/**
 * [HTTP 클라이언트] 모든 API 호출의 단일 진입점 (fetch 래퍼).
 *
 * ■ 하는 일
 *   1) 현재 선택된 작업자 ID 를 X-User-Id 헤더로 자동 첨부 → 서버가 감사 로그의 "누가" 로 기록
 *   2) 응답이 실패(4xx/5xx)면 서버의 오류 메시지(ProblemDetail.detail)를 꺼내 Error 로 던짐
 *      → 화면에서는 (error as Error).message 로 사용자에게 보여줄 수 있다.
 *   3) JSON 응답을 제네릭 타입 T 로 돌려줌 (타입 안전)
 *
 * ■ 사용처: 각 features 폴더의 api.ts 가 http.get / http.post 를 호출한다.
 */
// 모든 API 호출의 단일 진입점. 현재 로그인(선택)된 사용자 ID 를 X-User-Id 로 전달한다 → 서버 Audit Trail 의 행위자.
// 현재 작업자 ID. 새로고침해도 유지되도록 localStorage 에 저장하고, 없으면 기본값 2(김연구원).
let actorId = Number(localStorage.getItem('actorId') ?? 2)

/**
 * 작업자 변경 (상단 드롭다운 → ActorContext.setActor 가 호출)
 */
export function setActorId(id: number) {
  actorId = id
  localStorage.setItem('actorId', String(id))
}
export const getActorId = () => actorId

/**
 * 공통 요청 함수. 헤더 병합 순서: 기본 헤더 → 호출 측 지정 헤더(뒤에 오면 덮어씀).
 */
async function request<T>(url: string, init?: RequestInit): Promise<T> {
  const res = await fetch(url, {
    ...init,
    headers: { 'Content-Type': 'application/json', 'X-User-Id': String(actorId), ...(init?.headers ?? {}) },
  })
  if (!res.ok) {
    let message = `${res.status} ${res.statusText}`
    try {
      // 서버 오류 응답(JSON)에서 사람이 읽을 메시지를 꺼낸다. (JSON 이 아니면 아래 catch 에서 상태코드 메시지 사용)
      const body = await res.json()
      message = body.detail ?? body.message ?? message
    } catch {
      /* 본문이 JSON 이 아님 */
    }
    throw new Error(message)
  }
  // 204(No Content)는 본문이 없으므로 json() 을 호출하지 않는다.
  return (res.status === 204 ? undefined : await res.json()) as T
}

/**
 * 실제로 import 해서 쓰는 객체: http.get<T>(url), http.post<T>(url, body)
 */
export const http = {
  get: <T>(url: string) => request<T>(url),
  post: <T>(url: string, body?: unknown) =>
    request<T>(url, { method: 'POST', body: body === undefined ? undefined : JSON.stringify(body) }),
}
