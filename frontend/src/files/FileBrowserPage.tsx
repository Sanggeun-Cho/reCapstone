import { useState, type DragEvent, type ReactNode } from 'react'
import { Link, useSearchParams } from 'react-router'
import { getErrorMessage } from '../api/errorMessages'
import { Modal } from '../components/Modal'
import { FormAlert } from '../components/Notices'
import { ErrorState, LoadingState } from '../components/QueryState'
import { useIsMobile } from '../hooks/useIsMobile'
import { errorText } from '../lib/formErrors'
import { displayName, formatBytes, formatKstDate } from '../lib/format'
import { useSpaceContext } from '../spaces/spaceContext'
import { useFolderDetail, useItems, useOpenFile, useTrashItem, useUpload, type DriveItem, type OnConflict } from './api'
import { FolderDialog } from './FolderDialog'
import { MoveDialog } from './MoveDialog'
import { RenameDialog } from './RenameDialog'
import { UploadButton } from './UploadButton'

type Dialog = { kind: 'folder' } | { kind: 'rename'; item: DriveItem } | { kind: 'move'; item: DriveItem } | null

/** 파일 화면: 폴더·파일 표, 경로, 업로드(담당자·PC). OWNER·인수자는 열람과 내려받기만 쓴다. */
export function FileBrowserPage() {
  const { spaceId, isAssignee, locked } = useSpaceContext()
  const [params, setParams] = useSearchParams()
  const rawFolder = params.get('folder')
  const folderId = rawFolder !== null && /^\d+$/.test(rawFolder) ? rawFolder : null
  const isMobile = useIsMobile()
  const items = useItems(spaceId, folderId)
  const detail = useFolderDetail(spaceId, folderId)
  const upload = useUpload(spaceId, folderId)
  const trash = useTrashItem(spaceId)
  const open = useOpenFile(spaceId)
  const [dialog, setDialog] = useState<Dialog>(null)
  const [alert, setAlert] = useState<ReactNode>(null)
  const [over, setOver] = useState(false)
  // 같은 이름의 파일이 있어 덮어쓸지 물어보는 중인 업로드(정책 8.4)
  const [conflict, setConflict] = useState<{ files: File[]; names: string[] } | null>(null)

  const canEdit = isAssignee && !isMobile
  const close = () => setDialog(null)
  const fail = (error: unknown) => setAlert(errorText(error))
  const base = `/spaces/${spaceId}/files`

  /** 같은 이름의 파일이 이미 있으면 둘 다 유지할지 덮어쓸지 먼저 묻는다. */
  function request(files: File[]) {
    setAlert(null)
    const existing = new Set((items.data ?? []).filter((item) => item.type === 'FILE').map((item) => item.name))
    const names = files.map((file) => file.name).filter((name) => existing.has(name))
    if (names.length > 0) setConflict({ files, names })
    else send(files)
  }

  function send(files: File[], onConflict?: OnConflict) {
    setAlert(null)
    upload.mutate({ files, ...(onConflict ? { onConflict } : {}) }, {
      onSuccess: (result) => {
        const problems = [
          ...(result.failed ?? []).map((entry) => `${entry.name}: ${getErrorMessage(entry.code)}`),
          ...(result.skipped ?? []).map((name) => `${name}: 빈 파일이라 올리지 않았어요`),
        ]
        if (problems.length > 0) {
          setAlert(
            <ul>
              {problems.map((line, index) => (
                <li key={index}>{line}</li>
              ))}
            </ul>,
          )
        }
      },
      onError: fail,
    })
  }

  function openFile(itemId: number, inline: boolean) {
    setAlert(null)
    open.mutate({ itemId, inline }, { onError: fail })
  }

  function onDrop(event: DragEvent) {
    event.preventDefault()
    setOver(false)
    if (locked || upload.isPending) return
    const files = Array.from(event.dataTransfer.files)
    if (files.length > 0) request(files)
  }

  const table = (
    <div className="table-wrap">
      <table className="table" aria-label="파일 목록">
        <thead>
          <tr>
            <th scope="col">이름</th>
            <th scope="col">종류</th>
            <th scope="col">크기</th>
            <th scope="col">등록일</th>
            <th scope="col">올린 사람</th>
            <th scope="col">
              <span className="visually-hidden">관리</span>
            </th>
          </tr>
        </thead>
        <tbody>
          {(items.data ?? []).map((item) => {
            const name = item.name ?? ''
            const isFolder = item.type === 'FOLDER'
            return (
              <tr key={item.id}>
                <td>
                  {isFolder ? (
                    <button type="button" className="link-button" onClick={() => setParams({ folder: String(item.id) })}>
                      {name}
                    </button>
                  ) : (
                    name
                  )}
                </td>
                <td>{isFolder ? '폴더' : '파일'}</td>
                <td>{isFolder ? '' : formatBytes(item.size)}</td>
                <td>{item.createdAt ? formatKstDate(item.createdAt) : ''}</td>
                <td>{displayName(item.uploaderName, item.uploaderWithdrawn)}</td>
                <td>
                  <div className="table__actions">
                    {!isFolder && item.inlineViewable && (
                      <button type="button" className="button button--quiet" aria-label={`${name} 열람`} disabled={open.isPending} onClick={() => openFile(item.id ?? 0, true)}>
                        열람
                      </button>
                    )}
                    {!isFolder && (
                      <button type="button" className="button button--quiet" aria-label={`${name} 내려받기`} disabled={open.isPending} onClick={() => openFile(item.id ?? 0, false)}>
                        내려받기
                      </button>
                    )}
                    {canEdit && (
                      <>
                        <button type="button" className="button button--quiet" disabled={locked} aria-label={`${name} 이름 변경`} onClick={() => setDialog({ kind: 'rename', item })}>
                          이름 변경
                        </button>
                        <button type="button" className="button button--quiet" disabled={locked} aria-label={`${name} 이동`} onClick={() => setDialog({ kind: 'move', item })}>
                          이동
                        </button>
                        <button
                          type="button"
                          className="button button--quiet"
                          disabled={locked || trash.isPending}
                          aria-label={`${name} 삭제`}
                          onClick={() => {
                            setAlert(null)
                            trash.mutate(item.id ?? 0, { onError: fail })
                          }}
                        >
                          삭제
                        </button>
                      </>
                    )}
                  </div>
                </td>
              </tr>
            )
          })}
        </tbody>
      </table>
    </div>
  )

  return (
    <section className="sheet" aria-labelledby="files-title">
      <div className="list-head">
        <h2 id="files-title" className="sheet__title">
          파일
        </h2>
        {canEdit && (
          <div className="list-head__actions">
            <button type="button" className="button button--secondary" disabled={locked} onClick={() => setDialog({ kind: 'folder' })}>
              폴더 만들기
            </button>
            <UploadButton disabled={locked} busy={upload.isPending} onFiles={request} />
          </div>
        )}
        {isAssignee && isMobile && <p>PC에서 편집할 수 있어요</p>}
      </div>
      <nav aria-label="경로">
        <ol className="crumbs">
          <li>{folderId === null ? '최상위' : <Link to={base}>최상위</Link>}</li>
          {(detail.data?.path ?? []).map((place) => (
            <li key={place.id}>
              <Link to={`${base}?folder=${place.id}`}>{place.name}</Link>
            </li>
          ))}
          {folderId !== null && detail.data?.item && <li aria-current="page">{detail.data.item.name}</li>}
        </ol>
      </nav>
      {alert != null && <FormAlert>{alert}</FormAlert>}
      {items.isPending ? (
        <LoadingState label="파일을 불러오는 중" />
      ) : items.isError ? (
        <ErrorState error={items.error} onRetry={() => void items.refetch()} />
      ) : items.data.length === 0 ? (
        <p>비어 있는 폴더예요</p>
      ) : null}
      {items.data && items.data.length > 0 ? (
        canEdit && !locked ? (
          <div
            role="group"
            aria-label="파일 놓는 곳"
            className={over ? 'drop-zone drop-zone--over' : 'drop-zone'}
            onDragOver={(event) => {
              event.preventDefault()
              setOver(true)
            }}
            onDragLeave={() => setOver(false)}
            onDrop={onDrop}
          >
            {table}
          </div>
        ) : (
          table
        )
      ) : null}
      {canEdit && !locked && items.data?.length === 0 && (
        <div role="group" aria-label="파일 놓는 곳" className="drop-zone" onDragOver={(event) => event.preventDefault()} onDrop={onDrop}>
          <p>여기에 파일을 끌어다 놓으세요</p>
        </div>
      )}
      {conflict && (
        <Modal title="같은 이름의 파일이 있어요" description={conflict.names.join(', ')} onClose={() => setConflict(null)}>
          <div className="form__actions">
            <button
              type="button"
              className="button button--primary"
              onClick={() => {
                send(conflict.files, 'RENAME')
                setConflict(null)
              }}
            >
              둘 다 유지
            </button>
            <button
              type="button"
              className="button button--danger"
              onClick={() => {
                send(conflict.files, 'REPLACE')
                setConflict(null)
              }}
            >
              덮어쓰기
            </button>
            <button type="button" className="button button--quiet" onClick={() => setConflict(null)}>
              취소
            </button>
          </div>
        </Modal>
      )}
      {dialog?.kind === 'folder' && <FolderDialog spaceId={spaceId} parentId={folderId} onClose={close} />}
      {dialog?.kind === 'rename' && <RenameDialog spaceId={spaceId} item={dialog.item} onClose={close} />}
      {dialog?.kind === 'move' && <MoveDialog spaceId={spaceId} item={dialog.item} onClose={close} />}
    </section>
  )
}
