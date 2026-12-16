import type { RouteObject } from 'react-router'
import { AppShell } from './AppShell'
import { RequireAuth } from './RequireAuth'
import { DesignShowcase } from '../pages/DesignShowcase'

// Red 단계 자리. Green에서 각 경로의 자리 화면을 채운다.
export const routes: RouteObject[] = [
  { path: '/login', element: null },
  { path: '/_design', element: <DesignShowcase /> },
  {
    element: <RequireAuth />,
    children: [{ element: <AppShell />, children: [
          { index: true, element: null },
          { path: '/groups', element: null },
        ] }],
  },
]
