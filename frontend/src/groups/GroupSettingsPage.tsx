import { useState } from 'react'
import { MobileEditGuard } from '../app/MobileEditGuard'
import { DeleteGroupModal } from './DeleteGroupModal'
import { useGroupContext } from './groupContext'

/** 그룹 설정: 삭제. 파괴적 동작이라 OWNER에게만 보이고 모바일에서는 PC 안내로 막는다. */
export function GroupSettingsPage() {
  const { isOwner, group } = useGroupContext()
  const [deleting, setDeleting] = useState(false)

  if (!isOwner) return <p className="notice">그룹 설정은 OWNER만 바꿀 수 있어요.</p>
  return (
    <MobileEditGuard>
      <section className="sheet group-danger" aria-labelledby="group-danger">
        <h2 id="group-danger" className="sheet__title">
          그룹 삭제
        </h2>
        <p>삭제하면 그룹과 모든 스페이스에 즉시 접근할 수 없게 되고, 30일 보관한 뒤 영구 삭제돼요. 보관 중에는 운영자가 복구할 수 있어요. 진행 중인 인계가 있으면 삭제할 수 없어요.</p>
        <div className="form__actions">
          <button type="button" className="button button--danger" onClick={() => setDeleting(true)}>
            그룹 삭제
          </button>
        </div>
      </section>
      {deleting && <DeleteGroupModal groupId={String(group.id)} groupName={group.name ?? ''} onClose={() => setDeleting(false)} />}
    </MobileEditGuard>
  )
}
