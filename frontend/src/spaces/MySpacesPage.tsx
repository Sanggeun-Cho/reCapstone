import { Link } from 'react-router'
import { ErrorState, LoadingState } from '../components/QueryState'
import { MeTabs } from '../me/MeTabs'
import { displayName } from '../lib/format'
import { useMySpaces } from './api'

const ROLE_LABEL = { ASSIGNEE: '담당', RECEIVER: '인수' } as const

/** 내 스페이스: 내가 담당자이거나 진행 중 인계의 인수자인 스페이스(정책 4.3). */
export function MySpacesPage() {
  const spaces = useMySpaces()
  const rows = spaces.data?.pages.flatMap((page) => page.items ?? []) ?? []
  return (
    <section>
      <h1 className="page-title">내 스페이스</h1>
      <MeTabs />
      {spaces.isPending ? (
        <LoadingState label="스페이스를 불러오는 중" />
      ) : spaces.isError ? (
        <ErrorState error={spaces.error} onRetry={() => void spaces.refetch()} />
      ) : rows.length === 0 ? (
        <p>담당하거나 인수할 스페이스가 없어요</p>
      ) : (
        <div className="table-wrap">
          <table className="table" aria-label="내 스페이스">
            <thead>
              <tr>
                <th scope="col">이름</th>
                <th scope="col">그룹</th>
                <th scope="col">내 역할</th>
                <th scope="col">담당자</th>
                <th scope="col">인계</th>
              </tr>
            </thead>
            <tbody>
              {rows.map((space) => (
                <tr key={space.id}>
                  <td>
                    <Link to={`/spaces/${space.id}`}>{space.name}</Link>
                  </td>
                  <td>{space.group?.name}</td>
                  <td>{space.myRole ? ROLE_LABEL[space.myRole] : ''}</td>
                  <td>{space.assignee ? displayName(space.assignee.name) : '-'}</td>
                  <td>{space.ongoingHandover ? '진행 중' : '-'}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}
      {spaces.hasNextPage && (
        <button type="button" className="button button--secondary" disabled={spaces.isFetchingNextPage} onClick={() => void spaces.fetchNextPage()}>
          더 보기
        </button>
      )}
    </section>
  )
}
