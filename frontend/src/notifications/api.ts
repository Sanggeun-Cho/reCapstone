import { useInfiniteQuery, useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { ApiError, api } from '../api/client'
import type { components } from '../api/schema'

export type NotificationRes = components['schemas']['NotificationRes']
type NotificationPage = components['schemas']['PageCursorResNotificationRes']

/** 알림 캐시의 뿌리 키. 이 키로 무효화하면 목록·최근·안 읽은 수가 모두 다시 불러와진다. */
export const notificationsKey = ['notifications'] as const
const unreadCountKey = [...notificationsKey, 'unread-count'] as const
const recentKey = [...notificationsKey, 'recent'] as const
const listKey = [...notificationsKey, 'list'] as const

export const PAGE_SIZE = 20
export const RECENT_SIZE = 5

/** 안 읽은 알림 수. 헤더 배지와 대시보드가 함께 쓴다. 1분마다 다시 불러온다(실시간 알림은 범위 밖). */
export function useUnreadCount() {
  return useQuery({
    queryKey: unreadCountKey,
    queryFn: async () => (await api.get<components['schemas']['NotificationUnreadCountRes']>('/notifications/unread-count')).count ?? 0,
    refetchInterval: 60_000,
  })
}

/** 최신 알림 5건. 헤더 드롭다운과 대시보드 카드가 함께 쓴다. */
export function useRecentNotifications(enabled = true) {
  return useQuery({
    queryKey: recentKey,
    queryFn: async () => (await api.get<NotificationPage>(`/notifications?size=${RECENT_SIZE}`)).items ?? [],
    enabled,
  })
}

/** 알림 목록 전체(커서 페이징). 다음 페이지는 앞 페이지 마지막에서 이어 붙는다. */
export function useNotificationList() {
  return useInfiniteQuery({
    queryKey: listKey,
    initialPageParam: undefined as number | undefined,
    queryFn: ({ pageParam }) => api.get<NotificationPage>(`/notifications?size=${PAGE_SIZE}${pageParam === undefined ? '' : `&cursor=${pageParam}`}`),
    getNextPageParam: (last) => last.nextCursor ?? undefined,
  })
}

/** 이미 정리되었거나 없는 알림(404)은 오류가 아니라 목록이 낡았다는 신호다. */
export function isNotificationGone(error: unknown): boolean {
  return error instanceof ApiError && error.status === 404 && error.code === 'NOTIFICATION_NOT_FOUND'
}

export function useMarkRead() {
  const queryClient = useQueryClient()
  const refresh = () => queryClient.invalidateQueries({ queryKey: notificationsKey })
  return useMutation({
    mutationFn: (id: number) => api.post<void>(`/notifications/${id}/read`),
    onSuccess: refresh,
    onError: (error) => {
      if (isNotificationGone(error)) void refresh()
    },
  })
}

export function useMarkAllRead() {
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: () => api.post<void>('/notifications/read-all'),
    onSuccess: () => queryClient.invalidateQueries({ queryKey: notificationsKey }),
  })
}
