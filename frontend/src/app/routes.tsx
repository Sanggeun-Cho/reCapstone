import type { RouteObject } from 'react-router'
import { DashboardPage } from '../dashboard/DashboardPage'
import { LoginPage } from '../login/LoginPage'
import { ProfilePage } from '../me/ProfilePage'
import { WithdrawalPage } from '../me/WithdrawalPage'
import { NotificationsPage } from '../notifications/NotificationsPage'
import { OperatorSetupPage } from '../operator/OperatorSetupPage'
import { PasswordResetConfirmPage } from '../reset/PasswordResetConfirmPage'
import { PasswordResetPage } from '../reset/PasswordResetPage'
import { SecurityPage } from '../security/SecurityPage'
import { SignupPage } from '../signup/SignupPage'
import { VerifyEmailPage } from '../verify/VerifyEmailPage'
import { DesignShowcase } from '../pages/DesignShowcase'
import { NotFoundPage } from '../pages/NotFoundPage'
import { Placeholder } from '../pages/Placeholder'
import { AppShell } from './AppShell'
import { MobileEditGuard } from './MobileEditGuard'
import { RequireAuth } from './RequireAuth'

// 경로 틀. 각 화면은 이후 FE 이슈가 자리(Placeholder)를 바꿔 채운다.
export const routes: RouteObject[] = [
  { path: '/login', element: <LoginPage /> },
  { path: '/signup', element: <SignupPage /> },
  { path: '/verify-email', element: <VerifyEmailPage /> },
  { path: '/password-reset', element: <PasswordResetPage /> },
  { path: '/password-reset/confirm', element: <PasswordResetConfirmPage /> },
  // 백엔드 재설정 메일은 /reset-password?token= 으로 링크한다. 같은 화면을 연다
  { path: '/reset-password', element: <PasswordResetConfirmPage /> },
  { path: '/operator-setup', element: <OperatorSetupPage /> },
  // 디자인 쇼케이스는 로그인 없이 연다(백엔드 없이 디자인 확인)
  { path: '/_design', element: <DesignShowcase /> },
  {
    element: <RequireAuth />,
    children: [
      // 운영자 화면은 앱 틀을 쓰지 않는다. FE-9 (#64)가 채운다
      { path: '/admin/*', element: <Placeholder title="운영자 화면" issue="FE-9 (#64)" /> },
      {
        element: <AppShell />,
        children: [
          { index: true, element: <DashboardPage /> },
          { path: '/groups', element: <Placeholder title="그룹" issue="FE-3 (#58)" /> },
          // 알림·대시보드가 이동하는 화면. 각 FE 이슈가 자리를 채운다
          { path: '/groups/:groupId', element: <Placeholder title="그룹 상세" issue="FE-3 (#58)" /> },
          { path: '/invitations', element: <Placeholder title="받은 초대" issue="FE-3 (#58)" /> },
          { path: '/handovers/:handoverId', element: <Placeholder title="인계 상세" issue="FE-7 (#62)" /> },
          { path: '/me', element: <ProfilePage /> },
          { path: '/me/security', element: <SecurityPage /> },
          { path: '/me/withdrawal', element: <WithdrawalPage /> },
          { path: '/notifications', element: <NotificationsPage /> },
          { path: '/spaces/:spaceId', element: <Placeholder title="스페이스" issue="FE-4 (#59)" /> },
          {
            path: '/spaces/:spaceId/document/edit',
            element: (
              <MobileEditGuard>
                <Placeholder title="인수인계서 편집" issue="FE-5 (#60)" />
              </MobileEditGuard>
            ),
          },
          { path: '*', element: <NotFoundPage /> },
        ],
      },
    ],
  },
]
