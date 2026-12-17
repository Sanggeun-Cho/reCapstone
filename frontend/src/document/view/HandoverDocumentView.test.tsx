import { screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { allModules, mockModuleTypes, moduleOf } from '../../test/documentApi'
import { renderRoutes } from '../../test/render'
import { setViewportWidth } from '../../test/viewport'
import type { DocumentCover, ViewDocument } from '../types'
import { HandoverDocumentView } from './HandoverDocumentView'

const COVER: DocumentCover = {
  group: '재무팀',
  space: '재무 스페이스',
  assignor: '김인계',
  receiver: '이인수',
  date: '2026-12-10T05:00:00Z',
  state: 'FROZEN',
}

function renderView(document: ViewDocument, cover: DocumentCover = COVER, path = '/doc') {
  return renderRoutes([{ path: '*', element: <HandoverDocumentView spaceId="7" document={document} cover={cover} /> }], path)
}

const scrollIntoView = vi.fn()

beforeEach(() => {
  mockModuleTypes()
  window.HTMLElement.prototype.scrollIntoView = scrollIntoView
})
afterEach(() => {
  scrollIntoView.mockReset()
})

describe('완성 문서 읽기 화면', () => {
  it('FE6-01: 표지에 그룹·스페이스·인계자·인수자·작성일·상태를 보인다', async () => {
    // 근거: 정책 9.5, 이슈 #61 화면 설계
    // given / when
    renderView({ title: '재무 인수인계서', modules: allModules().slice(0, 1) })
    const cover = await screen.findByRole('region', { name: '표지' })

    // then
    expect(within(cover).getByRole('heading', { name: '재무 인수인계서' })).toBeInTheDocument()
    expect(cover).toHaveTextContent('재무팀')
    expect(cover).toHaveTextContent('재무 스페이스')
    expect(cover).toHaveTextContent('김인계')
    expect(cover).toHaveTextContent('이인수')
    expect(cover).toHaveTextContent('2026-12-10')
    expect(cover).toHaveTextContent('고정')
  })

  it('FE6-01: 상태는 작성 중·고정·인계 취소·인계 완료로 보인다', async () => {
    // 근거: 이슈 #61 문서 상태 표시
    for (const [state, label] of [['DRAFT', '작성 중'], ['HANDOVER_CANCELED', '인계 취소'], ['HANDOVER_COMPLETED', '인계 완료']] as const) {
      const { unmount } = renderView({ title: 't', modules: [] }, { ...COVER, state, receiver: undefined })
      expect(await screen.findByRole('region', { name: '표지' })).toHaveTextContent(label)
      unmount()
    }
  })

  it('FE6-02: 목차는 모듈 수만큼이고, 절 번호는 1부터, 절 제목은 제목 필드 값이다', async () => {
    // 근거: 이슈 #61 FE6-02
    // given
    const modules = [
      moduleOf('OVERVIEW', 'a', { title: '월 결산' }),
      moduleOf('CONTACT', 'b', { title: '세무사' }),
      moduleOf('CAUTION', 'c', { title: '마감일 주의' }),
    ]

    // when
    renderView({ title: 't', modules })
    const toc = await screen.findByRole('navigation', { name: '목차' })

    // then
    const items = within(toc).getAllByRole('listitem')
    expect(items).toHaveLength(3)
    expect(items[1]).toHaveTextContent('2')
    expect(items[1]).toHaveTextContent('세무사')
    expect(screen.getByRole('heading', { name: /1\..*월 결산/ })).toBeInTheDocument()
    expect(screen.getByRole('heading', { name: /3\..*마감일 주의/ })).toBeInTheDocument()
  })

  it('FE6-09: 목차 항목을 누르면 해당 절로 이동한다', async () => {
    // 근거: 이슈 #61 FE6-09
    // given
    const user = userEvent.setup()
    const { router } = renderView({ title: 't', modules: [moduleOf('OVERVIEW', 'a', { title: '월 결산' }), moduleOf('CONTACT', 'b', { title: '세무사' })] })
    const toc = await screen.findByRole('navigation', { name: '목차' })

    // when
    await user.click(within(toc).getByRole('link', { name: /세무사/ }))

    // then
    expect(router.state.location.hash).toBe('#module-b')
    expect(scrollIntoView).toHaveBeenCalled()
    expect(document.getElementById('module-b')).toHaveClass('doc-section--target')
  })

  it('FE6-10: 주소에 #module-<id>가 있으면 해당 절이 강조되고 스크롤된다', async () => {
    // 근거: 이슈 #61 모듈 앵커(FE-8 근거 링크용)
    // given / when
    renderView({ title: 't', modules: [moduleOf('OVERVIEW', 'a', { title: '월 결산' }), moduleOf('CONTACT', 'b', { title: '세무사' })] }, COVER, '/doc#module-b')
    await screen.findByRole('navigation', { name: '목차' })

    // then
    expect(document.getElementById('module-b')).toHaveClass('doc-section--target')
    expect(document.getElementById('module-a')).not.toHaveClass('doc-section--target')
    expect(scrollIntoView).toHaveBeenCalled()
  })

  it('FE6-14: 모듈이 하나도 없으면 "작성된 내용이 없어요"를 보인다', async () => {
    // 근거: 이슈 #61 FE6-14
    renderView({ title: 't', modules: [] })
    expect(await screen.findByText('작성된 내용이 없어요')).toBeInTheDocument()
    expect(screen.queryByRole('navigation', { name: '목차' })).not.toBeInTheDocument()
  })

  it('FE6-17: 모바일 폭에서는 한 열 레이아웃이고 편집 안내가 없다', async () => {
    // 근거: docs/intent/프론트-화면-구조.md(모바일은 읽기 지원), 이슈 #61 FE6-17
    // given
    setViewportWidth(500)

    // when
    const { container } = renderView({ title: 't', modules: allModules().slice(0, 2) })
    await screen.findByRole('region', { name: '표지' })

    // then
    expect(container.querySelector('.doc')).toHaveClass('doc--stacked')
    expect(screen.queryByText(/PC에서 편집/)).not.toBeInTheDocument()
  })
})
