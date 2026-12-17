import type { FieldSpec, ModuleSpec } from '../api'
import type { ViewModule } from '../types'
import { AttachmentList } from './AttachmentList'
import { formatValue } from './formatValue'
import { moduleTitle } from './moduleTitle'

interface Props {
  spaceId: string
  /** 절 번호(1부터) */
  number: number
  module: ViewModule
  spec?: ModuleSpec
  /** 주소의 #module-<id>가 가리키는 절이면 강조한다 */
  target?: boolean
}

/** 번호 붙은 모듈 절: 제목, 항목 표, 첨부. 값이 없는 선택 항목은 생략하고 필수 항목이 비었으면 "(미작성)"으로 보인다. */
export function ModuleSection({ spaceId, number, module, spec, target = false }: Props) {
  const rows = (spec?.fields ?? []).flatMap((field): { field: FieldSpec; text: string | null }[] => {
    const text = formatValue(field, module.data[field.key ?? ''])
    if (text === null) return field.required ? [{ field, text: null }] : []
    return [{ field, text }]
  })
  return (
    <section id={`module-${module.id}`} className={target ? 'doc-section doc-section--target' : 'doc-section'}>
      <h3 className="doc-section__title">
        {number}. {moduleTitle(module, spec)}
      </h3>
      {rows.length > 0 && (
        <table className="doc-table">
          <tbody>
            {rows.map(({ field, text }) => (
              <tr key={field.key}>
                <th scope="row">{field.label}</th>
                <td>{text === null ? <span className="doc-table__missing">(미작성)</span> : <Value field={field} text={text} />}</td>
              </tr>
            ))}
          </tbody>
        </table>
      )}
      <AttachmentList spaceId={spaceId} attachments={module.attachments} />
    </section>
  )
}

function Value({ field, text }: { field: FieldSpec; text: string }) {
  // 주소는 http(s)만 링크로 만든다. javascript: 같은 값이 그대로 실행되지 않게 한다
  if (field.type === 'URL' && /^https?:\/\//i.test(text)) {
    return (
      <a href={text} className="doc-table__url" target="_blank" rel="noopener noreferrer">
        {text}
      </a>
    )
  }
  return <span className="doc-table__value">{text}</span>
}
