import { useMutation, useQueryClient } from '@tanstack/react-query'
import { useState, type FormEvent } from 'react'
import { api } from '../api/client'
import { meQueryKey, useMe, type Me } from '../app/auth'
import { ErrorState } from '../components/QueryState'
import { Field } from '../components/Field'
import { FormAlert, FormStatus, Skeleton } from '../components/Notices'
import { errorText, fieldErrorsOf, needsAlert } from '../lib/formErrors'
import { MeTabs } from './MeTabs'

/** 내 정보: 이름과 업무 전화번호 수정, 알림 메일 설정. 이메일은 바꿀 수 없다(정책 7.1). */
export function ProfilePage() {
  const me = useMe()
  return (
    <section>
      <h1 className="page-title">내 정보</h1>
      <MeTabs />
      {me.isPending ? (
        <Skeleton label="내 정보를 불러오는 중" />
      ) : me.isError ? (
        <ErrorState error={me.error} onRetry={() => void me.refetch()} />
      ) : (
        <>
          <ProfileForm me={me.data} />
          {me.data.role !== 'OPERATOR' && <NotificationSetting me={me.data} />}
        </>
      )}
    </section>
  )
}

function ProfileForm({ me }: { me: Me }) {
  const queryClient = useQueryClient()
  const [name, setName] = useState(me.name ?? '')
  const [workPhone, setWorkPhone] = useState(me.workPhone ?? '')
  const save = useMutation({
    mutationFn: () => api.put<Me>('/users/me', { name: name.trim(), workPhone: workPhone.trim() || undefined }),
    onSuccess: (updated) => queryClient.setQueryData(meQueryKey, updated),
  })

  function submit(event: FormEvent) {
    event.preventDefault()
    save.mutate()
  }

  const fields = fieldErrorsOf(save.error)
  return (
    <form className="form me-section" onSubmit={submit} noValidate>
      {needsAlert(save.error, ['name', 'workPhone']) && <FormAlert>{errorText(save.error)}</FormAlert>}
      <Field label="이메일" value={me.email ?? ''} readOnly hint="이메일은 바꿀 수 없어요." />
      <Field label="이름" autoComplete="name" value={name} onChange={(event) => setName(event.target.value)} error={fields.name} />
      <Field
        label="업무 전화번호"
        type="tel"
        autoComplete="tel"
        value={workPhone}
        onChange={(event) => setWorkPhone(event.target.value)}
        error={fields.workPhone}
      />
      <div className="form__actions">
        <button type="submit" className="button button--primary" disabled={save.isPending}>
          저장
        </button>
      </div>
      {save.isSuccess && <FormStatus>저장했어요</FormStatus>}
    </form>
  )
}

/** 알림 메일 토글. 누르면 먼저 화면을 바꾸고, 서버 저장이 실패하면 되돌린다. */
function NotificationSetting({ me }: { me: Me }) {
  const queryClient = useQueryClient()
  const toggle = useMutation({
    mutationFn: (mailEnabled: boolean) => api.put('/users/me/notification-settings', { mailEnabled }),
    onMutate: async (mailEnabled) => {
      await queryClient.cancelQueries({ queryKey: meQueryKey })
      const previous = queryClient.getQueryData<Me>(meQueryKey)
      queryClient.setQueryData<Me>(meQueryKey, (old) => (old ? { ...old, notificationMailEnabled: mailEnabled } : old))
      return { previous }
    },
    onError: (_error, _value, context) => {
      if (context?.previous) queryClient.setQueryData(meQueryKey, context.previous)
    },
  })

  return (
    <div className="form me-section">
      <h2 className="sheet__title">알림</h2>
      {toggle.isError && <FormAlert>{errorText(toggle.error)}</FormAlert>}
      <label className="switch">
        <input
          type="checkbox"
          checked={me.notificationMailEnabled ?? false}
          disabled={toggle.isPending}
          onChange={(event) => toggle.mutate(event.target.checked)}
        />
        알림 메일 받기
      </label>
    </div>
  )
}
