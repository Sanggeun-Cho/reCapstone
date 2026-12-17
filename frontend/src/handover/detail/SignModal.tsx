import { ReauthModal, type Reauth } from '../../components/ReauthModal'
import { isStale, useRefetchHandover, useSign } from '../api'

interface Props {
  handoverId: string
  /** 2단계 인증을 켠 사용자는 코드로 재확인한다 */
  withCode: boolean
  onClose: () => void
  /** 차례가 아니거나 끝난 인계(409). 창은 닫히고 호출한 쪽이 안내를 보인다 */
  onStale: (error: unknown) => void
}

/** 서명 재확인 창(정책 5.3, 7.5). 재확인이 틀리거나 잠기면 창 안에 문구가 보인다. */
export function SignModal({ handoverId, withCode, onClose, onStale }: Props) {
  const sign = useSign(handoverId)
  const refetch = useRefetchHandover(handoverId)

  async function submit(reauth: Reauth) {
    try {
      await sign.mutateAsync(reauth)
      onClose()
    } catch (error) {
      if (!isStale(error)) throw error
      void refetch()
      onStale(error)
    }
  }

  return <ReauthModal title="서명" description="본인 확인 후 서명합니다." confirmLabel="서명" withCode={withCode} onSubmit={submit} onClose={onClose} />
}
