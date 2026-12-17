import { http, HttpResponse } from 'msw'
import type { ViewAttachment, ViewModule } from '../document/types'
import { problem } from './api'
import {
  CURRENT_URL,
  MODULE_KINDS,
  MODULE_TYPES,
  MODULE_TYPES_URL,
  allModules,
  draftDocument,
  type ModuleTypes,
} from './documentApi'
import { server } from './server'
import { mockDrive, mockSpace, type FileItem, type Role } from './spacesApi'

// FE-5(#60) 편집기 테스트가 함께 쓰는 목 데이터와 응답 등록 도구.

export const DOCS_URL = '*/api/v1/spaces/:spaceId/handover-documents'
export const IMPORT_URL = '*/api/v1/spaces/:spaceId/handover-documents/current/import'
export const READINESS_URL = '*/api/v1/spaces/:spaceId/handover-documents/current/readiness'
export { CURRENT_URL, MODULE_TYPES_URL }

export const EDITOR_PATH = '/spaces/7/handover-document'
export const NOT_CREATED_DETAIL = '아직 인수인계서가 없습니다. 빈 문서로 시작하거나 이전 문서를 불러오세요.'

const REPEATABLE = new Set(['ROUTINE_TASK', 'ONGOING_WORK', 'ACCOUNT_ACCESS', 'CONTACT', 'DOCUMENT_LOCATION', 'CAUTION', 'ASSET', 'BUDGET'])

/** 모듈 정보 API 응답. 기본 모듈 7개(앞 7종), 업무 개요만 지울 수 없다. 주의 사항에는 안내문이 있다. */
export function editorModuleTypes(): ModuleTypes {
  return {
    checklist: [],
    modules: MODULE_TYPES.modules?.map((spec, index) => ({
      ...spec,
      defaultModule: index < 7,
      repeatable: REPEATABLE.has(spec.type ?? ''),
      deletable: spec.type !== 'OVERVIEW',
      ...(spec.type === 'CAUTION' ? { notice: '비밀번호는 적지 마세요' } : {}),
    })),
  }
}

export function mockEditorTypes() {
  server.use(http.get(MODULE_TYPES_URL, () => HttpResponse.json(editorModuleTypes())))
}

/** 기본 모듈 7개가 든 작성 중 문서 응답(version 3). 모듈 id는 m-1 … m-7. */
export function defaultDraft(overrides: Record<string, unknown> = {}) {
  return draftDocument(allModules().slice(0, 7), overrides)
}

function wireAttachments(ids: number[] | undefined, before: ViewAttachment[]): ViewAttachment[] {
  return (ids ?? []).map((id) => before.find((a) => a.itemId === id) ?? { itemId: id, kind: 'FILE', name: `파일${id}`, path: `/파일${id}`, trashed: false })
}

export interface SavedBody {
  version: number
  title: string
  modules: { id: string; type: string; data: Record<string, unknown>; attachments?: number[] }[]
  exclusions?: { itemId: number; reason: string }[]
  confirmDeletedModuleIds?: string[]
}

export interface EditorScenario {
  role?: Role
  locked?: boolean
  /** 작성 중 문서. null이면 아직 없다(404 HANDOVER_DOCUMENT_NOT_CREATED) */
  doc?: ReturnType<typeof draftDocument> | null
  /** 저장(PUT)에 줄 오류 응답. 없으면 저장이 성공한다 */
  saveError?: () => Response
  readiness?: unknown
  frozen?: { id: number; title: string; frozenAt: string; frozenReason: string; author: { name: string; withdrawn: boolean } }[]
  files?: Record<string, FileItem[]>
}

export const FROZEN_LIST = [
  { id: 31, title: '재무 인수인계서', frozenAt: '2026-12-10T05:00:00Z', frozenReason: 'HANDOVER_COMPLETED', author: { name: '김인계', withdrawn: false } },
]

/**
 * 편집기 화면이 부르는 API를 모두 등록한다: 스페이스(mockSpace), 모듈 정보, 작성 중 문서 조회·저장·생성·불러오기, 시작 전 확인, 목록, 드라이브.
 * 저장하면 version이 1 올라가고 이후 조회가 저장한 내용을 돌려준다. 받은 요청 본문은 saves·creates·imports에 쌓인다.
 */
export function mockEditor(scenario: EditorScenario = {}) {
  const { role = 'ASSIGNEE', locked = false, saveError, frozen = FROZEN_LIST } = scenario
  const state = {
    doc: scenario.doc === undefined ? defaultDraft() : scenario.doc,
    saves: [] as SavedBody[],
    creates: [] as Record<string, unknown>[],
    imports: [] as Record<string, unknown>[],
    gets: 0,
  }
  mockSpace({ role, locked })
  mockEditorTypes()
  mockDrive(scenario.files ?? {})
  server.use(
    http.get(CURRENT_URL, () => {
      state.gets += 1
      return state.doc ? HttpResponse.json(state.doc) : problem(404, 'HANDOVER_DOCUMENT_NOT_CREATED', NOT_CREATED_DETAIL)
    }),
    http.put(CURRENT_URL, async ({ request }) => {
      const body = (await request.json()) as SavedBody
      state.saves.push(body)
      if (saveError) return saveError()
      const before = state.doc
      const modules = body.modules.map((m) => ({
        id: m.id,
        type: m.type,
        data: m.data,
        attachments: wireAttachments(m.attachments, before?.modules.flatMap((x) => x.attachments) ?? []),
      }))
      state.doc = { ...(before ?? defaultDraft()), title: body.title, version: body.version + 1, modules, exclusions: [] }
      return HttpResponse.json(state.doc)
    }),
    http.get(READINESS_URL, () =>
      HttpResponse.json(
        scenario.readiness ?? { ready: true, blocking: { documentMissing: false, emptyModules: [], missingRequired: [], unexplainedFiles: [] }, warnings: [] },
      ),
    ),
    http.get(DOCS_URL, () => HttpResponse.json({ current: state.doc ? { id: 30, title: state.doc.title, updatedAt: state.doc.updatedAt } : null, frozen })),
    http.post(DOCS_URL, async ({ request }) => {
      const body = (await request.json()) as Record<string, unknown>
      state.creates.push(body)
      if (state.doc) return problem(409, 'HANDOVER_DOCUMENT_ALREADY_EXISTS', '이미 작성 중인 인수인계서가 있습니다.')
      state.doc = defaultDraft()
      return HttpResponse.json(state.doc, { status: 201 })
    }),
    http.post(IMPORT_URL, async ({ request }) => {
      const body = (await request.json()) as Record<string, unknown>
      state.imports.push(body)
      state.doc = { ...(state.doc ?? defaultDraft()), version: Number(body.version) + 1, modules: body.source === 'BLANK' ? defaultDraft().modules : allModules().slice(0, 2) }
      return HttpResponse.json(state.doc)
    }),
  )
  return state
}

export function editorModule(type: (typeof MODULE_KINDS)[number], id: string, data: Record<string, unknown> = {}, attachments: ViewAttachment[] = []): ViewModule {
  return { id, type, data, attachments }
}
