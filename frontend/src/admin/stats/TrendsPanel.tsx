import { useMutation, useQuery } from '@tanstack/react-query'
import { useState, type FormEvent } from 'react'
import { api } from '../../api/client'
import type { components } from '../../api/schema'
import { Field } from '../../components/Field'
import { FormAlert } from '../../components/Notices'
import { ErrorState, LoadingState } from '../../components/QueryState'
import { errorText } from '../../lib/formErrors'
import { operatorKey, queryString } from '../api'
import { FilterSelect } from '../common/FilterSelect'

type Trends = components['schemas']['OperatorStatsTrendsRes']

const UNITS = [
  ['DAY', '일'],
  ['WEEK', '주'],
  ['MONTH', '월'],
] as const

const COLUMNS: ReadonlyArray<readonly [keyof NonNullable<Trends['buckets']>[number], string]> = [
  ['signups', '가입'],
  ['withdrawals', '탈퇴'],
  ['handoversStarted', '인계 시작'],
  ['handoversCompleted', '인계 완료'],
  ['handoversCanceled', '인계 취소'],
  ['handoversExpired', '기한 만료'],
  ['chatQuestions', '챗봇 질문'],
]

/**
 * 기간별 추이. 처음에는 서버 기본값(오늘까지 30일, 일 단위)을 받고,
 * 단위·기간을 골라 조회하면 그 결과로 바꾼다. 조회가 실패하면 이전 표를 그대로 두고 오류만 보인다(정책 10.5).
 */
export function TrendsPanel() {
  const initial = useQuery({ queryKey: [...operatorKey, 'stats', 'trends'], queryFn: () => api.get<Trends>('/operator/stats/trends') })
  const [unit, setUnit] = useState('DAY')
  const [from, setFrom] = useState('')
  const [to, setTo] = useState('')
  const [chosen, setChosen] = useState<Trends | null>(null)
  const search = useMutation({
    mutationFn: () => api.get<Trends>(`/operator/stats/trends${queryString({ unit, from, to })}`),
    onSuccess: setChosen,
  })

  function submit(event: FormEvent) {
    event.preventDefault()
    search.mutate()
  }

  const data = chosen ?? initial.data
  return (
    <section>
      <h2 className="admin-section">추이</h2>
      <form className="admin-filter" onSubmit={submit}>
        <FilterSelect label="단위" value={unit} options={UNITS} onChange={setUnit} />
        <Field label="시작일" type="date" value={from} onChange={(event) => setFrom(event.target.value)} />
        <Field label="종료일" type="date" value={to} onChange={(event) => setTo(event.target.value)} />
        <button type="submit" className="button button--secondary" disabled={search.isPending}>
          조회
        </button>
      </form>
      {search.isError && <FormAlert>{errorText(search.error)}</FormAlert>}
      {data ? (
        <div className="admin-table-wrap">
          <table className="admin-table" aria-label="기간별 추이">
            <thead>
              <tr>
                <th>기간</th>
                {COLUMNS.map(([, label]) => (
                  <th key={label}>{label}</th>
                ))}
              </tr>
            </thead>
            <tbody>
              {(data.buckets ?? []).map((bucket) => (
                <tr key={bucket.start}>
                  <td>{bucket.start === bucket.end ? bucket.start : `${bucket.start} ~ ${bucket.end}`}</td>
                  {COLUMNS.map(([key, label]) => (
                    <td key={label}>{bucket[key]}</td>
                  ))}
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      ) : initial.isError ? (
        <ErrorState error={initial.error} onRetry={() => void initial.refetch()} />
      ) : (
        <LoadingState />
      )}
    </section>
  )
}
