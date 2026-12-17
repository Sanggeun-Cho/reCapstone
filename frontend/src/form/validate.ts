import type { FieldSpec } from '../document/api'

// 편집기 입력 검사. 백엔드 HandoverDocumentValidator(정책 9.2 제6항, 별표 1)와 같은 기준과 문구를 쓴다.
// 서버가 최종 판단하므로, 여기서는 저장 전에 사용자가 바로 고칠 수 있게 하는 데 목적이 있다.

const EMAIL = /^[^\s@]+@[^\s@]+\.[^\s@]+$/
const DATE = /^\d{4}-\d{2}-\d{2}$/
const NUMBER = /^-?\d+(\.\d+)?$/

export const RANGE_MESSAGE = '시작일과 종료일을 모두 입력하고, 종료일은 시작일과 같거나 뒤로 정해 주세요.'
export const URL_MESSAGE = 'http:// 또는 https://로 시작하는 주소를 입력해 주세요.'

/** 값이 비었는지. 백엔드 ModuleValues.isFilled와 같다: 빈 글·null만 비어 있고 false·0은 값이다. 기간은 시작·끝이 모두 있어야 채운 것이다. */
export function isFilled(value: unknown): boolean {
  if (value === undefined || value === null) return false
  if (typeof value === 'string') return value.trim() !== ''
  if (typeof value === 'object') {
    const { start, end } = value as { start?: unknown; end?: unknown }
    return isFilled(start) && isFilled(end)
  }
  return true
}

/** 기간 값에 시작이나 끝 중 하나라도 입력되었는지. */
function touched(value: unknown): boolean {
  if (typeof value !== 'object' || value === null) return isFilled(value)
  const { start, end } = value as { start?: unknown; end?: unknown }
  return isFilled(start) || isFilled(end)
}

function length(text: string): number {
  return Array.from(text).length
}

function validDate(text: string): boolean {
  if (!DATE.test(text)) return false
  const date = new Date(`${text}T00:00:00Z`)
  return !Number.isNaN(date.getTime()) && date.toISOString().slice(0, 10) === text
}

function isHttpUrl(text: string): boolean {
  try {
    const url = new URL(text.trim())
    return (url.protocol === 'http:' || url.protocol === 'https:') && url.hostname !== ''
  } catch {
    return false
  }
}

function decimals(text: string): number {
  const fraction = text.split('.')[1]?.replace(/0+$/, '') ?? ''
  return fraction.length
}

function validateNumber(spec: FieldSpec, value: unknown): string | undefined {
  const text = String(value).trim()
  if (!NUMBER.test(text)) return '숫자로 입력해 주세요.'
  const places = decimals(text)
  if (spec.scale === 0 && places > 0) return '정수로 입력해 주세요.'
  if (spec.scale !== undefined && places > spec.scale) return `소수점 아래 ${spec.scale}자리까지 입력할 수 있습니다.`
  const number = Number(text)
  if (spec.min !== undefined && spec.max !== undefined && (number < spec.min || number > spec.max)) return `${spec.min}부터 ${spec.max}까지 입력할 수 있습니다.`
  if (spec.min !== undefined && number < spec.min) return `${spec.min} 이상으로 입력해 주세요.`
  if (spec.max !== undefined && number > spec.max) return `${spec.max} 이하로 입력해 주세요.`
  return undefined
}

function validateRange(value: unknown): string | undefined {
  if (!touched(value)) return undefined
  const { start, end } = (typeof value === 'object' && value !== null ? value : {}) as { start?: unknown; end?: unknown }
  if (!isFilled(start) || !isFilled(end)) return RANGE_MESSAGE
  if (!validDate(String(start)) || !validDate(String(end))) return '날짜를 YYYY-MM-DD 형식으로 입력해 주세요.'
  return String(end) < String(start) ? RANGE_MESSAGE : undefined
}

/** 항목 값 하나의 첫 오류 문구. 비어 있으면 오류가 아니다(필수 여부는 인계를 시작할 때 본다). */
export function validateField(spec: FieldSpec, value: unknown): string | undefined {
  if (spec.type === 'DATE_RANGE') return validateRange(value)
  if (!isFilled(value)) return undefined
  switch (spec.type) {
    case 'SHORT_TEXT':
    case 'LONG_TEXT': {
      const text = String(value)
      if (spec.maxLength !== undefined && length(text) > spec.maxLength) return `${spec.maxLength}자 이하로 입력해 주세요.`
      if (spec.format === 'email' && !EMAIL.test(text)) return '이메일 형식으로 입력해 주세요.'
      return undefined
    }
    case 'URL': {
      const text = String(value)
      if (spec.maxLength !== undefined && length(text) > spec.maxLength) return `${spec.maxLength}자 이하로 입력해 주세요.`
      return isHttpUrl(text) ? undefined : URL_MESSAGE
    }
    case 'DATE':
      return validDate(String(value)) ? undefined : '날짜를 YYYY-MM-DD 형식으로 입력해 주세요.'
    case 'NUMBER':
      return validateNumber(spec, value)
    case 'SELECT':
      return spec.options?.some((option) => option.code === String(value)) ? undefined : '목록에 있는 값을 골라 주세요.'
    default:
      return undefined
  }
}
