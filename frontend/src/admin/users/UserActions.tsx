import { useState } from 'react'
import type { components } from '../../api/schema'
import { ActionModal, type ActionInput } from '../common/ActionModal'
import { useOperatorAction } from '../common/useOperatorAction'

type Detail = components['schemas']['OperatorUserDetailRes']
type Kind = 'suspend' | 'release' | 'reset'

const ACTIONS: Record<Kind, { title: string; confirm: string; path: string; done?: string }> = {
  suspend: { title: '회원 정지', confirm: '정지', path: 'suspension' },
  release: { title: '정지 해제', confirm: '해제', path: 'suspension/release' },
  reset: { title: '2단계 인증 초기화', confirm: '초기화', path: 'two-factor/reset', done: '2단계 인증을 초기화했어요.' },
}

/** 회원 상세의 운영 작업 버튼과 공용 모달(정책 10.7 제6항, 10.8). */
export function UserActions({ user, onDone }: { user: Detail; onDone: (notice: string | null) => void }) {
  const [kind, setKind] = useState<Kind | null>(null)
  const run = useOperatorAction()
  const active = kind ? ACTIONS[kind] : null

  async function submit(input: ActionInput) {
    if (!active) return
    await run('post', `/users/${user.id}/${active.path}`, input)
    onDone(active.done ?? null)
    setKind(null)
  }

  return (
    <div className="form__actions">
      {user.status === 'ACTIVE' &&
        (user.suspended ? (
          <button type="button" className="button button--secondary" onClick={() => setKind('release')}>
            정지 해제
          </button>
        ) : (
          <button type="button" className="button button--danger" onClick={() => setKind('suspend')}>
            정지
          </button>
        ))}
      {user.twoFactorEnabled && (
        <button type="button" className="button button--secondary" onClick={() => setKind('reset')}>
          2단계 인증 초기화
        </button>
      )}
      {active && <ActionModal title={active.title} confirmLabel={active.confirm} onSubmit={submit} onClose={() => setKind(null)} />}
    </div>
  )
}
