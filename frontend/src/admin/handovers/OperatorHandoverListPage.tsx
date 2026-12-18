import { Link } from 'react-router'
import type { components } from '../../api/schema'
import { displayName, formatKst } from '../../lib/format'
import { useOperatorPage } from '../api'
import { FilterSelect } from '../common/FilterSelect'
import { PagedResult } from '../common/PagedResult'
import { useUrlParams } from '../common/useUrlParams'
import { handoverStatusText } from '../labels'

type Row = components['schemas']['OperatorHandoverRow']

const STATES = [
  ['ONGOING', '진행 중'],
  ['ALL', '전체'],
] as const

/** 인계 목록. 기본은 진행 중, 전체는 보관 중인 대상까지 포함한다(정책 10.6). */
export function OperatorHandoverListPage() {
  const url = useUrlParams()
  const state = url.get('state') || 'ONGOING'
  const query = useOperatorPage<Row>('/handovers', { state, page: url.page })
  return (
    <>
      <h1 className="page-title">인계</h1>
      <div className="admin-filter">
        <FilterSelect label="상태" value={state} options={STATES} onChange={(next) => url.update({ state: next })} />
      </div>
      <PagedResult query={query} page={url.page} onPage={(page) => url.update({ page: String(page) })} empty="인계가 없어요">
        {(rows) => (
          <div className="admin-table-wrap">
            <table className="admin-table" aria-label="인계 목록">
              <thead>
                <tr>
                  <th>스페이스</th>
                  <th>그룹</th>
                  <th>인계자</th>
                  <th>인수자</th>
                  <th>상태</th>
                  <th>기한</th>
                </tr>
              </thead>
              <tbody>
                {rows.map((row) => (
                  <tr key={row.id}>
                    <td>
                      <Link to={`/admin/handovers/${row.id}`}>{row.space?.name}</Link>
                    </td>
                    <td>{row.group?.name}</td>
                    <td>{displayName(row.assignor?.name, row.assignor?.withdrawn)}</td>
                    <td>{displayName(row.receiver?.name, row.receiver?.withdrawn)}</td>
                    <td>{handoverStatusText(row.status, row.cancelReason)}</td>
                    <td>{row.expiresAt ? formatKst(row.expiresAt) : ''}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
      </PagedResult>
    </>
  )
}
