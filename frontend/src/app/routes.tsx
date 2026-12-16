import type { RouteObject } from 'react-router'
import { DesignShowcase } from '../pages/DesignShowcase'
import { LoginPage } from '../pages/LoginPage'
import { NotFoundPage } from '../pages/NotFoundPage'
import { Placeholder } from '../pages/Placeholder'
import { AppShell } from './AppShell'
import { MobileEditGuard } from './MobileEditGuard'
import { RequireAuth } from './RequireAuth'

// 경로 틀. 각 화면은 이후 FE 이슈가 자리(Placeholder)를 바꿔 채운다.
export const routes: RouteObject[] = [
  { path: '/login', element: <LoginPage /> },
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
          { index: true, element: <Placeholder title="대시보드" issue="FE-2 (#57)" /> },
          { path: '/groups', element: <Placeholder title="그룹" issue="FE-3 (#58)" /> },
          { path: '/notifications', element: <Placeholder title="알림" issue="FE-2 (#57)" /> },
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
