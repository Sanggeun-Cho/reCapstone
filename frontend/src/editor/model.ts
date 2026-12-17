import { ApiError } from '../api/client'
import type { components } from '../api/schema'
import type { FieldSpec, ModuleSpec } from '../document/api'
import type { ViewAttachment, ViewModule } from '../document/types'
import { formatValue } from '../document/view/formatValue'
import { isFilled, validateField } from '../form/validate'

type Schemas = components['schemas']
export type CurrentDoc = Schemas['HandoverDocumentCurrentRes']

export type EditModule = ViewModule
export type EditAttachment = ViewAttachment

/** 제외 표시한 파일과 사유(정책 9.3). 요청에는 itemId와 reason만 싣는다. */
export interface Exclusion {
  itemId: number
  name: string
  path: string
  reason: string
}

export interface FormState {
  title: string
  modules: EditModule[]
  exclusions: Exclusion[]
}

export const TITLE_MAX = 100
export const EXCLUSION_REASON_MAX = 500

export function fromCurrent(doc: CurrentDoc): FormState {
  return {
    title: doc.title ?? '',
    modules: (doc.modules ?? []).map((module) => ({
      id: module.id ?? '',
      type: module.type ?? '',
      data: (module.data ?? {}) as Record<string, unknown>,
      attachments: (module.attachments ?? []).map((a) => ({ itemId: a.itemId, kind: a.kind, name: a.name, path: a.path, trashed: a.trashed })),
    })),
    exclusions: (doc.exclusions ?? []).flatMap((e) => (e.itemId === undefined ? [] : [{ itemId: e.itemId, name: e.name ?? '', path: e.path ?? '', reason: e.reason ?? '' }])),
  }
}

export function newModuleId(): string {
  if (typeof crypto !== 'undefined' && typeof crypto.randomUUID === 'function') return crypto.randomUUID()
  const hex = (length: number) => Array.from({ length }, () => Math.floor(Math.random() * 16).toString(16)).join('')
  return `${hex(8)}-${hex(4)}-4${hex(3)}-a${hex(3)}-${hex(12)}`
}

/** 모듈에 내용이 있는지(항목이 하나라도 채워져 있는지). 첨부만 있으면 빈 모듈이다(정책 9.4 제1항). */
export function hasContent(module: EditModule, spec: ModuleSpec | undefined): boolean {
  const keys = spec?.fields?.map((field) => field.key ?? '') ?? Object.keys(module.data)
  return keys.some((key) => isFilled(module.data[key]))
}

export function missingRequired(module: EditModule, spec: ModuleSpec | undefined): FieldSpec[] {
  return (spec?.fields ?? []).filter((field) => field.required && !isFilled(module.data[field.key ?? '']))
}

export function hasInvalid(module: EditModule, spec: ModuleSpec | undefined): boolean {
  return (spec?.fields ?? []).some((field) => validateField(field, module.data[field.key ?? '']) !== undefined)
}

/** 머리글에 보일 제목 항목 값. 없으면 null */
export function titleText(module: EditModule, spec: ModuleSpec | undefined): string | null {
  const field = spec?.fields?.find((candidate) => candidate.title)
  return field ? formatValue(field, module.data[field.key ?? '']) : null
}

/** 요청에 실을 항목 값: 모르는 항목과 빈 값은 빼고, 숫자는 JSON 숫자로 바꾼다(별표 1). */
export function toWireData(spec: ModuleSpec | undefined, data: Record<string, unknown>): Record<string, unknown> {
  const wire: Record<string, unknown> = {}
  for (const field of spec?.fields ?? []) {
    const key = field.key ?? ''
    const value = data[key]
    if (!isFilled(value)) continue
    if (field.type === 'NUMBER') wire[key] = Number(String(value).trim())
    else wire[key] = value
  }
  return wire
}

export interface Violation {
  path: string
  message: string
}

/** 400 INVALID_HANDOVER_DOCUMENT가 알려 주는 위반 목록. 항목은 {path, reason, message}이다(ApiError.fieldErrors는 field 항목만 담아 쓰지 않는다). */
export function violationsOf(error: unknown): Violation[] {
  if (!(error instanceof ApiError) || typeof error.problem !== 'object' || error.problem === null) return []
  const errors = (error.problem as { errors?: unknown }).errors
  if (!Array.isArray(errors)) return []
  return errors.flatMap((item): Violation[] => {
    const { path, message } = (item ?? {}) as { path?: unknown; message?: unknown }
    return typeof path === 'string' && typeof message === 'string' ? [{ path, message }] : []
  })
}

export type ViolationTarget = { kind: 'title' } | { kind: 'field'; index: number; key: string } | { kind: 'module'; index: number } | { kind: 'other' }

/** "modules[1].data.title" 같은 위반 경로가 가리키는 곳. */
export function targetOf(path: string): ViolationTarget {
  if (path === 'title') return { kind: 'title' }
  const field = /^modules\[(\d+)\]\.data\.([^.[]+)/.exec(path)
  if (field) return { kind: 'field', index: Number(field[1]), key: field[2] ?? '' }
  const module = /^modules\[(\d+)\]/.exec(path)
  if (module) return { kind: 'module', index: Number(module[1]) }
  return { kind: 'other' }
}

export function attachmentOf(item: { id?: number | undefined; type?: 'FILE' | 'FOLDER' | undefined; name?: string | undefined }, path: string): EditAttachment {
  return { itemId: item.id, kind: item.type === 'FOLDER' ? 'FOLDER' : 'FILE', name: item.name ?? '', path }
}
