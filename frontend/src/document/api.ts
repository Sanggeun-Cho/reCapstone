import { useQuery } from '@tanstack/react-query'
import { api } from '../api/client'
import type { components } from '../api/schema'
import { displayName } from '../lib/format'
import { spaceKey } from '../spaces/api'
import type { DocumentState, ViewDocument, ViewModule } from './types'

type Schemas = components['schemas']
export type ModuleTypes = Schemas['HandoverDocumentModuleTypesRes']
export type ModuleSpec = Schemas['HandoverDocumentModuleTypeRes']
export type FieldSpec = Schemas['HandoverDocumentFieldRes']
type CurrentRes = Schemas['HandoverDocumentCurrentRes']
type FrozenRes = Schemas['HandoverDocumentFrozenRes']

/** 모듈 종류·항목 정의. 읽기 화면은 이 정의로 표를 그린다(항목 이름·순서·선택지 라벨). */
export function useModuleTypes() {
  return useQuery({
    queryKey: ['handover-documents', 'module-types'],
    staleTime: Infinity,
    queryFn: () => api.get<ModuleTypes>('/handover-documents/module-types'),
  })
}

export interface LoadedDocument {
  document: ViewDocument
  state: DocumentState
  /** 표지 작성일 */
  date: string
  /** 문서에 기록된 인계자(고정 문서의 작성자). 작성 중 문서에는 없다 */
  assignor?: string
}

export const documentKey = (spaceId: string, which: string) => [...spaceKey(spaceId), 'document', which] as const

export function useCurrentDocument(spaceId: string) {
  return useQuery({
    queryKey: documentKey(spaceId, 'current'),
    enabled: spaceId !== '',
    queryFn: async () => toLoaded(await api.get<CurrentRes>(`/spaces/${spaceId}/handover-documents/current`)),
  })
}

export function useDocumentById(spaceId: string, documentId: string) {
  return useQuery({
    queryKey: documentKey(spaceId, documentId),
    enabled: spaceId !== '' && documentId !== '',
    queryFn: async () => toLoaded(await api.get<CurrentRes | FrozenRes>(`/spaces/${spaceId}/handover-documents/${documentId}`)),
  })
}

function isFrozen(data: CurrentRes | FrozenRes): data is FrozenRes {
  return 'snapshot' in data
}

function toLoaded(data: CurrentRes | FrozenRes): LoadedDocument {
  if (isFrozen(data)) {
    const snapshot = data.snapshot
    return {
      document: { title: data.title ?? snapshot?.title ?? '', modules: (snapshot?.modules ?? []).map(toModule) },
      // 긴급 재지정으로 고정된 문서는 "인계 없이 종료"로 표시한다(정책 9.5 제1항)
      state: data.frozenReason === 'FORCED_REASSIGNMENT' ? 'ENDED_WITHOUT_HANDOVER' : 'FROZEN',
      date: data.frozenAt ?? snapshot?.capturedAt ?? '',
      assignor: displayName(data.author?.name, data.author?.withdrawn),
    }
  }
  return {
    document: { title: data.title ?? '', modules: (data.modules ?? []).map(toModule) },
    state: 'DRAFT',
    date: data.updatedAt ?? '',
  }
}

type RawModule = Schemas['HandoverDocumentModuleRes'] | Schemas['Module']

/** 인계 스냅샷의 모듈을 읽기 화면 모양으로 바꾼다(인계 상세의 문서 보기). */
export function snapshotModules(snapshot: Schemas['DocumentSnapshot'] | undefined): ViewModule[] {
  return (snapshot?.modules ?? []).map(toModule)
}

function toModule(raw: RawModule): ViewModule {
  return {
    id: raw.id ?? '',
    type: raw.type ?? '',
    data: (raw.data ?? {}) as Record<string, unknown>,
    attachments: (raw.attachments ?? []).map((a) => ({
      itemId: a.itemId,
      kind: a.kind,
      name: a.name,
      path: a.path,
      trashed: (a as { trashed?: boolean }).trashed,
    })),
  }
}
