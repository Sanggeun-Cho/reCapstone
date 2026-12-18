import { useQuery } from '@tanstack/react-query'
import type { ReactNode } from 'react'
import { api } from '../../api/client'
import type { components } from '../../api/schema'
import { QueryState } from '../../components/QueryState'
import { formatBytes } from '../../lib/format'
import { operatorKey } from '../api'

type Overview = components['schemas']['OperatorStatsOverviewRes']

function Card({ title, main, children }: { title: string; main?: ReactNode; children?: ReactNode }) {
  return (
    <div className="admin-card" role="group" aria-label={title}>
      <h3 className="admin-card__title">{title}</h3>
      {main !== undefined && <strong className="admin-card__main">{main}</strong>}
      {children && <div className="admin-card__sub">{children}</div>}
    </div>
  )
}

/** 운영 현황 카드 7종(정책 10.5). */
export function OverviewCards() {
  const query = useQuery({ queryKey: [...operatorKey, 'stats', 'overview'], queryFn: () => api.get<Overview>('/operator/stats/overview') })
  return (
    <QueryState query={query}>
      {(data) => (
        <div className="admin-cards">
          <Card title="이용자" main={data.users?.active}>
            <span>탈퇴 {data.users?.withdrawn}</span>
            <span>2단계 인증 {data.users?.twoFactorEnabled}</span>
          </Card>
          <Card title="운영자" main={data.users?.operators} />
          <Card title="그룹" main={data.groups?.active}>
            <span>보관 {data.groups?.archived}</span>
          </Card>
          <Card title="스페이스" main={data.spaces?.active}>
            <span>보관 {data.spaces?.archived}</span>
            <span>담당자 없음 {data.spaces?.unassigned}</span>
          </Card>
          <Card title="진행 중 인계" main={data.handovers?.ongoing} />
          <Card title="파일" main={data.files?.count}>
            <span>{formatBytes(data.files?.totalBytes)}</span>
          </Card>
          <Card title="자료 반영">
            <span>대기 {data.knowledge?.pending}</span>
            <span>실패 {data.knowledge?.failed}</span>
            <span>미지원 {data.knowledge?.unsupported}</span>
          </Card>
        </div>
      )}
    </QueryState>
  )
}
