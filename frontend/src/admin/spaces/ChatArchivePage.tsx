import { Link, useParams } from 'react-router'
import type { components } from '../../api/schema'
import { displayName, formatKst, formatKstDate } from '../../lib/format'
import { useOperatorPage } from '../api'
import { PagedResult } from '../common/PagedResult'
import { useUrlParams } from '../common/useUrlParams'

type Row = components['schemas']['OperatorChatArchiveRes']

/** 지워진 대화 기록은 지워진 때부터 90일 보관한다(정책 6.3 제3항). */
const RETENTION_DAYS = 90

function retentionEnd(resetAt: string): string {
  const end = new Date(resetAt)
  end.setUTCDate(end.getUTCDate() + RETENTION_DAYS)
  return formatKstDate(end.toISOString())
}

/** 담당자가 바뀌어 지워진 대화 기록(정책 10.6). */
export function ChatArchivePage() {
  const { spaceId = '' } = useParams()
  const url = useUrlParams()
  const query = useOperatorPage<Row>(`/spaces/${spaceId}/chat-archives`, { page: url.page })
  return (
    <>
      <h1 className="page-title">지워진 대화 기록</h1>
      <p>
        <Link to={`/admin/spaces/${spaceId}`}>스페이스로</Link>
      </p>
      <PagedResult query={query} page={url.page} onPage={(page) => url.update({ page: String(page) })} empty="지워진 대화 기록이 없어요">
        {(rows) => (
          <div className="admin-table-wrap">
            <table className="admin-table" aria-label="지워진 대화 기록">
              <thead>
                <tr>
                  <th>질문한 사람</th>
                  <th>질문</th>
                  <th>답변</th>
                  <th>출처</th>
                  <th>지운 시각</th>
                  <th>보관 기한</th>
                </tr>
              </thead>
              <tbody>
                {rows.map((row) => (
                  <tr key={row.id}>
                    <td>{displayName(row.user?.name, row.user?.withdrawn)}</td>
                    <td>{row.question}</td>
                    <td>{row.answer}</td>
                    <td>{(row.sources ?? []).map((source) => source.name ?? source.title).join(', ') || '-'}</td>
                    <td>{row.resetAt ? formatKst(row.resetAt) : ''}</td>
                    <td>{row.resetAt ? retentionEnd(row.resetAt) : ''}</td>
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
