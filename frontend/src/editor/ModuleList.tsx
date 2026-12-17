import { useEffect, useId, useState } from 'react'
import { ConfirmModal } from '../components/ConfirmModal'
import { Modal } from '../components/Modal'
import type { ModuleSpec } from '../document/api'
import { FieldRenderer } from '../form/FieldRenderer'
import { AttachmentPicker } from './AttachmentPicker'
import { hasContent, hasInvalid, missingRequired, newModuleId, titleText, type EditModule } from './model'

interface Props {
  spaceId: string
  specs: ModuleSpec[]
  modules: EditModule[]
  onChange: (modules: EditModule[]) => void
  /** 삭제를 확정한 모듈 id(저장할 때 confirmDeletedModuleIds로 싣는다) */
  onRemoved?: (id: string) => void
  /** 저장된 문서에서 내용이 있던 모듈 id. 화면에서 비웠어도 삭제할 때 확인을 받는다 */
  savedFilled?: ReadonlySet<string>
  /** 서버 오류. 항목은 `<모듈 id>:<항목 키>`, 모듈 전체는 `<모듈 id>:` */
  errors?: Record<string, string>
  /** 이 요청이 바뀌면 해당 모듈을 펼치고 그 자리로 스크롤한다 */
  reveal?: { ids: string[]; seq: number }
}

/** 모듈 목록: 종류와 제목 값을 보이는 머리글, 펼치면 폼. 여러 개를 동시에 펼칠 수 있다. */
export function ModuleList({ spaceId, specs, modules, onChange, onRemoved, savedFilled, errors = {}, reveal }: Props) {
  const [open, setOpen] = useState<ReadonlySet<string>>(new Set())
  const [seenSeq, setSeenSeq] = useState(reveal?.seq ?? 0)
  const [adding, setAdding] = useState(false)
  const [removing, setRemoving] = useState<EditModule | null>(null)
  const specOf = (type: string) => specs.find((spec) => spec.type === type)

  // 펼침 요청이 새로 오면 그 모듈들을 연다(렌더 중에 상태를 맞춘다)
  if (reveal && reveal.seq !== seenSeq) {
    setSeenSeq(reveal.seq)
    setOpen(new Set([...open, ...reveal.ids]))
  }
  const firstRevealed = reveal?.ids[0]
  const revealSeq = reveal?.seq
  useEffect(() => {
    if (firstRevealed) document.getElementById(`module-${firstRevealed}`)?.scrollIntoView?.({ block: 'start' })
  }, [firstRevealed, revealSeq])

  const toggle = (id: string) => {
    const next = new Set(open)
    if (!next.delete(id)) next.add(id)
    setOpen(next)
  }
  const update = (id: string, patch: Partial<EditModule>) => onChange(modules.map((module) => (module.id === id ? { ...module, ...patch } : module)))
  const remove = (module: EditModule) => {
    onChange(modules.filter((other) => other.id !== module.id))
    onRemoved?.(module.id)
  }
  const addable = specs.filter((spec) => spec.repeatable || !modules.some((module) => module.type === spec.type))

  return (
    <div className="module-list">
      <ul className="module-list__items" aria-label="모듈 목록">
        {modules.map((module) => {
          const spec = specOf(module.type)
          return (
            <ModuleItem
              key={module.id}
              spaceId={spaceId}
              module={module}
              spec={spec}
              open={open.has(module.id)}
              errors={errors}
              onToggle={() => toggle(module.id)}
              onChange={(patch) => update(module.id, patch)}
              onDelete={() => (hasContent(module, spec) || savedFilled?.has(module.id) ? setRemoving(module) : remove(module))}
            />
          )
        })}
      </ul>
      <button type="button" className="button button--secondary" onClick={() => setAdding(true)}>
        모듈 추가
      </button>
      {adding && (
        <Modal title="모듈 추가" onClose={() => setAdding(false)}>
          <ul className="module-add">
            {addable.map((spec) => (
              <li key={spec.type}>
                <button
                  type="button"
                  className="button button--secondary"
                  onClick={() => {
                    const id = newModuleId()
                    onChange([...modules, { id, type: spec.type ?? '', data: {}, attachments: [] }])
                    setOpen(new Set([...open, id]))
                    setAdding(false)
                  }}
                >
                  {spec.label}
                </button>
              </li>
            ))}
          </ul>
          <div className="form__actions">
            <button type="button" className="button button--quiet" onClick={() => setAdding(false)}>
              취소
            </button>
          </div>
        </Modal>
      )}
      {removing && (
        <ConfirmModal
          title="모듈 삭제"
          description={`"${titleText(removing, specOf(removing.type)) ?? specOf(removing.type)?.label ?? removing.type}" 모듈의 내용이 사라지고 되돌릴 수 없어요.`}
          confirmLabel="삭제"
          onConfirm={() => {
            remove(removing)
            setRemoving(null)
            return Promise.resolve()
          }}
          onClose={() => setRemoving(null)}
        />
      )}
    </div>
  )
}

interface ItemProps {
  spaceId: string
  module: EditModule
  spec: ModuleSpec | undefined
  open: boolean
  errors: Record<string, string>
  onToggle: () => void
  onChange: (patch: Partial<EditModule>) => void
  onDelete: () => void
}

function ModuleItem({ spaceId, module, spec, open, errors, onToggle, onChange, onDelete }: ItemProps) {
  const headId = useId()
  const label = spec?.label ?? module.type
  const title = titleText(module, spec)
  const missing = missingRequired(module, spec).length > 0
  const moduleError = errors[`${module.id}:`]
  const invalid = hasInvalid(module, spec) || Object.keys(errors).some((key) => key.startsWith(`${module.id}:`))
  return (
    <li id={`module-${module.id}`} className="module">
      <div className="module__head">
        <button type="button" id={headId} className="module__toggle" aria-expanded={open} onClick={onToggle}>
          <span className="module__label">{label}</span>
          {title && ' '}
          {title && <span className="module__title">{title}</span>}
        </button>
        {missing && <span className="tag tag--warn">필수 누락</span>}
        {invalid && <span className="tag tag--danger">형식 오류</span>}
        {spec?.deletable !== false && (
          <button type="button" className="button button--quiet" aria-label={`${label} 삭제`} onClick={onDelete}>
            삭제
          </button>
        )}
      </div>
      {open && (
        <section role="region" aria-labelledby={headId} className="module__body">
          {spec?.notice && <p className="notice">{spec.notice}</p>}
          {moduleError && <p className="field__error">{moduleError}</p>}
          {spec?.fields?.map((field) => (
            <FieldRenderer
              key={field.key}
              spec={field}
              value={module.data[field.key ?? '']}
              error={errors[`${module.id}:${field.key}`]}
              onChange={(value) => onChange({ data: { ...module.data, [field.key ?? '']: value } })}
            />
          ))}
          <AttachmentPicker spaceId={spaceId} attachments={module.attachments} onChange={(attachments) => onChange({ attachments })} />
        </section>
      )}
    </li>
  )
}
