// Red 단계 자리. Green에서 구현한다.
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

export function createApiClient(_options: { baseUrl: string }): ApiClient {
  const notYet = () => Promise.reject(new Error('구현 전'))
  return { get: notYet, post: notYet, put: notYet, patch: notYet, delete: notYet }
}

export const api = createApiClient({ baseUrl: '/api/v1' })
