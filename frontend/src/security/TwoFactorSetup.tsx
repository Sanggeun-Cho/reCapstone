import { useMutation } from '@tanstack/react-query'
import { useState, type FormEvent } from 'react'
import { api } from '../api/client'
import type { components } from '../api/schema'
import { Field } from '../components/Field'
import { FormAlert } from '../components/Notices'
import { RecoveryCodes } from '../components/RecoveryCodes'
import { errorText } from '../lib/formErrors'

type SetupRes = components['schemas']['TwoFactorSetupRes']
type CodesRes = components['schemas']['TwoFactorRecoveryCodesRes']

/** 2단계 인증 설정: 등록 정보 받기 → 인증 앱의 코드로 확인 → 복구 코드를 한 번만 보여 주고 닫는다(정책 7.3). */
export function TwoFactorSetup({ onEnabled }: { onEnabled: () => void }) {
  const [code, setCode] = useState('')
  const [done, setDone] = useState(false)
  const start = useMutation({ mutationFn: () => api.post<SetupRes>('/users/me/2fa/setup') })
  const enable = useMutation({
    mutationFn: (value: string) => api.post<CodesRes>('/users/me/2fa/enable', { code: value }),
    onError: () => setCode(''),
  })

  if (done) return <p role="status">2단계 인증을 켰어요.</p>

  if (enable.isSuccess) {
    return (
      <div className="form">
        <RecoveryCodes codes={enable.data.recoveryCodes ?? []} />
        <button type="button" className="button button--primary" onClick={() => {
            // 복구 코드는 한 번만 보여 준다. 확인을 누르면 화면에서 지우고 완료를 알린다
            setDone(true)
            start.reset()
            enable.reset()
            onEnabled()
          }}
        >
          저장했어요
        </button>
      </div>
    )
  }

  if (!start.isSuccess) {
    return (
      <div className="form">
        <p>로그인할 때 비밀번호 외에 인증 앱의 코드를 한 번 더 확인해요.</p>
        {start.isError && <FormAlert>{errorText(start.error)}</FormAlert>}
        <button type="button" className="button button--primary" disabled={start.isPending} onClick={() => start.mutate()}>
          2단계 인증 설정 시작
        </button>
      </div>
    )
  }

  function submit(event: FormEvent) {
    event.preventDefault()
    enable.mutate(code.trim())
  }

  return (
    <form className="form" onSubmit={submit} noValidate>
      <p>
        인증 앱(Google Authenticator 등)에 아래 비밀키를 등록하세요. 같은 기기에 앱이 있다면{' '}
        {start.data.otpauthUri?.startsWith('otpauth://') && <a href={start.data.otpauthUri}>인증 앱에서 열기</a>}
        로 바로 등록할 수 있어요.
      </p>
      <p className="secret">{start.data.secret}</p>
      {enable.isError && <FormAlert>{errorText(enable.error)}</FormAlert>}
      <Field
        label="인증 코드"
        autoComplete="one-time-code"
        hint="앱에 표시된 6자리 코드를 입력하세요."
        value={code}
        onChange={(event) => setCode(event.target.value)}
      />
      <button type="submit" className="button button--primary" disabled={enable.isPending}>
        확인
      </button>
    </form>
  )
}
