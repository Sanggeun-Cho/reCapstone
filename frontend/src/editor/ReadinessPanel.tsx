import { useState } from 'react'
import { Modal } from '../components/Modal'
import { QueryState } from '../components/QueryState'
import type { ModuleSpec } from '../document/api'
import { useReadiness, type Readiness } from './api'
import { EXCLUSION_REASON_MAX, titleText, type EditAttachment, type EditModule, type Exclusion } from './model'

export type { Exclusion } from './model'

interface Props {
  spaceId: string
  specs: ModuleSpec[]
  modules: EditModule[]
  /** 저장하지 않은 변경이 있는지. 확인 결과는 저장된 문서 기준이다 */
  dirty: boolean
  exclusions: Exclusion[]
  onExclusionsChange: (exclusions: Exclusion[]) => void
  onAttach: (moduleId: string, attachment: EditAttachment) => void
  onGoTo: (moduleId: string) => void
  onClose: () => void
}

/** 인계 시작 전 확인(정책 9.4): 막는 항목, 설명 없는 파일, 점검 목록(경고). */
export function ReadinessPanel(props: Props) {
  const readiness = useReadiness(props.spaceId)
  return (
    <Modal title="시작 전 확인" onClose={props.onClose}>
      {props.dirty && <p className="notice">저장하지 않은 변경은 반영되지 않았어요</p>}
      <QueryState query={readiness}>{(data) => <Result {...props} data={data} />}</QueryState>
      <div className="form__actions">
        <button type="button" className="button button--quiet" onClick={props.onClose}>
          닫기
        </button>
      </div>
    </Modal>
  )
}

function Result({ specs, modules, exclusions, onExclusionsChange, onAttach, onGoTo, data }: Props & { data: Readiness }) {
  const specOf = (type: string | undefined) => specs.find((spec) => spec.type === type)
  const moduleName = (id: string | undefined, type?: string) => {
    const module = modules.find((candidate) => candidate.id === id)
    return module ? (titleText(module, specOf(module.type)) ?? specOf(module.type)?.label ?? module.type) : (specOf(type)?.label ?? type ?? '')
  }
  const fieldLabel = (type: string | undefined, key: string | undefined) => specOf(type)?.fields?.find((field) => field.key === key)?.label ?? key ?? ''

  const blocking = data.blocking
  const missing = blocking?.missingRequired ?? []
  const empty = blocking?.emptyModules ?? []
  const attached = new Set(modules.flatMap((module) => module.attachments.map((a) => a.itemId)))
  const unexplained = (blocking?.unexplainedFiles ?? []).filter((file) => !exclusions.some((e) => e.itemId === file.itemId) && !attached.has(file.itemId))

  return (
    <div className="readiness">
      {data.ready ? <p role="status">인계를 시작할 수 있어요</p> : <p role="status">인계를 시작하기 전에 보완할 내용이 있어요</p>}
      {blocking?.documentMissing && <p>작성 중인 문서가 없어요</p>}
      {missing.length > 0 && (
        <ul aria-label="필수 항목 누락" className="readiness__list">
          {missing.map((item, index) => (
            <li key={`${item.moduleId}-${item.field}-${index}`}>
              <span>{`${moduleName(item.moduleId, item.type)} · ${fieldLabel(item.type, item.field)}`}</span>
              <button type="button" className="button button--secondary" onClick={() => onGoTo(item.moduleId ?? '')}>
                이동
              </button>
            </li>
          ))}
        </ul>
      )}
      {empty.length > 0 && (
        <ul aria-label="빈 모듈" className="readiness__list">
          {empty.map((id) => (
            <li key={id}>
              <span>{moduleName(id)}</span>
              <button type="button" className="button button--secondary" onClick={() => onGoTo(id)}>
                이동
              </button>
            </li>
          ))}
        </ul>
      )}
      {unexplained.length > 0 && (
        <ul aria-label="설명 없는 파일" className="readiness__list">
          {unexplained.map((file) => (
            <UnexplainedRow
              key={file.itemId}
              name={file.name ?? ''}
              path={file.path ?? ''}
              modules={modules.map((module) => ({ id: module.id, name: moduleName(module.id) }))}
              onExclude={(reason) => onExclusionsChange([...exclusions, { itemId: file.itemId ?? 0, name: file.name ?? '', path: file.path ?? '', reason }])}
              onAttach={(moduleId) => onAttach(moduleId, { itemId: file.itemId, kind: 'FILE', name: file.name ?? '', path: file.path ?? '' })}
            />
          ))}
        </ul>
      )}
      {exclusions.length > 0 && (
        <ul aria-label="제외한 파일" className="readiness__list">
          {exclusions.map((exclusion) => (
            <li key={exclusion.itemId}>
              <span>{exclusion.name}</span>
              <span>{exclusion.reason}</span>
              <button
                type="button"
                className="button button--quiet"
                aria-label={`${exclusion.name} 제외 해제`}
                onClick={() => onExclusionsChange(exclusions.filter((other) => other.itemId !== exclusion.itemId))}
              >
                제외 해제
              </button>
            </li>
          ))}
        </ul>
      )}
      {(data.warnings?.length ?? 0) > 0 && (
        <ul aria-label="점검 목록" className="readiness__list">
          {data.warnings?.map((warning) => (
            <li key={warning.code ?? warning.no}>{warning.message}</li>
          ))}
        </ul>
      )}
    </div>
  )
}

interface RowProps {
  name: string
  path: string
  modules: { id: string; name: string }[]
  onExclude: (reason: string) => void
  onAttach: (moduleId: string) => void
}

function UnexplainedRow({ name, path, modules, onExclude, onAttach }: RowProps) {
  const [reason, setReason] = useState('')
  const [target, setTarget] = useState('')
  const [error, setError] = useState<string | null>(null)

  function exclude() {
    const trimmed = reason.trim()
    if (trimmed === '') return setError('제외하는 사유를 적어 주세요.')
    if (Array.from(trimmed).length > EXCLUSION_REASON_MAX) return setError(`${EXCLUSION_REASON_MAX}자 이하로 입력해 주세요.`)
    setError(null)
    onExclude(trimmed)
  }
  function attach() {
    if (target === '') return setError('연결할 모듈을 골라 주세요.')
    setError(null)
    onAttach(target)
  }

  return (
    <li className="readiness__file">
      <span>{name}</span>
      <span className="attachments__path">{path}</span>
      <input className="input" aria-label={`${name} 제외 사유`} value={reason} onChange={(event) => setReason(event.target.value)} />
      <button type="button" className="button button--secondary" onClick={exclude}>
        제외 표시
      </button>
      <select className="input" aria-label={`${name} 연결할 모듈`} value={target} onChange={(event) => setTarget(event.target.value)}>
        <option value="">모듈 선택</option>
        {modules.map((module) => (
          <option key={module.id} value={module.id}>
            {module.name}
          </option>
        ))}
      </select>
      <button type="button" className="button button--secondary" onClick={attach}>
        연결
      </button>
      {error && <p className="field__error">{error}</p>}
    </li>
  )
}
