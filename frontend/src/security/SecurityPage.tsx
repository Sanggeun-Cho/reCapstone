import { useQueryClient } from '@tanstack/react-query'
import { meQueryKey, useMe } from '../app/auth'
import { ErrorState } from '../components/QueryState'
import { Skeleton } from '../components/Notices'
import { MeTabs } from '../me/MeTabs'
import { PasswordChange } from './PasswordChange'
import { Sessions } from './Sessions'
import { sessionsKey } from './sessionsKey'
import { TwoFactorManage } from './TwoFactorManage'
import { TwoFactorSetup } from './TwoFactorSetup'

/** 보안: 2단계 인증, 비밀번호 변경, 로그인한 기기(세션). */
export function SecurityPage() {
  const me = useMe()
  const queryClient = useQueryClient()
  const refreshMe = () => {
    void queryClient.invalidateQueries({ queryKey: meQueryKey })
    // 2단계 인증을 켜거나 끄면 서버가 다른 기기의 세션을 정리하므로 목록도 다시 받는다
    void queryClient.invalidateQueries({ queryKey: sessionsKey })
  }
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
          {/* 2단계 인증을 등록하기 전의 운영자 세션은 등록만 쓸 수 있다(정책 10.2 제2항). 그 밖의 호출은 서버가 403으로 막는다 */}
          {(me.data.role !== 'OPERATOR' || me.data.twoFactorEnabled) && (
            <>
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
        </>
      )}
    </section>
  )
}
