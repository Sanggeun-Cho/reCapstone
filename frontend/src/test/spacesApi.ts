import { http, HttpResponse } from 'msw'
import type { components } from '../api/schema'
import { GROUP_URL, MEMBERS_URL, groupDetail, mockSignedIn, MEMBERS } from './groupsApi'
import { server } from './server'

// FE-4(#59) 테스트가 함께 쓰는 목 데이터와 응답 등록 도구.

type Schemas = components['schemas']
export type SpaceDetail = Schemas['SpaceDetailRes']
export type FileItem = Schemas['FileItemRes']
export type TrashItem = Schemas['FileTrashItemRes']

export const SPACES_URL = '*/api/v1/groups/:groupId/spaces'
export const SPACE_URL = '*/api/v1/spaces/:spaceId'
export const ASSIGNEE_URL = '*/api/v1/spaces/:spaceId/assignee'
export const FORCED_URL = '*/api/v1/spaces/:spaceId/forced-reassignment'
export const CHANGES_URL = '*/api/v1/spaces/:spaceId/assignment-changes'
export const HANDOVERS_URL = '*/api/v1/spaces/:spaceId/handovers'
export const DELETION_REQUEST_URL = '*/api/v1/spaces/:spaceId/deletion-request'
export const APPROVE_URL = '*/api/v1/spaces/:spaceId/deletion-request/approve'
export const REJECT_URL = '*/api/v1/spaces/:spaceId/deletion-request/reject'
export const ITEMS_URL = '*/api/v1/spaces/:spaceId/items'
export const ITEM_URL = '*/api/v1/spaces/:spaceId/items/:itemId'
export const MOVE_URL = '*/api/v1/spaces/:spaceId/items/:itemId/move'
export const FOLDERS_URL = '*/api/v1/spaces/:spaceId/folders'
export const FILES_URL = '*/api/v1/spaces/:spaceId/files'
export const DOWNLOAD_URL = '*/api/v1/spaces/:spaceId/files/:itemId/download-url'
export const TRASH_URL = '*/api/v1/spaces/:spaceId/trash'
export const TRASH_ITEM_URL = '*/api/v1/spaces/:spaceId/trash/:itemId'
export const RESTORE_URL = '*/api/v1/spaces/:spaceId/trash/:itemId/restore'
export const MY_SPACES_URL = '*/api/v1/users/me/spaces'

export const SPACE_ID = 7

/** 내(ME)는 id 1이다. 아래 역할 프리셋은 OWNER·담당자 id를 이 값에 맞춘다. */
export type Role = 'OWNER' | 'ASSIGNEE' | 'RECEIVER'

const ROLE_IDS: Record<Role, { ownerId: number; assigneeId: number | null }> = {
  OWNER: { ownerId: 1, assigneeId: 2 },
  ASSIGNEE: { ownerId: 9, assigneeId: 1 },
  RECEIVER: { ownerId: 9, assigneeId: 2 },
}

export interface SpaceScenario {
  role?: Role
  /** true이면 담당자 없는 스페이스 */
  vacant?: boolean
  /** true이면 진행 중인 인계가 있다(서명 단계) */
  locked?: boolean
  name?: string
}

/**
 * 스페이스 화면이 공통으로 부르는 API를 등록한다: 로그인(ME id 1), 스페이스 상세, 그룹(OWNER 판정), 인계 기록(잠금 판정), 그룹 멤버.
 * 상세 응답은 detail 함수로 바꿔 상태가 변하는 흐름을 흉내 낸다.
 */
export function mockSpace(scenario: SpaceScenario = {}) {
  const { role = 'OWNER', vacant = false, locked = false, name = '재무 스페이스' } = scenario
  const { ownerId, assigneeId } = ROLE_IDS[role]
  const state = {
    name,
    assignee: vacant || assigneeId === null ? null : { id: assigneeId, name: assigneeId === 1 ? '조상근' : '김인계' },
    locked,
  }
  mockSignedIn()
  server.use(
    http.get(SPACE_URL, () =>
      HttpResponse.json({
        id: SPACE_ID,
        name: state.name,
        group: { id: 1, name: '재무팀' },
        ...(state.assignee ? { assignee: state.assignee } : {}),
      }),
    ),
    http.get(GROUP_URL, () => HttpResponse.json(groupDetail({ owner: { id: ownerId, name: ownerId === 1 ? '조상근' : '박관리' } }))),
    http.get(HANDOVERS_URL, () =>
      HttpResponse.json({
        content: state.locked
          ? [{ id: 5, status: 'RECEIVER_TURN', startedAt: '2026-12-10T00:00:00Z', expiresAt: '2026-12-24T00:00:00Z' }]
          : [{ id: 4, status: 'COMPLETED', startedAt: '2026-11-01T00:00:00Z', endedAt: '2026-11-03T00:00:00Z' }],
        page: 1,
        size: 1,
        totalElements: 1,
        totalPages: 1,
      }),
    ),
    http.get(MEMBERS_URL, () => HttpResponse.json(MEMBERS)),
  )
  return state
}

export function file(id: number, name: string, overrides: Partial<FileItem> = {}): FileItem {
  return {
    id,
    type: 'FILE',
    name,
    size: 2048,
    contentType: 'application/pdf',
    inlineViewable: true,
    uploaderName: '김인계',
    uploaderWithdrawn: false,
    createdAt: '2026-12-05T03:00:00Z',
    ...overrides,
  }
}

export function folder(id: number, name: string, overrides: Partial<FileItem> = {}): FileItem {
  return { id, type: 'FOLDER', name, uploaderName: '김인계', uploaderWithdrawn: false, createdAt: '2026-12-04T03:00:00Z', ...overrides }
}

export function trashItem(id: number, name: string, overrides: Partial<TrashItem> = {}): TrashItem {
  return {
    id,
    type: 'FILE',
    name,
    originalPath: '/',
    trashedAt: '2026-12-10T03:00:00Z',
    purgeAt: '2027-01-09T03:00:00Z',
    ...overrides,
  }
}

/**
 * 파일 화면이 부르는 목록·상세 API를 등록한다. tree는 폴더 id(최상위는 '') → 그 폴더의 항목들이다.
 * 반환한 tree를 고치면 이후 응답이 바뀌므로, 삭제·이동·이름 변경 응답 핸들러에서 같이 고친다.
 */
export function mockDrive(initial: Record<string, FileItem[]>) {
  const tree: Record<string, FileItem[]> = structuredClone(initial)
  const findParent = (id: number): string | undefined =>
    Object.keys(tree).find((key) => tree[key]?.some((item) => item.id === id))
  const find = (id: number) => Object.values(tree).flat().find((item) => item.id === id)
  const pathOf = (id: number): { id: number; name: string }[] => {
    const parent = findParent(id)
    if (parent === undefined || parent === '') return []
    const parentItem = find(Number(parent))
    return [...pathOf(Number(parent)), { id: Number(parent), name: parentItem?.name ?? '' }]
  }
  server.use(
    http.get(ITEMS_URL, ({ request }) => HttpResponse.json(tree[new URL(request.url).searchParams.get('folderId') ?? ''] ?? [])),
    http.get(ITEM_URL, ({ params }) => {
      const id = Number(params.itemId)
      const item = find(id)
      if (!item) return new HttpResponse(null, { status: 404 })
      const parent = findParent(id)
      return HttpResponse.json({ item, ...(parent ? { parentId: Number(parent) } : {}), path: pathOf(id) })
    }),
  )
  return {
    tree,
    remove(id: number) {
      const key = findParent(id)
      if (key !== undefined) tree[key] = (tree[key] ?? []).filter((item) => item.id !== id)
    },
    add(folderKey: string, item: FileItem) {
      tree[folderKey] = [...(tree[folderKey] ?? []), item]
    },
    rename(id: number, name: string) {
      const item = find(id)
      if (item) item.name = name
    },
    move(id: number, targetKey: string) {
      const item = find(id)
      if (!item) return
      this.remove(id)
      this.add(targetKey, item)
    },
  }
}
