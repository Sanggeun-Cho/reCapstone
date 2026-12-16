import { ApiError } from '../api/client'
import { FALLBACK_MESSAGE, messageOf } from '../api/errorMessages'
import { formatKst } from './format'

/** 잠김(423) 응답이 알려 주는 잠금 해제 시각. 없으면 undefined. */
export function unlockAtOf(error: unknown): string | undefined {
  if (!(error instanceof ApiError) || typeof error.problem !== 'object' || error.problem === null) return undefined
  const value = (error.problem as Record<string, unknown>).unlockAt
  return typeof value === 'string' ? value : undefined
}

/** 화면에 보일 오류 문구. 계정이 잠겼으면 잠금 해제 시각(KST)을 덧붙인다. */
export function errorText(error: unknown): string {
  const base = messageOf(error)
  const unlockAt = unlockAtOf(error)
  if (error instanceof ApiError && error.status === 423 && unlockAt) return `${base} 잠금 해제: ${formatKst(unlockAt)}`
  return base
}

/** 400 응답의 errors[]를 필드 이름 → 메시지 표로 바꾼다. 같은 필드가 여럿이면 첫 메시지만 쓴다. */
export function fieldErrorsOf(error: unknown): Record<string, string> {
  const result: Record<string, string> = {}
  if (!(error instanceof ApiError)) return result
  for (const item of error.fieldErrors) result[item.field] ??= item.message
  return result
}

/** 필드 오류가 하나도 없는 오류(화면 위쪽 알림으로 보여야 하는 것)인지. */
export function hasNoFieldErrors(error: unknown): boolean {
  return !(error instanceof ApiError) || error.fieldErrors.length === 0
}

export { FALLBACK_MESSAGE }
