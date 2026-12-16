import { useQueryClient } from '@tanstack/react-query'
import { meQueryKey, useMe } from '../app/auth'
import { ErrorState } from '../components/QueryState'
import { Skeleton } from '../components/Notices'
import { MeTabs } from '../me/MeTabs'
import { PasswordChange } from './PasswordChange'
import { Sessions } from './Sessions'
import { TwoFactorManage } from './TwoFactorManage'
import { TwoFactorSetup } from './TwoFactorSetup'

/** 보안: 2단계 인증, 비밀번호 변경, 로그인한 기기(세션). */
export function SecurityPage() {
  const me = useMe()
  const queryClient = useQueryClient()
  const refreshMe = () => void queryClient.invalidateQueries({ queryKey: meQueryKey })
  return (
    <section>
      <h1 className="page-title">보안</h1>
      <MeTabs />
      {me.isPending ? (
        <Skeleton label="보안 설정을 불러오는 중" />
      ) : me.isError ? (
        <ErrorState error={me.error} onRetry={() => void me.refetch()} />
      ) : (
        <>
          <div className="me-section">
            <h2 className="sheet__title">2단계 인증</h2>
            {me.data.twoFactorEnabled ? (
              <TwoFactorManage canDisable={me.data.role !== 'OPERATOR'} onChanged={refreshMe} />
            ) : (
              <TwoFactorSetup onEnabled={refreshMe} />
            )}
          </div>
          <div className="me-section">
            <h2 className="sheet__title">비밀번호</h2>
            <PasswordChange />
          </div>
          <div className="me-section">
            <h2 className="sheet__title">로그인한 기기</h2>
            <Sessions />
          </div>
        </>
      )}
    </section>
  )
}
