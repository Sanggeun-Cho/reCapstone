import { useQueryClient } from '@tanstack/react-query'
import { useState } from 'react'
import { ApiError } from '../api/client'
import { FormAlert, Skeleton } from '../components/Notices'
import { errorText } from '../lib/formErrors'
import { formatKstDate } from '../lib/format'
import { editorKey, useCreateDocument, useDocumentList, type SourceBody } from './api'

/** 작성 중 문서가 없을 때: 빈 문서로 시작하거나 고정 문서를 불러와 시작한다(정책 9.1 제1항). */
export function EditorEntry({ spaceId }: { spaceId: string }) {
  const client = useQueryClient()
  const list = useDocumentList(spaceId)
  const create = useCreateDocument(spaceId)
  const [choosing, setChoosing] = useState(false)

  function start(body: SourceBody) {
    create.mutate(body, {
      // 그 사이 다른 곳에서 만들었으면 현재 문서를 열면 된다
      onError: (error) => {
        if (error instanceof ApiError && error.code === 'HANDOVER_DOCUMENT_ALREADY_EXISTS') void client.invalidateQueries({ queryKey: editorKey(spaceId) })
      },
    })
  }

  if (list.isPending) return <Skeleton label="문서를 불러오는 중" />
  const frozen = list.data?.frozen ?? []
  return (
    <section className="sheet editor-entry" aria-labelledby="editor-entry-title">
      <h2 id="editor-entry-title" className="sheet__title">
        인수인계서 시작
      </h2>
      {create.isError && <FormAlert>{errorText(create.error)}</FormAlert>}
      <div className="form__actions">
        <button type="button" className="button button--primary" disabled={create.isPending} onClick={() => start({ source: 'BLANK' })}>
          빈 문서로 시작
        </button>
        <button type="button" className="button button--secondary" disabled={create.isPending || frozen.length === 0} onClick={() => setChoosing(!choosing)}>
          이전 문서 불러오기
        </button>
      </div>
      {choosing && (
        <ul className="import-list">
          {frozen.map((doc) => (
            <li key={doc.id}>
              <button type="button" className="button button--secondary" disabled={create.isPending} onClick={() => start({ source: 'IMPORT', sourceDocumentId: doc.id ?? 0 })}>
                {`${doc.title} · ${doc.frozenAt ? formatKstDate(doc.frozenAt) : ''}`}
              </button>
            </li>
          ))}
        </ul>
      )}
    </section>
  )
}
