import { useEffect, useState } from 'react'
import { useBlocker } from 'react-router'
import { ApiError } from '../api/client'
import { getErrorMessage } from '../api/errorMessages'
import { Field } from '../components/Field'
import { Modal } from '../components/Modal'
import { FormAlert, FormStatus } from '../components/Notices'
import type { ModuleSpec } from '../document/api'
import { errorText } from '../lib/formErrors'
import { useSaveDocument, type SaveBody } from './api'
import { ImportDialog } from './ImportDialog'
import { ModuleList } from './ModuleList'
import {
  fromCurrent,
  hasInvalid,
  targetOf,
  TITLE_MAX,
  toWireData,
  violationsOf,
  type CurrentDoc,
  type EditAttachment,
  type EditModule,
  type Exclusion,
  type FormState,
} from './model'
import { PreviewModal } from './PreviewModal'
import { ReadinessPanel } from './ReadinessPanel'

interface Props {
  spaceId: string
  doc: CurrentDoc
  specs: ModuleSpec[]
  /** 화면을 서버 내용으로 다시 만든다. refetch가 true이면 문서를 먼저 다시 받는다 */
  onReload: (options: { refetch: boolean }) => void
}

interface Problem {
  message: string
  /** 줄 단위로 더 보일 안내(특정 모듈에 속하지 않는 위반) */
  lines?: string[]
  conflict?: boolean
}

type Dialog = 'preview' | 'readiness' | 'import' | null

const TOO_LARGE = 'HANDOVER_DOCUMENT_TOO_LARGE'

function titleProblem(title: string): string | undefined {
  const length = Array.from(title.trim()).length
  if (length === 0) return '제목을 입력해 주세요.'
  return length > TITLE_MAX ? `${TITLE_MAX}자 이하로 입력해 주세요.` : undefined
}

/** 작성 중 문서 편집: 제목, 모듈 목록과 폼, 저장(낙관적 잠금), 저장 전 이탈 경고, 미리보기·시작 전 확인·불러오기. */
export function EditorForm({ spaceId, doc, specs, onReload }: Props) {
  const [initial] = useState(() => fromCurrent(doc))
  const [form, setForm] = useState<FormState>(initial)
  const [version, setVersion] = useState(doc.version ?? 0)
  const [baseline, setBaseline] = useState(() => JSON.stringify(initial))
  const [serverIds, setServerIds] = useState<ReadonlySet<string>>(() => new Set(initial.modules.map((module) => module.id)))
  const [deleted, setDeleted] = useState<string[]>([])
  const [saved, setSaved] = useState(false)
  const [problem, setProblem] = useState<Problem | null>(null)
  const [errors, setErrors] = useState<Record<string, string>>({})
  const [serverTitleError, setServerTitleError] = useState<string | undefined>()
  const [reveal, setReveal] = useState({ ids: [] as string[], seq: 0 })
  const [dialog, setDialog] = useState<Dialog>(null)
  const save = useSaveDocument(spaceId)

  const dirty = JSON.stringify(form) !== baseline
  const titleError = serverTitleError ?? titleProblem(form.title)
  const specOf = (type: string) => specs.find((spec) => spec.type === type)

  const blocker = useBlocker(({ currentLocation, nextLocation }) => dirty && currentLocation.pathname !== nextLocation.pathname)
  useEffect(() => {
    if (!dirty) return
    const warn = (event: BeforeUnloadEvent) => event.preventDefault()
    window.addEventListener('beforeunload', warn)
    return () => window.removeEventListener('beforeunload', warn)
  }, [dirty])

  /** 고치면 지난 저장의 서버 오류와 완료 표시는 낡은 것이므로 걷는다 */
  function edit(next: FormState) {
    setForm(next)
    setSaved(false)
    setErrors({})
    setServerTitleError(undefined)
  }
  const revealModules = (ids: string[]) => setReveal({ ids, seq: reveal.seq + 1 })

  function submit() {
    setSaved(false)
    const invalid = form.modules.filter((module) => hasInvalid(module, specOf(module.type))).map((module) => module.id)
    if (titleProblem(form.title) || invalid.length > 0) {
      setProblem({ message: '형식에 맞지 않는 항목이 있어요. 표시된 항목을 고쳐 주세요.' })
      if (invalid.length > 0) revealModules(invalid)
      return
    }
    const body: SaveBody = {
      version,
      title: form.title.trim(),
      modules: form.modules.map((module) => ({
        id: module.id,
        type: module.type,
        data: toWireData(specOf(module.type), module.data),
        attachments: module.attachments.flatMap((a) => (a.itemId === undefined ? [] : [a.itemId])),
      })),
      exclusions: form.exclusions.map(({ itemId, reason }) => ({ itemId, reason })),
      confirmDeletedModuleIds: [...new Set(deleted.filter((id) => serverIds.has(id)))],
    }
    setProblem(null)
    save.mutate(body, {
      onSuccess: (response) => {
        const next = fromCurrent(response)
        setForm(next)
        setVersion(response.version ?? version + 1)
        setBaseline(JSON.stringify(next))
        setServerIds(new Set(next.modules.map((module) => module.id)))
        setDeleted([])
        setErrors({})
        setServerTitleError(undefined)
        setSaved(true)
      },
      onError: (error) => showError(error, body),
    })
  }

  function showError(error: unknown, body: SaveBody) {
    if (error instanceof ApiError && error.code === 'HANDOVER_DOCUMENT_VERSION_CONFLICT') {
      return setProblem({ message: errorText(error), conflict: true })
    }
    if (error instanceof ApiError && (error.code === TOO_LARGE || error.status === 413)) {
      return setProblem({ message: getErrorMessage(TOO_LARGE) })
    }
    if (error instanceof ApiError && error.code === 'INVALID_HANDOVER_DOCUMENT') {
      const found: Record<string, string> = {}
      const lines: string[] = []
      const open: string[] = []
      for (const violation of violationsOf(error)) {
        const target = targetOf(violation.path)
        if (target.kind === 'title') setServerTitleError(violation.message)
        else if (target.kind === 'other') lines.push(violation.message)
        else {
          const id = body.modules[target.index]?.id
          if (id === undefined) lines.push(violation.message)
          else {
            found[`${id}:${target.kind === 'field' ? target.key : ''}`] ??= violation.message
            open.push(id)
          }
        }
      }
      setErrors(found)
      if (open.length > 0) revealModules(open)
      return setProblem({ message: errorText(error), ...(lines.length > 0 ? { lines } : {}) })
    }
    setProblem({ message: errorText(error) })
  }

  function attach(moduleId: string, attachment: EditAttachment) {
    edit({
      ...form,
      modules: form.modules.map((module) =>
        module.id !== moduleId || module.attachments.some((a) => a.itemId === attachment.itemId) ? module : { ...module, attachments: [...module.attachments, attachment] },
      ),
    })
  }

  return (
    <div className="editor">
      <div className="editor__bar">
        <Field label="문서 제목" value={form.title} error={titleError} onChange={(event) => edit({ ...form, title: event.target.value })} />
        <div className="editor__actions">
          <button type="button" className="button button--primary" disabled={save.isPending || !dirty} onClick={submit}>
            저장
          </button>
          <button type="button" className="button button--secondary" onClick={() => setDialog('preview')}>
            미리보기
          </button>
          <button type="button" className="button button--secondary" onClick={() => setDialog('readiness')}>
            시작 전 확인
          </button>
          <button type="button" className="button button--secondary" onClick={() => setDialog('import')}>
            불러오기·초기화
          </button>
        </div>
      </div>
      {problem && (
        <FormAlert>
          <p>{problem.message}</p>
          {problem.lines && (
            <ul>
              {problem.lines.map((line) => (
                <li key={line}>{line}</li>
              ))}
            </ul>
          )}
          {problem.conflict && (
            <button type="button" className="button button--secondary" onClick={() => onReload({ refetch: true })}>
              새로 불러오기
            </button>
          )}
        </FormAlert>
      )}
      {saved && !dirty && <FormStatus>저장했어요</FormStatus>}
      <ModuleList
        spaceId={spaceId}
        specs={specs}
        modules={form.modules}
        errors={errors}
        reveal={reveal}
        onChange={(modules: EditModule[]) => edit({ ...form, modules })}
        onRemoved={(id) => setDeleted((ids) => [...ids, id])}
      />
      {dialog === 'preview' && <PreviewModal spaceId={spaceId} dirty={dirty} onClose={() => setDialog(null)} />}
      {dialog === 'readiness' && (
        <ReadinessPanel
          spaceId={spaceId}
          specs={specs}
          modules={form.modules}
          dirty={dirty}
          exclusions={form.exclusions}
          onExclusionsChange={(exclusions: Exclusion[]) => edit({ ...form, exclusions })}
          onAttach={attach}
          onGoTo={(id) => {
            setDialog(null)
            revealModules([id])
          }}
          onClose={() => setDialog(null)}
        />
      )}
      {dialog === 'import' && (
        <ImportDialog
          spaceId={spaceId}
          version={version}
          modules={form.modules}
          knownIds={[...serverIds]}
          onImported={() => {
            setDialog(null)
            onReload({ refetch: false })
          }}
          onClose={() => setDialog(null)}
        />
      )}
      {blocker.state === 'blocked' && (
        <Modal title="저장하지 않은 변경이 있어요" description="저장하지 않고 나가면 고친 내용이 사라져요." onClose={() => blocker.reset()}>
          <div className="form__actions">
            <button type="button" className="button button--danger" onClick={() => blocker.proceed()}>
              나가기
            </button>
            <button type="button" className="button button--quiet" onClick={() => blocker.reset()}>
              계속 편집
            </button>
          </div>
        </Modal>
      )}
    </div>
  )
}
