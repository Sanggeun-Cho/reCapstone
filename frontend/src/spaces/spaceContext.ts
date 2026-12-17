import { useOutletContext } from 'react-router'
import type { SpaceDetail } from './api'

export interface SpaceContext {
  spaceId: string
  space: SpaceDetail
  groupId: string
  /** 이 스페이스 그룹의 OWNER인지 */
  isOwner: boolean
  /** 현재 담당자인지 */
  isAssignee: boolean
  /** 인계가 진행 중인지. 쓰기를 모두 막는다 */
  locked: boolean
}

/** SpaceLayout이 내려 주는 스페이스와 내 역할. */
export function useSpaceContext() {
  return useOutletContext<SpaceContext>()
}
