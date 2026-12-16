import { http, HttpResponse } from 'msw'
import { describe, expect, it, vi } from 'vitest'
import { server } from '../test/server'
import { ApiError, createApiClient } from './client'

const BASE = 'http://localhost/api/v1'
const CSRF_HEADER = 'X-XSRF-TOKEN'
const CSRF_COOKIE = 'XSRF-TOKEN'

// 백엔드는 Spring Security spa() 방식이다. GET /auth/csrf가 XSRF-TOKEN 쿠키를 내려 주고
// 응답 본문에 헤더 이름과 쿠키 이름을 알려 준다(AuthController.csrf).
// jsdom에서 모의 응답의 Set-Cookie가 document.cookie에 반영되는지는 MSW 버전에 따라 달라서,
// 핸들러가 document.cookie에 직접 쿠키를 써서 브라우저가 쿠키를 저장한 상태를 흉내 낸다.
function csrfHandler(tokens: string[], calls: { count: number }) {
  return http.get(`${BASE}/auth/csrf`, () => {
    const token = tokens[Math.min(calls.count, tokens.length - 1)]
    calls.count += 1
    document.cookie = `${CSRF_COOKIE}=${token}; path=/`
    return HttpResponse.json({ headerName: CSRF_HEADER, cookieName: CSRF_COOKIE })
  })
}

function problem(status: number, code: string, detail: string, extra: Record<string, unknown> = {}) {
  return HttpResponse.json(
    { type: 'about:blank', title: 'Error', status, code, detail, ...extra },
    { status, headers: { 'Content-Type': 'application/problem+json' } },
  )
}

describe('API 클라이언트', () => {
  it('FE0-01: 변경 요청 전에 CSRF 토큰을 받아 헤더에 붙인다', async () => {
    // 근거: 이슈 #55 범위 "변경 요청에 CSRF 토큰 헤더 자동 첨부", AuthController.csrf
    // given
    const order: string[] = []
    let sentToken: string | null = null
    server.use(
      http.get(`${BASE}/auth/csrf`, () => {
        order.push('csrf')
        document.cookie = `${CSRF_COOKIE}=token-1; path=/`
        return HttpResponse.json({ headerName: CSRF_HEADER, cookieName: CSRF_COOKIE })
      }),
      http.post(`${BASE}/groups`, ({ request }) => {
        order.push('post')
        sentToken = request.headers.get(CSRF_HEADER)
        return HttpResponse.json({ id: 1 }, { status: 201 })
      }),
    )
    const client = createApiClient({ baseUrl: BASE })

    // when
    const result = await client.post<{ id: number }>('/groups', { name: '동아리' })

    // then
    expect(order).toEqual(['csrf', 'post'])
    expect(sentToken).toBe('token-1')
    expect(result).toEqual({ id: 1 })
  })

  it('FE0-02: 토큰을 이미 받았으면 변경 요청을 두 번 보내도 토큰 발급은 한 번만 호출한다', async () => {
    // 근거: 이슈 #55 테스트 명세 FE0-02
    // given
    const csrfCalls = { count: 0 }
    const sentTokens: (string | null)[] = []
    server.use(
      csrfHandler(['token-1'], csrfCalls),
      http.post(`${BASE}/groups`, ({ request }) => {
        sentTokens.push(request.headers.get(CSRF_HEADER))
        return HttpResponse.json({ id: 1 }, { status: 201 })
      }),
    )
    const client = createApiClient({ baseUrl: BASE })

    // when
    await client.post('/groups', { name: 'a' })
    await client.post('/groups', { name: 'b' })

    // then
    expect(csrfCalls.count).toBe(1)
    expect(sentTokens).toEqual(['token-1', 'token-1'])
  })

  it('FE0-03: 403 CSRF_INVALID를 받으면 토큰을 다시 받아 한 번만 재시도한다', async () => {
    // 근거: 이슈 #55 테스트 명세 FE0-03, GlobalExceptionHandler.handleCsrf(403 CSRF_INVALID)
    // given: 첫 토큰은 서버가 거부하고, 다시 받은 토큰은 받아 준다
    const csrfCalls = { count: 0 }
    const sentTokens: (string | null)[] = []
    server.use(
      csrfHandler(['stale', 'fresh'], csrfCalls),
      http.post(`${BASE}/groups`, ({ request }) => {
        const token = request.headers.get(CSRF_HEADER)
        sentTokens.push(token)
        if (token !== 'fresh') return problem(403, 'CSRF_INVALID', '보안 토큰이 없거나 만료되었습니다.')
        return HttpResponse.json({ id: 7 }, { status: 201 })
      }),
    )
    const client = createApiClient({ baseUrl: BASE })

    // when
    const result = await client.post<{ id: number }>('/groups', { name: 'a' })

    // then
    expect(result).toEqual({ id: 7 })
    expect(csrfCalls.count).toBe(2)
    expect(sentTokens).toEqual(['stale', 'fresh'])
  })

  it('FE0-03: 재시도에서도 CSRF_INVALID면 더 시도하지 않고 ApiError를 던진다', async () => {
    // 근거: 이슈 #55 테스트 명세 FE0-03 "한 번만 재시도" (명세에 없는 실패 경로를 더함)
    // given
    const csrfCalls = { count: 0 }
    let postCount = 0
    server.use(
      csrfHandler(['stale-1', 'stale-2'], csrfCalls),
      http.post(`${BASE}/groups`, () => {
        postCount += 1
        return problem(403, 'CSRF_INVALID', '보안 토큰이 없거나 만료되었습니다.')
      }),
    )
    const client = createApiClient({ baseUrl: BASE })

    // when
    const error = await client.post('/groups', {}).catch((e: unknown) => e)

    // then
    expect(error).toBeInstanceOf(ApiError)
    expect((error as ApiError).code).toBe('CSRF_INVALID')
    expect(postCount).toBe(2)
    expect(csrfCalls.count).toBe(2)
  })

  it('FE0-04: ProblemDetail 응답을 ApiError로 던지고 code·status·필드 오류를 담는다', async () => {
    // 근거: 이슈 #55 범위 "오류 응답(ProblemDetail) 파싱", openapi ProblemDetail·FieldError
    // given
    server.use(
      http.get(`${BASE}/users/me`, () =>
        problem(400, 'INVALID_INPUT', '입력한 값이 올바르지 않습니다.', {
          errors: [{ field: 'name', message: '이름을 입력해 주세요.' }],
        }),
      ),
    )
    const client = createApiClient({ baseUrl: BASE })

    // when
    const error = await client.get('/users/me').catch((e: unknown) => e)

    // then
    expect(error).toBeInstanceOf(ApiError)
    const apiError = error as ApiError
    expect(apiError.status).toBe(400)
    expect(apiError.code).toBe('INVALID_INPUT')
    expect(apiError.detail).toBe('입력한 값이 올바르지 않습니다.')
    expect(apiError.fieldErrors).toEqual([{ field: 'name', message: '이름을 입력해 주세요.' }])
  })

  it('FE0-04: 본문이 ProblemDetail이 아닌 오류도 status를 담은 ApiError로 던진다', async () => {
    // 근거: 이슈 #55 범위 "오류 응답 파싱" (프록시가 HTML로 502를 주는 경우, 명세에 없는 경로를 더함)
    // given
    server.use(http.get(`${BASE}/users/me`, () => new HttpResponse('<html>Bad Gateway</html>', { status: 502 })))
    const client = createApiClient({ baseUrl: BASE })

    // when
    const error = await client.get('/users/me').catch((e: unknown) => e)

    // then
    expect(error).toBeInstanceOf(ApiError)
    expect((error as ApiError).status).toBe(502)
    expect((error as ApiError).code).toBeUndefined()
    expect((error as ApiError).fieldErrors).toEqual([])
  })

  it('조회 요청(GET)에는 CSRF 토큰을 받지 않고 세션 쿠키를 함께 보낸다', async () => {
    // 근거: 이슈 #55 범위 "세션 쿠키 포함 요청, 변경 요청에만 CSRF" (명세에 없는 정상 흐름 확인을 더함)
    // given
    const csrfCalls = { count: 0 }
    server.use(
      csrfHandler(['token-1'], csrfCalls),
      http.get(`${BASE}/users/me`, () => HttpResponse.json({ id: 1, name: '상근' })),
    )
    // MSW 3 Node 인터셉터가 credentials를 same-origin으로 바꾸므로 fetch 호출 지점에서 본다(응답은 그대로 MSW가 준다)
    const fetchSpy = vi.spyOn(globalThis, 'fetch')
    const client = createApiClient({ baseUrl: BASE })

    // when
    const me = await client.get<{ id: number }>('/users/me')

    // then
    expect(me).toEqual({ id: 1, name: '상근' })
    expect(csrfCalls.count).toBe(0)
    const [input, init] = fetchSpy.mock.calls[0] ?? []
    const credentials = input instanceof Request ? input.credentials : init?.credentials
    expect(credentials).toBe('include')
  })

  it('본문 없는 204 응답은 undefined로 돌려준다', async () => {
    // 근거: 이슈 #55 범위 "API 클라이언트" (DELETE·로그아웃 등 204 응답, 명세에 없는 정상 흐름을 더함)
    // given
    const csrfCalls = { count: 0 }
    server.use(
      csrfHandler(['token-1'], csrfCalls),
      http.delete(`${BASE}/notifications/1`, () => new HttpResponse(null, { status: 204 })),
    )
    const client = createApiClient({ baseUrl: BASE })

    // when
    const result = await client.delete('/notifications/1')

    // then
    expect(result).toBeUndefined()
  })

  it('CSRF_INVALID가 아닌 403(ACCESS_DENIED)은 토큰을 다시 받거나 재시도하지 않는다', async () => {
    // 근거: 이슈 #55 범위 "403 CSRF_INVALID일 때만 재시도" (Gemini PR 리뷰에서 더한 실패 경로)
    // given
    const csrfCalls = { count: 0 }
    let postCount = 0
    server.use(
      csrfHandler(['token-1'], csrfCalls),
      http.post(`${BASE}/groups`, () => {
        postCount += 1
        return problem(403, 'ACCESS_DENIED', '이 작업을 할 권한이 없습니다.')
      }),
    )
    const client = createApiClient({ baseUrl: BASE })

    // when
    const error = await client.post('/groups', {}).catch((e: unknown) => e)

    // then
    expect((error as ApiError).code).toBe('ACCESS_DENIED')
    expect(postCount).toBe(1)
    expect(csrfCalls.count).toBe(1)
  })

  it.each(['put', 'patch', 'delete'] as const)('%s 요청에도 CSRF 토큰 헤더를 붙인다', async (method) => {
    // 근거: 이슈 #55 범위 "변경 요청(POST/PUT/PATCH/DELETE)에 CSRF 토큰 헤더 자동 첨부" (Gemini PR 리뷰에서 더함)
    // given
    const csrfCalls = { count: 0 }
    let sentToken: string | null = null
    server.use(
      csrfHandler(['token-1'], csrfCalls),
      http[method](`${BASE}/items/1`, ({ request }) => {
        sentToken = request.headers.get(CSRF_HEADER)
        return new HttpResponse(null, { status: 204 })
      }),
    )
    const client = createApiClient({ baseUrl: BASE })

    // when
    await (method === 'delete' ? client.delete('/items/1') : client[method]('/items/1', { name: 'a' }))

    // then
    expect(sentToken).toBe('token-1')
    expect(csrfCalls.count).toBe(1)
  })

  it('토큰이 없을 때 변경 요청이 동시에 나가도 토큰 발급은 한 번만 호출한다', async () => {
    // 근거: 이슈 #55 테스트 명세 FE0-02의 동시 요청 경우 (Gemini PR 리뷰에서 더한 동시성 경로)
    // given
    const csrfCalls = { count: 0 }
    server.use(
      csrfHandler(['token-1', 'token-2'], csrfCalls),
      http.post(`${BASE}/groups`, () => HttpResponse.json({ id: 1 }, { status: 201 })),
    )
    const client = createApiClient({ baseUrl: BASE })

    // when
    await Promise.all([client.post('/groups', {}), client.post('/groups', {})])

    // then
    expect(csrfCalls.count).toBe(1)
  })

  it('CSRF 발급 응답에 헤더·쿠키 이름이 없으면 변경 요청을 보내지 않고 실패한다', async () => {
    // 근거: 이슈 #55 범위 "CSRF 토큰 자동 첨부" (비정상 응답 방어, Gemini PR 리뷰에서 더한 실패 경로)
    // given
    let postCount = 0
    server.use(
      http.get(`${BASE}/auth/csrf`, () => HttpResponse.json({})),
      http.post(`${BASE}/groups`, () => {
        postCount += 1
        return HttpResponse.json({ id: 1 }, { status: 201 })
      }),
    )
    const client = createApiClient({ baseUrl: BASE })

    // when
    const error = await client.post('/groups', {}).catch((e: unknown) => e)

    // then
    expect(error).toBeInstanceOf(ApiError)
    expect(postCount).toBe(0)
  })
})
