import { Link } from 'react-router'
import type { components } from '../../api/schema'
import { displayName, formatKst } from '../../lib/format'
import { useOperatorPage } from '../api'
import { FilterSelect } from '../common/FilterSelect'
import { PagedResult } from '../common/PagedResult'
import { useUrlParams } from '../common/useUrlParams'
import { ACTION_LABEL, TARGET_LABEL, TARGET_PATH, type OperationAction, type TargetType } from '../labels'

type Row = components['schemas']['OperatorOperationLogRes']

const ACTIONS = [['', '전체'], ...Object.entries(ACTION_LABEL)] as const
const TARGETS = [['', '전체'], ...Object.entries(TARGET_LABEL)] as const

/** 운영 기록(정책 10.4). 보관 기간(1년)이 지난 기록은 서버에서 빠진다. */
export function OperationLogPage() {
  const url = useUrlParams()
  const query = useOperatorPage<Row>('/operation-logs', { action: url.get('action'), targetType: url.get('targetType'), page: url.page })
  return (
    <>
      <h1 className="page-title">운영 기록</h1>
      <div className="admin-filter">
        <FilterSelect label="동작" value={url.get('action')} options={ACTIONS} onChange={(action) => url.update({ action })} />
        <FilterSelect label="대상 종류" value={url.get('targetType')} options={TARGETS} onChange={(targetType) => url.update({ targetType })} />
      </div>
      <PagedResult query={query} page={url.page} onPage={(page) => url.update({ page: String(page) })} empty="운영 기록이 없어요">
        {(rows) => (
          <div className="admin-table-wrap">
            <table className="admin-table" aria-label="운영 기록">
              <thead>
                <tr>
                  <th>시각</th>
                  <th>운영자</th>
                  <th>동작</th>
                  <th>대상</th>
                  <th>사유</th>
                </tr>
              </thead>
              <tbody>
                {rows.map((row) => (
                  <tr key={row.id}>
                    <td>{row.occurredAt ? formatKst(row.occurredAt) : ''}</td>
                    <td>{displayName(row.operator?.name, row.operator?.withdrawn)}</td>
                    <td>{row.action ? ACTION_LABEL[row.action as OperationAction] : ''}</td>
                    <td>
                      {row.targetType && (
                        <Link to={`${TARGET_PATH[row.targetType as TargetType]}/${row.targetId}`}>
                          {TARGET_LABEL[row.targetType as TargetType]} #{row.targetId}
                        </Link>
                      )}
                    </td>
                    <td>{row.reason}</td>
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
