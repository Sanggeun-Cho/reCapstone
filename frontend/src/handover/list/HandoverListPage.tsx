import { useState } from 'react'
import { Link } from 'react-router'
import { ErrorState, LoadingState } from '../../components/QueryState'
import { HANDOVER_STATUS_LABEL } from '../../dashboard/labels'
import { formatKst } from '../../lib/format'
import { useSpaceContext } from '../../spaces/spaceContext'
import { useHandovers } from '../api'

/** 스페이스의 인계 기록 목록(최신 시작 순). 담당자는 여기서 인계를 시작한다. */
export function HandoverListPage() {
  const { spaceId, isAssignee, locked } = useSpaceContext()
  const [page, setPage] = useState(1)
  const list = useHandovers(spaceId, page)
  const content = list.data?.content ?? []
  const totalPages = list.data?.totalPages ?? 1

  return (
    <section className="sheet" aria-labelledby="handovers-title">
      <h2 id="handovers-title" className="sheet__title">
        인계 기록
      </h2>
      {isAssignee && !locked && (
        <Link to={`/spaces/${spaceId}/handovers/new`} className="button button--primary">
          인계 시작
        </Link>
      )}
      {list.isPending ? (
        <LoadingState />
      ) : list.isError ? (
        <ErrorState error={list.error} onRetry={() => void list.refetch()} />
      ) : content.length === 0 ? (
        <p>인계 기록이 없어요</p>
      ) : (
        <>
          <div className="table-wrap">
            <table className="table" aria-label="인계 기록">
              <thead>
                <tr>
                  <th scope="col">상태</th>
                  <th scope="col">시작</th>
                  <th scope="col">종료</th>
                </tr>
              </thead>
              <tbody>
                {content.map((item) => (
                  <tr key={item.id}>
                    <td>
                      <Link to={`/handovers/${item.id}`}>{item.status ? HANDOVER_STATUS_LABEL[item.status] : ''}</Link>
                    </td>
                    <td>{item.startedAt ? formatKst(item.startedAt) : ''}</td>
                    <td>{item.endedAt ? formatKst(item.endedAt) : '-'}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
          {totalPages > 1 && (
            <div className="form__actions">
              <button type="button" className="button button--quiet" disabled={page <= 1} onClick={() => setPage(page - 1)}>
                이전
              </button>
              <button type="button" className="button button--quiet" disabled={page >= totalPages} onClick={() => setPage(page + 1)}>
                다음
              </button>
            </div>
          )}
        </>
      )}
    </section>
  )
}
