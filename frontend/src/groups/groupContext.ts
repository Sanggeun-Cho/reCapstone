import { useOutletContext } from 'react-router'
import type { GroupDetail } from './api'

export interface GroupContext {
  groupId: string
  group: GroupDetail
  /** 내 역할. 응답에 역할 필드가 없어 owner.id와 내 id를 비교한다 */
  isOwner: boolean
  myId: number | undefined
}

/** GroupLayout이 내려 주는 그룹과 내 역할. */
export function useGroupContext() {
  return useOutletContext<GroupContext>()
}
