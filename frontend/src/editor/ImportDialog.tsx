import { useState } from 'react'
import { Modal } from '../components/Modal'
import { FormAlert, Skeleton } from '../components/Notices'
import { errorText } from '../lib/formErrors'
import { formatKstDate } from '../lib/format'
import { useModuleTypes } from '../document/api'
import { useDocumentList, useImportDocument, type FrozenSummary } from './api'
import { hasContent, titleText, type CurrentDoc, type EditModule } from './model'

interface Props {
  spaceId: string
  /** 지금 문서의 version */
  version: number
  modules: EditModule[]
  /** 저장하지 않은 변경이 있는지. 있으면 화면에 지울 내용이 없어 보여도 저장된 내용이 사라지므로 항상 확인을 받는다 */
  dirty?: boolean
  /** 저장된 문서에 있는 모듈 id. 화면에서 지운 모듈도 사라질 내용이므로 확인 id에 함께 싣는다 */
  knownIds?: string[]
  onImported: (doc: CurrentDoc) => void
  onClose: () => void
}

type Choice = { kind: 'BLANK' } | { kind: 'IMPORT'; doc: FrozenSummary }

/** 작성 중 문서의 내용을 고정 문서나 빈 문서로 바꾼다(정책 9.1 제3항). 지워질 내용이 있으면 확인을 받는다. */
export function ImportDialog({ spaceId, version, modules, dirty = false, knownIds = [], onImported, onClose }: Props) {
  const list = useDocumentList(spaceId)
  const types = useModuleTypes()
  const run = useImportDocument(spaceId)
  const [choice, setChoice] = useState<Choice | null>(null)

  const specs = types.data?.modules ?? []
  const filled = modules.filter((module) => hasContent(module, specs.find((spec) => spec.type === module.type)))
  const needsConfirm = filled.length > 0 || dirty
  const confirmIds = [...new Set([...modules.map((m) => m.id), ...knownIds])]

  function submit(next: Choice) {
    run.mutate(
      {
        source: next.kind,
        ...(next.kind === 'IMPORT' && next.doc.id !== undefined ? { sourceDocumentId: next.doc.id } : {}),
        version,
        confirmDeletedModuleIds: confirmIds,
      },
      { onSuccess: onImported },
    )
  }
  function choose(next: Choice) {
    setChoice(next)
    run.reset()
    if (!needsConfirm) submit(next)
  }

  if (list.isPending || types.isPending) {
    return (
      <Modal title="불러오기·초기화" onClose={onClose}>
        <Skeleton label="문서를 불러오는 중" />
      </Modal>
    )
  }

  if (choice && needsConfirm) {
    const verb = choice.kind === 'BLANK' ? '초기화' : '불러오기'
    return (
      <Modal title="지워질 내용 확인" description="지금 문서의 내용이 사라지고 되돌릴 수 없어요." busy={run.isPending} onClose={onClose}>
        {run.isError && <FormAlert>{errorText(run.error)}</FormAlert>}
        {dirty && <p className="notice">저장하지 않은 변경도 사라져요</p>}
        <ul>
          {filled.map((module) => (
            <li key={module.id}>{titleText(module, specs.find((spec) => spec.type === module.type)) ?? specs.find((spec) => spec.type === module.type)?.label ?? module.type}</li>
          ))}
        </ul>
        <div className="form__actions">
          <button type="button" className="button button--danger" disabled={run.isPending} onClick={() => submit(choice)}>
            {verb}
          </button>
          <button type="button" className="button button--quiet" disabled={run.isPending} onClick={onClose}>
            취소
          </button>
        </div>
      </Modal>
    )
  }

  return (
    <Modal title="불러오기·초기화" busy={run.isPending} onClose={onClose}>
      {run.isError && <FormAlert>{errorText(run.error)}</FormAlert>}
      <button type="button" className="button button--secondary" disabled={run.isPending} onClick={() => choose({ kind: 'BLANK' })}>
        빈 문서로 초기화
      </button>
      {(list.data?.frozen ?? []).length === 0 ? (
        <p>불러올 고정 문서가 없어요</p>
      ) : (
        <ul className="import-list">
          {list.data?.frozen?.map((doc) => (
            <li key={doc.id}>
              <button type="button" className="button button--secondary" disabled={run.isPending} onClick={() => choose({ kind: 'IMPORT', doc })}>
                {`${doc.title} · ${doc.frozenAt ? formatKstDate(doc.frozenAt) : ''}`}
              </button>
            </li>
          ))}
        </ul>
      )}
      <div className="form__actions">
        <button type="button" className="button button--quiet" onClick={onClose}>
          취소
        </button>
      </div>
    </Modal>
  )
}
