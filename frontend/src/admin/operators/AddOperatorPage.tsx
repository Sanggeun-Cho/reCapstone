import { useState, type FormEvent } from 'react'
import { Field } from '../../components/Field'
import { FormStatus } from '../../components/Notices'
import { ActionModal, type ActionInput } from '../common/ActionModal'
import { useOperatorAction } from '../common/useOperatorAction'

/** 운영자 추가: 이메일·이름을 적고 사유·재확인으로 확정한다. 추가한 이메일로 비밀번호 설정 링크가 간다(정책 10.3). */
export function AddOperatorPage() {
  const [email, setEmail] = useState('')
  const [name, setName] = useState('')
  const [errors, setErrors] = useState<{ email?: string; name?: string }>({})
  const [open, setOpen] = useState(false)
  const [done, setDone] = useState<string | null>(null)
  const run = useOperatorAction()

  function start(event: FormEvent) {
    event.preventDefault()
    const next: { email?: string; name?: string } = {}
    if (!email.trim()) next.email = '이메일을 입력해 주세요.'
    if (!name.trim()) next.name = '이름을 입력해 주세요.'
    setErrors(next)
    setDone(null)
    if (!next.email && !next.name) setOpen(true)
  }

  async function submit(input: ActionInput) {
    const added = email.trim()
    await run('post', '/operators', input, { email: added, name: name.trim() })
    setDone(`${added}로 비밀번호 설정 링크를 보냈어요.`)
    setEmail('')
    setName('')
    setOpen(false)
  }

  return (
    <>
      <h1 className="page-title">운영자 추가</h1>
      {done && <FormStatus>{done}</FormStatus>}
      <form className="form" onSubmit={start} noValidate>
        <Field label="이메일" type="email" maxLength={254} value={email} onChange={(event) => setEmail(event.target.value)} error={errors.email} />
        <Field label="이름" maxLength={50} value={name} onChange={(event) => setName(event.target.value)} error={errors.name} />
        <div className="form__actions">
          <button type="submit" className="button button--primary">
            운영자 추가
          </button>
        </div>
      </form>
      {open && <ActionModal title="운영자 추가" confirmLabel="추가" onSubmit={submit} onClose={() => setOpen(false)} />}
    </>
  )
}
