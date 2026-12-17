import { screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { http } from 'msw'
import { describe, expect, it } from 'vitest'
import { routes } from '../app/routes'
import { problem } from '../test/api'
import { DOCS_URL, EDITOR_PATH, defaultDraft, mockEditor } from '../test/editorApi'
import { renderRoutes } from '../test/render'
import { server } from '../test/server'

describe('편집기 첫 화면', () => {
  it('FE5-01: 작성 중 문서가 없으면(404) "빈 문서로 시작 / 불러오기" 선택 화면을 보인다', async () => {
    // 근거: 정책 9.1 제1항(문서가 없으면 빈 문서로 시작하거나 불러온다), 이슈 #60 FE5-01
    // given
    mockEditor({ doc: null })

    // when
    renderRoutes(routes, EDITOR_PATH)

    // then
    expect(await screen.findByRole('button', { name: '빈 문서로 시작' })).toBeInTheDocument()
    expect(screen.getByRole('button', { name: '이전 문서 불러오기' })).toBeInTheDocument()
    expect(screen.queryByRole('list', { name: '모듈 목록' })).not.toBeInTheDocument()
  })

  it('FE5-02: 빈 문서로 시작하면 생성을 호출하고 기본 모듈 7개가 보인다', async () => {
    // 근거: 정책 9.1 제2항(기본 모듈 7개), 이슈 #60 FE5-02
    // given
    const state = mockEditor({ doc: null })
    const user = userEvent.setup()
    renderRoutes(routes, EDITOR_PATH)

    // when
    await user.click(await screen.findByRole('button', { name: '빈 문서로 시작' }))

    // then
    const list = await screen.findByRole('list', { name: '모듈 목록' })
    expect(within(list).getAllByRole('listitem')).toHaveLength(7)
    expect(state.creates).toEqual([{ source: 'BLANK' }])
  })

  it('FE5-03: 이미 문서가 있다는 409를 받으면 현재 문서(편집기)로 이동한다', async () => {
    // 근거: 정책 9.1(작성 중 문서는 스페이스당 하나), 이슈 #60 FE5-03
    // given
    const state = mockEditor({ doc: null })
    server.use(
      http.post(DOCS_URL, () => {
        state.doc = defaultDraft()
        return problem(409, 'HANDOVER_DOCUMENT_ALREADY_EXISTS', '이미 작성 중인 인수인계서가 있습니다.')
      }),
    )
    const user = userEvent.setup()
    renderRoutes(routes, EDITOR_PATH)

    // when
    await user.click(await screen.findByRole('button', { name: '빈 문서로 시작' }))

    // then
    expect(await screen.findByRole('list', { name: '모듈 목록' })).toBeInTheDocument()
    expect(screen.queryByRole('button', { name: '빈 문서로 시작' })).not.toBeInTheDocument()
  })

  it('FE5-02: 이전 문서 불러오기는 고정 문서를 골라 source IMPORT와 sourceDocumentId로 생성한다', async () => {
    // 근거: 정책 9.1 제4항(고정 문서 불러오기), HandoverDocumentCreateReq (명세에 없는 확인을 더함)
    // given
    const state = mockEditor({ doc: null })
    const user = userEvent.setup()
    renderRoutes(routes, EDITOR_PATH)

    // when
    await user.click(await screen.findByRole('button', { name: '이전 문서 불러오기' }))
    await user.click(await screen.findByRole('button', { name: /재무 인수인계서/ }))

    // then
    expect(await screen.findByRole('list', { name: '모듈 목록' })).toBeInTheDocument()
    expect(state.creates).toEqual([{ source: 'IMPORT', sourceDocumentId: 31 }])
  })

  it('FE5-02: 불러올 고정 문서가 없으면 빈 문서로만 시작할 수 있다', async () => {
    // 근거: 정책 9.1 제4항 (명세에 없는 확인을 더함)
    // given
    mockEditor({ doc: null, frozen: [] })
    renderRoutes(routes, EDITOR_PATH)

    // then
    expect(await screen.findByRole('button', { name: '빈 문서로 시작' })).toBeInTheDocument()
    expect(screen.getByRole('button', { name: '이전 문서 불러오기' })).toBeDisabled()
  })
})
