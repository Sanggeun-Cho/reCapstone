import { screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { describe, expect, it, vi } from 'vitest'
import { allModules } from '../test/documentApi'
import { mockEditor } from '../test/editorApi'
import { renderRoutes } from '../test/render'
import { ImportDialog } from './ImportDialog'

const MODULES = allModules().slice(0, 2)

function show(onImported = vi.fn(), onClose = vi.fn()) {
  renderRoutes([{ path: '*', element: <ImportDialog spaceId="7" version={3} modules={MODULES} onImported={onImported} onClose={onClose} /> }], '/x')
  return { onImported, onClose }
}

describe('불러오기·초기화', () => {
  it('FE5-21: 과거 문서를 고르면 지워질 내용을 확인한 뒤에만 import를 호출한다', async () => {
    // 근거: 정책 9.1 제3항·제4항(불러오기는 모든 모듈을 바꾼다), 이슈 #60 FE5-21
    // given
    const state = mockEditor()
    const user = userEvent.setup()
    const { onImported } = show()

    // when: 과거 문서를 고른다
    await user.click(await screen.findByRole('button', { name: /재무 인수인계서/ }))

    // then: 지워질 내용이 보이고 아직 호출하지 않았다
    const confirm = await screen.findByRole('dialog', { name: '지워질 내용 확인' })
    expect(within(confirm).getByText('업무 개요 제목')).toBeInTheDocument()
    expect(within(confirm).getByText('반복 업무 제목')).toBeInTheDocument()
    expect(state.imports).toHaveLength(0)

    // when
    await user.click(within(confirm).getByRole('button', { name: '불러오기' }))

    // then
    await vi.waitFor(() => expect(state.imports).toHaveLength(1))
    expect(state.imports[0]).toMatchObject({ source: 'IMPORT', sourceDocumentId: 31, version: 3 })
    expect(state.imports[0]!.confirmDeletedModuleIds).toEqual(expect.arrayContaining(['m-1', 'm-2']))
    expect(onImported).toHaveBeenCalledTimes(1)
  })

  it('FE5-21: 확인 창에서 취소하면 호출하지 않는다', async () => {
    // 근거: 정책 9.1 제3항, 이슈 #60 FE5-21 (명세에 없는 확인을 더함)
    // given
    const state = mockEditor()
    const user = userEvent.setup()
    const { onImported } = show()

    // when
    await user.click(await screen.findByRole('button', { name: /재무 인수인계서/ }))
    await user.click(within(await screen.findByRole('dialog', { name: '지워질 내용 확인' })).getByRole('button', { name: '취소' }))

    // then
    expect(state.imports).toHaveLength(0)
    expect(onImported).not.toHaveBeenCalled()
  })

  it('FE5-21: 빈 문서로 초기화도 확인 뒤에 source BLANK로 호출한다', async () => {
    // 근거: 정책 9.1 제3항, 이슈 #60 화면 설계(BLANK/IMPORT) (명세에 없는 확인을 더함)
    // given
    const state = mockEditor()
    const user = userEvent.setup()
    show()

    // when
    await user.click(await screen.findByRole('button', { name: '빈 문서로 초기화' }))
    await user.click(within(await screen.findByRole('dialog', { name: '지워질 내용 확인' })).getByRole('button', { name: '초기화' }))

    // then
    await vi.waitFor(() => expect(state.imports).toHaveLength(1))
    expect(state.imports[0]).toMatchObject({ source: 'BLANK', version: 3 })
    expect(state.imports[0]).not.toHaveProperty('sourceDocumentId')
  })

  it('FE5-21: 지울 내용이 있는 모듈이 없으면 확인 창 없이 바로 호출한다', async () => {
    // 근거: 정책 9.2 제8항(내용 있는 모듈만 확인) (명세에 없는 확인을 더함)
    // given
    const state = mockEditor()
    const user = userEvent.setup()
    renderRoutes(
      [{ path: '*', element: <ImportDialog spaceId="7" version={3} modules={[{ id: 'm-9', type: 'OVERVIEW', data: {}, attachments: [] }]} onImported={() => {}} onClose={() => {}} /> }],
      '/x',
    )

    // when
    await user.click(await screen.findByRole('button', { name: /재무 인수인계서/ }))

    // then
    await vi.waitFor(() => expect(state.imports).toHaveLength(1))
    expect(screen.queryByRole('dialog', { name: '지워질 내용 확인' })).not.toBeInTheDocument()
  })

  it('FE5-21: 저장하지 않은 변경이 있으면 화면에 지울 내용이 없어도 확인 창을 먼저 연다', async () => {
    // 근거: 정책 9.2 제8항(삭제 확인), claude-review R1 — 화면에서 비운 모듈의 저장본이 확인 없이 지워지는 경계
    // given
    const state = mockEditor()
    const user = userEvent.setup()
    renderRoutes(
      [{ path: '*', element: <ImportDialog spaceId="7" version={3} dirty modules={[{ id: 'm-9', type: 'OVERVIEW', data: {}, attachments: [] }]} knownIds={['m-9']} onImported={() => {}} onClose={() => {}} /> }],
      '/x',
    )

    // when
    await user.click(await screen.findByRole('button', { name: /재무 인수인계서/ }))

    // then
    expect(await screen.findByRole('dialog', { name: '지워질 내용 확인' })).toBeInTheDocument()
    expect(state.imports).toHaveLength(0)
  })
})
