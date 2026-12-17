import { http, HttpResponse } from 'msw'
import type { components } from '../api/schema'
import type { ViewAttachment, ViewModule } from '../document/types'
import { server } from './server'

// FE-6(#61) 테스트가 함께 쓰는 목 데이터와 응답 등록 도구.

type Schemas = components['schemas']
export type ModuleTypes = Schemas['HandoverDocumentModuleTypesRes']
export type ModuleSpec = Schemas['HandoverDocumentModuleTypeRes']
export type FieldSpec = Schemas['HandoverDocumentFieldRes']

export const MODULE_TYPES_URL = '*/api/v1/handover-documents/module-types'
export const DOCUMENT_URL = '*/api/v1/spaces/:spaceId/handover-documents/:documentId'
export const CURRENT_URL = '*/api/v1/spaces/:spaceId/handover-documents/current'

export const TITLE: FieldSpec = { key: 'title', label: '이름', type: 'SHORT_TEXT', required: true, title: true }
export const NOTE: FieldSpec = { key: 'note', label: '메모', type: 'LONG_TEXT' }
export const CYCLE: FieldSpec = {
  key: 'cycle',
  label: '주기',
  type: 'SELECT',
  options: [
    { code: 'DAILY', label: '매일' },
    { code: 'WEEKLY', label: '매주' },
  ],
}
export const AUTOMATED: FieldSpec = { key: 'automated', label: '자동화', type: 'BOOLEAN' }
export const PERIOD: FieldSpec = { key: 'period', label: '기간', type: 'DATE_RANGE' }
export const HOURS: FieldSpec = { key: 'hours', label: '소요', type: 'NUMBER', unit: '시간', scale: 1 }
export const SITE: FieldSpec = { key: 'site', label: '주소', type: 'URL' }
export const DUE: FieldSpec = { key: 'due', label: '기한', type: 'DATE' }

type ModuleKind = NonNullable<ModuleSpec['type']>

const SPECS: Record<ModuleKind, { label: string; fields: FieldSpec[] }> = {
  OVERVIEW: { label: '업무 개요', fields: [TITLE, NOTE] },
  ROUTINE_TASK: { label: '반복 업무', fields: [TITLE, CYCLE, AUTOMATED] },
  ONGOING_WORK: { label: '진행 중 업무', fields: [TITLE, PERIOD, HOURS] },
  ACCOUNT_ACCESS: { label: '계정·접근 권한', fields: [TITLE, NOTE] },
  CONTACT: { label: '연락처', fields: [TITLE, SITE, DUE] },
  DOCUMENT_LOCATION: { label: '문서 위치', fields: [TITLE, NOTE] },
  CAUTION: { label: '주의 사항', fields: [TITLE, NOTE] },
  ASSET: { label: '자산', fields: [TITLE, NOTE] },
  BUDGET: { label: '예산', fields: [TITLE, NOTE] },
  FREE_NOTE: { label: '자유 메모', fields: [TITLE, NOTE] },
}

export const MODULE_KINDS = Object.keys(SPECS) as ModuleKind[]

export const MODULE_TYPES: ModuleTypes = {
  modules: MODULE_KINDS.map((type) => ({ type, label: SPECS[type].label, fields: SPECS[type].fields })),
  checklist: [],
}

export function specOf(type: ModuleKind): ModuleSpec {
  const found = MODULE_TYPES.modules?.find((spec) => spec.type === type)
  if (!found) throw new Error(`모듈 정의가 없습니다: ${type}`)
  return found
}

export type DocModule = ViewModule

export function moduleOf(type: ModuleKind, id: string, data: Record<string, unknown>, attachments: ViewAttachment[] = []): DocModule {
  return { id, type, data, attachments }
}

export function attachment(itemId: number, name: string, overrides: Partial<ViewAttachment> = {}): ViewAttachment {
  return { itemId, kind: 'FILE', name, path: `/자료/${name}`, trashed: false, ...overrides }
}

/** 모듈 10종이 모두 들어간 모듈 목록. 첫 모듈 id는 m-1 … 열째는 m-10. */
export function allModules(): DocModule[] {
  return MODULE_KINDS.map((type, index) => moduleOf(type, `m-${index + 1}`, { title: `${SPECS[type].label} 제목`, note: '내용' }))
}

export function mockModuleTypes() {
  server.use(http.get(MODULE_TYPES_URL, () => HttpResponse.json(MODULE_TYPES)))
}

/** 고정 문서 응답(HandoverDocumentFrozenRes). */
export function frozenDocument(modules: DocModule[], overrides: Record<string, unknown> = {}) {
  return {
    id: 31,
    title: '재무 인수인계서',
    status: 'FROZEN',
    frozenAt: '2026-12-10T05:00:00Z',
    frozenReason: 'HANDOVER_COMPLETED',
    author: { name: '김인계', withdrawn: false },
    snapshot: { schemaVersion: 1, title: '재무 인수인계서', capturedAt: '2026-12-10T05:00:00Z', modules, exclusions: [] },
    ...overrides,
  }
}

/** 작성 중 문서 응답(HandoverDocumentCurrentRes). */
export function draftDocument(modules: DocModule[], overrides: Record<string, unknown> = {}) {
  return { id: 30, title: '재무 인수인계서', status: 'DRAFT', schemaVersion: 1, version: 3, updatedAt: '2026-12-09T05:00:00Z', modules, exclusions: [], ...overrides }
}
