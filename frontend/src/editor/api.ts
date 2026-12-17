import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { api } from '../api/client'
import type { components } from '../api/schema'
import { documentKey } from '../document/api'
import type { CurrentDoc } from './model'

type Schemas = components['schemas']
export type DocumentList = Schemas['HandoverDocumentListRes']
export type FrozenSummary = Schemas['HandoverDocumentFrozenSummaryRes']
export type Readiness = Schemas['HandoverDocumentReadinessRes']

export interface SaveBody {
  version: number
  title: string
  modules: { id: string; type: string; data: Record<string, unknown>; attachments: number[] }[]
  exclusions: { itemId: number; reason: string }[]
  confirmDeletedModuleIds: string[]
}

export interface SourceBody {
  source: 'BLANK' | 'IMPORT'
  sourceDocumentId?: number
}

const base = (spaceId: string) => `/spaces/${spaceId}/handover-documents`
/** 편집기가 읽는 작성 중 문서. 읽기 화면의 'current'와 키를 나눠, 편집 중인 값이 읽기 화면 캐시를 건드리지 않게 한다 */
export const editorKey = (spaceId: string) => [...documentKey(spaceId, 'editor')] as const
const listKey = (spaceId: string) => [...documentKey(spaceId, 'list')] as const

/** 작성 중 문서(version 포함). 없으면 404 HANDOVER_DOCUMENT_NOT_CREATED. 편집 중 값이 덮이지 않게 창 포커스로 다시 받지 않는다. */
export function useEditorDocument(spaceId: string) {
  return useQuery({
    queryKey: editorKey(spaceId),
    refetchOnWindowFocus: false,
    queryFn: () => api.get<CurrentDoc>(`${base(spaceId)}/current`),
  })
}

export function useDocumentList(spaceId: string) {
  return useQuery({ queryKey: listKey(spaceId), queryFn: () => api.get<DocumentList>(base(spaceId)) })
}

/** 문서가 바뀐 뒤 읽기 화면·목록이 새로 받도록 낡게 만든다. */
function useAfterChange(spaceId: string) {
  const client = useQueryClient()
  return (doc: CurrentDoc) => {
    client.setQueryData(editorKey(spaceId), doc)
    void client.invalidateQueries({ queryKey: documentKey(spaceId, 'current') })
    void client.invalidateQueries({ queryKey: listKey(spaceId) })
  }
}

/** 새로 만들기: 작성 중 문서가 없을 때만 된다(있으면 409). */
export function useCreateDocument(spaceId: string) {
  const after = useAfterChange(spaceId)
  return useMutation({ mutationFn: (body: SourceBody) => api.post<CurrentDoc>(base(spaceId), body), onSuccess: after })
}

export function useSaveDocument(spaceId: string) {
  const after = useAfterChange(spaceId)
  return useMutation({ mutationFn: (body: SaveBody) => api.put<CurrentDoc>(`${base(spaceId)}/current`, body), onSuccess: after })
}

/** 불러오기·초기화: 있는 작성 중 문서의 내용을 바꾼다(제목은 유지). */
export function useImportDocument(spaceId: string) {
  const after = useAfterChange(spaceId)
  return useMutation({
    mutationFn: (body: SourceBody & { version: number; confirmDeletedModuleIds: string[] }) => api.post<CurrentDoc>(`${base(spaceId)}/current/import`, body),
    onSuccess: after,
  })
}

/** 시작 전 확인은 저장된 문서 기준이다. 열 때마다 새로 받는다. */
export function useReadiness(spaceId: string) {
  return useQuery({
    queryKey: [...documentKey(spaceId, 'readiness')],
    refetchOnMount: 'always',
    queryFn: () => api.get<Readiness>(`${base(spaceId)}/current/readiness`),
  })
}
