import { useMe } from '../app/auth'
import { ReauthModal, type Reauth } from '../components/ReauthModal'
import { useTransferOwner } from './api'

interface Props {
  groupId: string
  target: { userId: number; name: string }
  onClose: () => void
}

/** OWNER 양도 창. 본인 재확인(비밀번호/인증 코드)을 함께 보낸다(정책 2.3, 7.5). 성공하면 내 역할이 멤버로 바뀐다. */
export function OwnerTransferModal({ groupId, target, onClose }: Props) {
  const me = useMe()
  const transfer = useTransferOwner(groupId)

  async function submit(reauth: Reauth) {
    await transfer.mutateAsync({ userId: target.userId, reauth })
    onClose()
  }

  return (
    <ReauthModal
      title="OWNER 양도"
      description={`${target.name}님에게 OWNER를 넘겨요. 양도하면 나는 일반 멤버가 되고, 이 작업은 새 OWNER만 되돌릴 수 있어요.`}
      confirmLabel="양도 확정"
      withCode={me.data?.twoFactorEnabled ?? false}
      onSubmit={submit}
      onClose={onClose}
    />
  )
}
