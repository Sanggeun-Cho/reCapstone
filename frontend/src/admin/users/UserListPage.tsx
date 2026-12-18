import { Link } from 'react-router'
import type { components } from '../../api/schema'
import { formatKstDate } from '../../lib/format'
import { useOperatorPage } from '../api'
import { FilterSelect } from '../common/FilterSelect'
import { PagedResult } from '../common/PagedResult'
import { SearchBar } from '../common/SearchBar'
import { useUrlParams } from '../common/useUrlParams'
import { ROLE_LABEL } from '../labels'
import { userStatusText } from './userStatus'

type Row = components['schemas']['OperatorUserRow']

const ROLES = [
  ['', '전체'],
  ['USER', ROLE_LABEL.USER],
  ['OPERATOR', ROLE_LABEL.OPERATOR],
] as const

/** 회원 검색·목록(정책 10.6). 필터와 쪽 번호는 주소에 둔다. */
export function UserListPage() {
  const url = useUrlParams()
  const query = useOperatorPage<Row>('/users', { q: url.get('q'), role: url.get('role'), page: url.page })
  return (
    <>
      <h1 className="page-title">회원</h1>
      <div className="admin-filter">
        <SearchBar value={url.get('q')} onSearch={(q) => url.update({ q })} />
        <FilterSelect label="역할" value={url.get('role')} options={ROLES} onChange={(role) => url.update({ role })} />
      </div>
      <PagedResult query={query} page={url.page} onPage={(page) => url.update({ page: String(page) })} empty="검색 결과가 없어요">
        {(rows) => (
          <div className="admin-table-wrap">
            <table className="admin-table" aria-label="회원 목록">
              <thead>
                <tr>
                  <th>이름</th>
                  <th>이메일</th>
                  <th>역할</th>
                  <th>상태</th>
                  <th>2단계 인증</th>
                  <th>가입일</th>
                </tr>
              </thead>
              <tbody>
                {rows.map((row) => (
                  <tr key={row.id}>
                    <td>
                      <Link to={`/admin/users/${row.id}`}>{row.name}</Link>
                    </td>
                    <td>{row.email}</td>
                    <td>{row.role ? ROLE_LABEL[row.role] : ''}</td>
                    <td>{userStatusText(row)}</td>
                    <td>{row.twoFactorEnabled ? '켬' : '끔'}</td>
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
