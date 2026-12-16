// Red 단계 자리. Green에서 구현한다.
export const FALLBACK_MESSAGE = '요청을 처리하지 못했습니다. 잠시 뒤 다시 시도해 주세요.'

export const ERROR_MESSAGES: Record<string, string> = {}

export function getErrorMessage(_code?: string, _detail?: string): string {
  return ''
}

export function messageOf(_error: unknown): string {
  return ''
}
