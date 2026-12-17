import { screen } from '@testing-library/react'
import { http, HttpResponse } from 'msw'
import { describe, expect, it } from 'vitest'
import { routes } from '../app/routes'
import { problem } from '../test/api'
import { renderRoutes } from '../test/render'
import { server } from '../test/server'
import { setViewportWidth } from '../test/viewport'
import { CHANGES_URL, DELETION_REQUEST_URL, SPACE_ID, TRASH_URL, mockSpace, trashItem } from '../test/spacesApi'

describe('스페이스 화면 안전장치', () => {
  it('FE4-09: 담당자가 없는 스페이스에는 긴급 재지정 버튼이 없다', async () => {
    // 근거: 정책 3.3(공석은 지정으로 채운다), 이슈 #59 FE4-09
    // given
    mockSpace({ role: 'OWNER', vacant: true })
    server.use(http.get(CHANGES_URL, () => HttpResponse.json([])))

    // when
    renderRoutes(routes, `/spaces/${SPACE_ID}/assignee`)

    // then
    expect(await screen.findByRole('button', { name: '지정' })).toBeInTheDocument()
    expect(screen.queryByRole('button', { name: '긴급 재지정' })).not.toBeInTheDocument()
  })

  it('FE4-21: 담당자가 없으면 요청 즉시 삭제된다고 먼저 알린다', async () => {
    // 근거: 정책 3.4(동의할 상대가 없으면 즉시 삭제), 이슈 #59 FE4-21
    // given
    mockSpace({ role: 'OWNER', vacant: true })
    server.use(http.get(DELETION_REQUEST_URL, () => problem(404, 'NOT_FOUND', '없음')))

    // when
    renderRoutes(routes, `/spaces/${SPACE_ID}/deletion`)

    // then
    expect(await screen.findByText('요청하면 바로 삭제돼요.')).toBeInTheDocument()
  })

  it('FE4-25: 모바일 폭에서는 휴지통의 복구·영구 삭제·비우기를 막고 안내한다', async () => {
    // 근거: docs/intent/프론트-화면-구조.md(모바일은 읽기만), 이슈 #59 FE4-25
    // given
    setViewportWidth(375)
    mockSpace({ role: 'ASSIGNEE' })
    server.use(http.get(TRASH_URL, () => HttpResponse.json([trashItem(30, '계약서.pdf')])))

    // when
    renderRoutes(routes, `/spaces/${SPACE_ID}/trash`)

    // then
    expect(await screen.findByText('계약서.pdf')).toBeInTheDocument()
    expect(screen.getByText('PC에서 편집할 수 있어요')).toBeInTheDocument()
    expect(screen.queryByRole('button', { name: '계약서.pdf 복구' })).not.toBeInTheDocument()
    expect(screen.queryByRole('button', { name: '휴지통 비우기' })).not.toBeInTheDocument()
  })
})
