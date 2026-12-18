import { Link } from 'react-router'
import type { components } from '../../api/schema'
import { displayName, formatKstDate } from '../../lib/format'
import { useOperatorPage } from '../api'
import { FilterSelect } from '../common/FilterSelect'
import { PagedResult } from '../common/PagedResult'
import { SearchBar } from '../common/SearchBar'
import { useUrlParams } from '../common/useUrlParams'

type Row = components['schemas']['OperatorGroupRow']

const STATES = [
  ['ALL', '전체'],
  ['ACTIVE', '사용 중'],
  ['ARCHIVED', '보관 중'],
] as const

/** 그룹 목록. 보관 중인 그룹도 포함한다(정책 10.6). */
export function AdminGroupListPage() {
  const url = useUrlParams()
  const state = url.get('state') || 'ALL'
  const query = useOperatorPage<Row>('/groups', { q: url.get('q'), state, page: url.page })
  return (
    <>
      <h1 className="page-title">그룹</h1>
      <div className="admin-filter">
        <SearchBar value={url.get('q')} onSearch={(q) => url.update({ q })} />
        <FilterSelect label="상태" value={state} options={STATES} onChange={(next) => url.update({ state: next })} />
      </div>
      <PagedResult query={query} page={url.page} onPage={(page) => url.update({ page: String(page) })} empty="검색 결과가 없어요">
        {(rows) => (
          <div className="admin-table-wrap">
            <table className="admin-table" aria-label="그룹 목록">
              <thead>
                <tr>
                  <th>이름</th>
                  <th>OWNER</th>
                  <th>멤버</th>
                  <th>스페이스</th>
                  <th>상태</th>
                  <th>생성일</th>
                </tr>
              </thead>
              <tbody>
                {rows.map((row) => (
                  <tr key={row.id}>
                    <td>
                      <Link to={`/admin/groups/${row.id}`}>{row.name}</Link>
                    </td>
                    <td>{displayName(row.owner?.name, row.owner?.withdrawn)}</td>
                    <td>{row.memberCount}</td>
                    <td>{row.spaceCount}</td>
                    <td>{row.deletedAt ? '보관 중' : '사용 중'}</td>
                    <td>{row.createdAt ? formatKstDate(row.createdAt) : ''}</td>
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
