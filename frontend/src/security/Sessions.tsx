import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { api } from '../api/client'
import type { components } from '../api/schema'
import { FormAlert, Skeleton } from '../components/Notices'
import { ErrorState } from '../components/QueryState'
import { formatKst } from '../lib/format'
import { errorText } from '../lib/formErrors'
import { sessionsKey } from './sessionsKey'

type Session = components['schemas']['SessionDetailRes']


/** 로그인한 기기 목록. 현재 기기는 "이 기기"로 표시하고, 다른 기기는 하나씩 또는 한꺼번에 종료한다(정책 7.4). */
export function Sessions() {
  const queryClient = useQueryClient()
  const sessions = useQuery({ queryKey: sessionsKey, queryFn: () => api.get<Session[]>('/auth/sessions') })
  const refresh = () => queryClient.invalidateQueries({ queryKey: sessionsKey })
  const endOne = useMutation({
    mutationFn: (id: string) => api.delete(`/auth/sessions/${encodeURIComponent(id)}`),
    onSuccess: refresh,
  })
  const endOthers = useMutation({
    mutationFn: () => api.delete('/auth/sessions'),
    onSuccess: refresh,
  })
  const busy = endOne.isPending || endOthers.isPending

  if (sessions.isPending) return <Skeleton label="로그인한 기기를 불러오는 중" />
  if (sessions.isError) return <ErrorState error={sessions.error} onRetry={() => void sessions.refetch()} />

  const hasOthers = sessions.data.some((session) => !session.current)
  const error = endOne.error ?? endOthers.error
  return (
    <div className="form">
      {error && <FormAlert>{errorText(error)}</FormAlert>}
      <ul className="session-list">
        {sessions.data.map((session) => (
          <li key={session.id}>
            <span className="session-list__meta">
              <span className="session-list__device">
                {session.device}
                {session.current && <span className="badge">이 기기</span>}
              </span>
              {session.createdAt && <span>로그인 {formatKst(session.createdAt)}</span>}
              {session.lastUsedAt && <span>마지막 사용 {formatKst(session.lastUsedAt)}</span>}
            </span>
            {!session.current && (
              <button
                type="button"
                className="button button--secondary"
                disabled={busy}
                aria-label={`${session.device ?? '알 수 없는 기기'} 세션 종료`}
                onClick={() => {
                  if (!session.id) return
                  endOthers.reset()
                  endOne.mutate(session.id)
                }}
              >
                종료
              </button>
            )}
          </li>
        ))}
      </ul>
      {hasOthers && (
        <div className="form__actions">
          <button type="button" className="button button--danger" disabled={busy}
            onClick={() => {
              endOne.reset()
              endOthers.mutate()
            }}>
            다른 기기 모두 종료
          </button>
        </div>
      )}
    </div>
  )
}
