// 백엔드 REST API 호출 진입점.
// - 세션 쿠키를 함께 보낸다(credentials: include).
// - 변경 요청(POST/PUT/PATCH/DELETE)에는 CSRF 토큰을 헤더로 붙인다.
//   백엔드는 Spring Security spa() 방식이다. GET /auth/csrf가 XSRF-TOKEN 쿠키를 내려 주고,
//   응답 본문으로 헤더 이름과 쿠키 이름을 알려 준다. 쿠키 값을 그 헤더로 보낸다.
// - 오류 응답(ProblemDetail)은 ApiError로 바꿔 던진다.

export interface FieldError {
  field: string
  message: string
}

export class ApiError extends Error {
  readonly status: number
  readonly code: string | undefined
  readonly detail: string | undefined
  readonly fieldErrors: FieldError[]
  readonly problem: unknown

  constructor(status: number, code: string | undefined, detail: string | undefined, fieldErrors: FieldError[], problem: unknown) {
    super(detail ?? code ?? `HTTP ${status}`)
    this.name = 'ApiError'
    this.status = status
    this.code = code
    this.detail = detail
    this.fieldErrors = fieldErrors
    this.problem = problem
  }
}

export interface ApiClient {
  get<T>(path: string): Promise<T>
  post<T>(path: string, body?: unknown): Promise<T>
  put<T>(path: string, body?: unknown): Promise<T>
  patch<T>(path: string, body?: unknown): Promise<T>
  delete<T>(path: string): Promise<T>
}

type Method = 'GET' | 'POST' | 'PUT' | 'PATCH' | 'DELETE'

interface CsrfNames {
  headerName: string
  cookieName: string
}

const CSRF_PATH = '/auth/csrf'

export function createApiClient(options: { baseUrl: string }): ApiClient {
  let csrfNames: CsrfNames | null = null
  // 토큰이 없을 때 변경 요청이 동시에 나가도 발급은 한 번만 하도록 진행 중인 요청을 함께 쓴다.
  let csrfInFlight: Promise<CsrfNames> | null = null

  const url = (path: string) => new URL(options.baseUrl + path, window.location.href).toString()

  function fetchCsrf(): Promise<CsrfNames> {
    csrfInFlight ??= requestCsrf().finally(() => {
      csrfInFlight = null
    })
    return csrfInFlight
  }

  async function requestCsrf(): Promise<CsrfNames> {
    const response = await fetch(url(CSRF_PATH), { credentials: 'include', headers: { Accept: 'application/json' } })
    if (!response.ok) throw await toApiError(response)
    const body: unknown = await response.json()
    if (!isCsrfNames(body)) throw new ApiError(response.status, undefined, undefined, [], body)
    csrfNames = body
    return body
  }

  // 이미 받은 이름이 있고 쿠키도 남아 있으면 그대로 쓴다.
  // 로그인 등으로 쿠키 값이 바뀌어도 매번 쿠키에서 읽으므로 새 값이 나간다.
  async function csrfHeader(forceRefresh: boolean): Promise<[string, string]> {
    let names = csrfNames
    let token = names ? readCookie(names.cookieName) : undefined
    if (forceRefresh || !names || !token) {
      names = await fetchCsrf()
      token = readCookie(names.cookieName)
    }
    return [names.headerName, token ?? '']
  }

  async function send<T>(method: Method, path: string, body: unknown, retried: boolean): Promise<T> {
    const headers: Record<string, string> = { Accept: 'application/json' }
    // FormData(파일 업로드)는 브라우저가 multipart 경계가 든 Content-Type을 직접 붙인다
    const isForm = body instanceof FormData
    if (body !== undefined && !isForm) headers['Content-Type'] = 'application/json'
    if (method !== 'GET') {
      const [name, value] = await csrfHeader(retried)
      headers[name] = value
    }

    const response = await fetch(url(path), {
      method,
      credentials: 'include',
      headers,
      body: body === undefined ? undefined : isForm ? body : JSON.stringify(body),
    })

    if (!response.ok) {
      const error = await toApiError(response)
      // 토큰이 만료되었거나 세션이 바뀌어 거부되면 토큰을 다시 받아 한 번만 재시도한다.
      if (method !== 'GET' && !retried && error.status === 403 && error.code === 'CSRF_INVALID') {
        return send<T>(method, path, body, true)
      }
      throw error
    }
    return parseBody<T>(response)
  }

  return {
    get: (path) => send('GET', path, undefined, false),
    post: (path, body) => send('POST', path, body, false),
    put: (path, body) => send('PUT', path, body, false),
    patch: (path, body) => send('PATCH', path, body, false),
    delete: (path) => send('DELETE', path, undefined, false),
  }
}

async function parseBody<T>(response: Response): Promise<T> {
  const text = await response.text()
  if (!text) return undefined as T
  return JSON.parse(text) as T
}

async function toApiError(response: Response): Promise<ApiError> {
  const problem = await readJson(response)
  if (!isRecord(problem)) return new ApiError(response.status, undefined, undefined, [], problem)
  return new ApiError(
    response.status,
    typeof problem.code === 'string' ? problem.code : undefined,
    typeof problem.detail === 'string' ? problem.detail : undefined,
    Array.isArray(problem.errors) ? problem.errors.filter(isFieldError) : [],
    problem,
  )
}

async function readJson(response: Response): Promise<unknown> {
  try {
    return await response.json()
  } catch {
    // 본문이 JSON이 아니면(프록시 오류 페이지 등) 상태 코드만으로 ApiError를 만든다.
    return undefined
  }
}

function isRecord(value: unknown): value is Record<string, unknown> {
  return typeof value === 'object' && value !== null && !Array.isArray(value)
}

function isCsrfNames(value: unknown): value is CsrfNames {
  return isRecord(value) && isNonEmptyString(value.headerName) && isNonEmptyString(value.cookieName)
}

function isNonEmptyString(value: unknown): value is string {
  return typeof value === 'string' && value.length > 0
}

function isFieldError(value: unknown): value is FieldError {
  return isRecord(value) && typeof value.field === 'string' && typeof value.message === 'string'
}

function readCookie(name: string): string | undefined {
  for (const pair of document.cookie.split(';')) {
    const index = pair.indexOf('=')
    if (index < 0) continue
    if (pair.slice(0, index).trim() === name) return safeDecode(pair.slice(index + 1).trim())
  }
  return undefined
}

function safeDecode(value: string): string {
  try {
    return decodeURIComponent(value)
  } catch {
    // 잘못된 % 표기가 있으면 원래 값을 그대로 보낸다. 서버가 거부하면 CSRF_INVALID 재시도로 새 토큰을 받는다.
    return value
  }
}

export const api = createApiClient({ baseUrl: '/api/v1' })
