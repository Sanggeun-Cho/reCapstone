import type { RouteObject } from 'react-router'
import { HandoverDetailPage } from '../handover/detail/HandoverDetailPage'
import { HandoverListPage } from '../handover/list/HandoverListPage'
import { StartHandoverPage } from '../handover/start/StartHandoverPage'
import { ChatPage } from '../chat/ChatPage'
import { MobileEditGuard } from './MobileEditGuard'
import { DocumentPage } from '../document/view/DocumentPage'
import { DocumentListPage } from '../editor/DocumentListPage'
import { EditorPage } from '../editor/EditorPage'
import { AssigneePage } from '../assignee/AssigneePage'
import { SpaceDeletionPage } from '../deletion/SpaceDeletionPage'
import { FileBrowserPage } from '../files/FileBrowserPage'
import { MySpacesPage } from '../spaces/MySpacesPage'
import { SpaceHomePage } from '../spaces/SpaceHomePage'
import { SpaceLayout } from '../spaces/SpaceLayout'
import { SpaceListPage } from '../spaces/SpaceListPage'
import { TrashPage } from '../trash/TrashPage'
import { GroupDetailPage } from '../groups/GroupDetailPage'
import { GroupLayout } from '../groups/GroupLayout'
import { GroupListPage } from '../groups/GroupListPage'
import { GroupSettingsPage } from '../groups/GroupSettingsPage'
import { GroupInvitationsPage } from '../invitations/GroupInvitationsPage'
import { ReceivedInvitationsPage } from '../invitations/ReceivedInvitationsPage'
import { MemberHistoryPage } from '../members/MemberHistoryPage'
import { MembersPage } from '../members/MembersPage'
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
          { path: '/groups', element: <GroupListPage /> },
          {
            path: '/groups/:groupId',
            element: <GroupLayout />,
            children: [
              { index: true, element: <GroupDetailPage /> },
              { path: 'members', element: <MembersPage /> },
              { path: 'members/history', element: <MemberHistoryPage /> },
              { path: 'invitations', element: <GroupInvitationsPage /> },
              { path: 'spaces', element: <SpaceListPage /> },
              { path: 'settings', element: <GroupSettingsPage /> },
            ],
          },
          { path: '/invitations', element: <ReceivedInvitationsPage /> },
          { path: '/handovers/:handoverId', element: <HandoverDetailPage /> },
          { path: '/me', element: <ProfilePage /> },
          { path: '/me/security', element: <SecurityPage /> },
          { path: '/me/withdrawal', element: <WithdrawalPage /> },
          { path: '/notifications', element: <NotificationsPage /> },
          { path: '/me/spaces', element: <MySpacesPage /> },
          {
            path: '/spaces/:spaceId',
            element: <SpaceLayout />,
            children: [
              { index: true, element: <SpaceHomePage /> },
              { path: 'files', element: <FileBrowserPage /> },
              { path: 'chat', element: <ChatPage /> },
              { path: 'trash', element: <TrashPage /> },
              { path: 'assignee', element: <AssigneePage /> },
              { path: 'deletion', element: <SpaceDeletionPage /> },
              { path: 'handovers', element: <HandoverListPage /> },
              {
                path: 'handovers/new',
                element: (
                  <MobileEditGuard>
                    <StartHandoverPage />
                  </MobileEditGuard>
                ),
              },
              { path: 'handover-document', element: <EditorPage /> },
              { path: 'handover-documents', element: <DocumentListPage /> },
            ],
          },
          { path: '/spaces/:spaceId/handover-documents/:documentId', element: <DocumentPage /> },
          { path: '/spaces/:spaceId/handover-document/view', element: <DocumentPage current /> },
          { path: '*', element: <NotFoundPage /> },
        ],
      },
    ],
  },
]
