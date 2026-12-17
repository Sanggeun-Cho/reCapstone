import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { api, ApiError } from '../api/client'
import type { components } from '../api/schema'
import { spaceKey } from '../spaces/api'

type Schemas = components['schemas']
export type DriveItem = Schemas['FileItemRes']
export type ItemDetail = Schemas['FileDetailRes']
export type TrashItem = Schemas['FileTrashItemRes']
export type UploadResult = Schemas['FileUploadRes']

const itemsKey = (spaceId: string) => [...spaceKey(spaceId), 'items'] as const

/** 폴더 내용. folderId가 null이면 최상위. */
export function useItems(spaceId: string, folderId: string | null) {
  return useQuery({
    queryKey: [...itemsKey(spaceId), folderId ?? ''],
    queryFn: () => api.get<DriveItem[]>(`/spaces/${spaceId}/items${folderId ? `?folderId=${folderId}` : ''}`),
  })
}

/** 현재 폴더의 상세(상위 경로 포함). 최상위에서는 부르지 않는다. */
export function useFolderDetail(spaceId: string, folderId: string | null) {
  return useQuery({
    queryKey: [...spaceKey(spaceId), 'folder', folderId ?? ''],
    enabled: folderId !== null,
    queryFn: () => api.get<ItemDetail>(`/spaces/${spaceId}/items/${folderId}`),
  })
}

/** 파일·휴지통 화면만 다시 받는다(스페이스 상세·인계 잠금은 그대로 둔다). */
function useRefreshItems(spaceId: string) {
  const client = useQueryClient()
  return () =>
    Promise.all([
      client.invalidateQueries({ queryKey: itemsKey(spaceId) }),
      client.invalidateQueries({ queryKey: [...spaceKey(spaceId), 'folder'] }),
      client.invalidateQueries({ queryKey: [...spaceKey(spaceId), 'trash'] }),
    ])
}

export function useCreateFolder(spaceId: string, parentId: string | null) {
  const refresh = useRefreshItems(spaceId)
  return useMutation({
    mutationFn: (name: string) => api.post(`/spaces/${spaceId}/folders`, { name, ...(parentId ? { parentId: Number(parentId) } : {}) }),
    onSuccess: refresh,
  })
}

export function useRenameItem(spaceId: string, itemId: number) {
  const refresh = useRefreshItems(spaceId)
  return useMutation({ mutationFn: (name: string) => api.patch(`/spaces/${spaceId}/items/${itemId}`, { name }), onSuccess: refresh })
}

/** targetFolderId가 null이면 최상위로 옮긴다. */
export function useMoveItem(spaceId: string, itemId: number) {
  const refresh = useRefreshItems(spaceId)
  return useMutation({
    mutationFn: (targetFolderId: number | null) => api.post(`/spaces/${spaceId}/items/${itemId}/move`, targetFolderId === null ? {} : { targetFolderId }),
    onSuccess: refresh,
  })
}

export function useTrashItem(spaceId: string) {
  const refresh = useRefreshItems(spaceId)
  return useMutation({ mutationFn: (itemId: number) => api.delete(`/spaces/${spaceId}/items/${itemId}`), onSuccess: refresh })
}

export type OnConflict = 'RENAME' | 'REPLACE'

export function useUpload(spaceId: string, folderId: string | null) {
  const refresh = useRefreshItems(spaceId)
  return useMutation({
    mutationFn: ({ files, onConflict }: { files: File[]; onConflict?: OnConflict }) => {
      const form = new FormData()
      for (const file of files) form.append('files', file, file.name)
      const query = new URLSearchParams()
      if (folderId) query.set('folderId', folderId)
      if (onConflict) query.set('onConflict', onConflict)
      const suffix = query.size > 0 ? `?${query.toString()}` : ''
      return api.post<UploadResult>(`/spaces/${spaceId}/files${suffix}`, form)
    },
    onSuccess: refresh,
  })
}

/** 열람(INLINE)은 바로 열 수 없는 파일이면 내려받기로 바꿔 새 창으로 연다. */
export function useOpenFile(spaceId: string) {
  return useMutation({
    mutationFn: async ({ itemId, inline }: { itemId: number; inline: boolean }) => {
      const request = (disposition: 'INLINE' | 'ATTACHMENT') =>
        api.post<Schemas['FileDownloadUrlRes']>(`/spaces/${spaceId}/files/${itemId}/download-url`, { disposition })
      let result: Schemas['FileDownloadUrlRes']
      try {
        result = await request(inline ? 'INLINE' : 'ATTACHMENT')
      } catch (error) {
        if (!inline || !(error instanceof ApiError) || error.code !== 'INLINE_NOT_ALLOWED') throw error
        result = await request('ATTACHMENT')
      }
      if (result.url) window.open(result.url, '_blank', 'noopener')
    },
  })
}

// --- 휴지통 ---

const trashKey = (spaceId: string) => [...spaceKey(spaceId), 'trash'] as const

export function useTrash(spaceId: string, enabled: boolean) {
  return useQuery({ queryKey: trashKey(spaceId), enabled, queryFn: () => api.get<TrashItem[]>(`/spaces/${spaceId}/trash`) })
}

export function useRestoreItem(spaceId: string) {
  const refresh = useRefreshItems(spaceId)
  return useMutation({
    mutationFn: (itemId: number) => api.post<Schemas['FileRestoreRes']>(`/spaces/${spaceId}/trash/${itemId}/restore`),
    onSuccess: refresh,
  })
}

export function usePurgeItem(spaceId: string) {
  const refresh = useRefreshItems(spaceId)
  return useMutation({ mutationFn: (itemId: number) => api.delete(`/spaces/${spaceId}/trash/${itemId}`), onSuccess: refresh })
}

export function useEmptyTrash(spaceId: string) {
  const refresh = useRefreshItems(spaceId)
  return useMutation({ mutationFn: () => api.delete(`/spaces/${spaceId}/trash`), onSuccess: refresh })
}
