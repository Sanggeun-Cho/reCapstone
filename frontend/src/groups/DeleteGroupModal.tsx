import { useQueryClient } from '@tanstack/react-query'
import { useState } from 'react'
import { useNavigate } from 'react-router'
import { api } from '../api/client'
import { useMe } from '../app/auth'
import { Field } from '../components/Field'
import { ReauthModal, type Reauth } from '../components/ReauthModal'
import { groupsKey } from './api'

interface Props {
  groupId: string
  groupName: string
  onClose: () => void
}

/** 그룹 삭제 창: 그룹 이름을 그대로 입력해야 제출할 수 있고, 본인 재확인(비밀번호/인증 코드)을 함께 보낸다(정책 2.6, 7.5). */
export function DeleteGroupModal({ groupId, groupName, onClose }: Props) {
  const me = useMe()
  const client = useQueryClient()
  const navigate = useNavigate()
  const [confirmName, setConfirmName] = useState('')

  async function remove(reauth: Reauth) {
    await api.post(`/groups/${groupId}/deletion`, { confirmName, reauth })
    await client.invalidateQueries({ queryKey: groupsKey })
    void navigate('/groups')
  }

  return (
    <ReauthModal
      title="그룹 삭제"
      description="삭제를 확정하려면 그룹 이름을 그대로 입력하고 본인 확인을 해 주세요."
      confirmLabel="삭제 확정"
      withCode={me.data?.twoFactorEnabled ?? false}
      canSubmit={confirmName.trim() === groupName}
      onSubmit={remove}
      onClose={onClose}
    >
      <Field label="그룹 이름 입력" hint={`"${groupName}"`} autoComplete="off" value={confirmName} onChange={(event) => setConfirmName(event.target.value)} />
    </ReauthModal>
  )
}
