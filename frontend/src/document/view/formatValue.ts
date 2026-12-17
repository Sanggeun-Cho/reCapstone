import type { FieldSpec } from '../api'

/** 항목 값을 화면 글로. 값이 비어 있으면 null (false·0은 값이다). */
export function formatValue(field: FieldSpec, value: unknown): string | null {
  if (value === undefined || value === null) return null
  if (typeof value === 'string' && value.trim() === '') return null
  switch (field.type) {
    case 'BOOLEAN':
      return value === true ? '예' : '아니오'
    case 'SELECT': {
      const code = String(value)
      return field.options?.find((option) => option.code === code)?.label ?? code
    }
    case 'DATE_RANGE': {
      if (typeof value !== 'object') return String(value)
      const { start, end } = value as { start?: unknown; end?: unknown }
      if (!start && !end) return null
      return `${String(start ?? '')} ~ ${String(end ?? '')}`
    }
    case 'NUMBER': {
      const number = Number(value)
      const text = Number.isNaN(number) ? String(value) : field.scale === undefined ? String(number) : number.toFixed(field.scale)
      return field.unit ? `${text} ${field.unit}` : text
    }
    default:
      return String(value)
  }
}
