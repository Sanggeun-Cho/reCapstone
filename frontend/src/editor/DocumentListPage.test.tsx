import { screen } from '@testing-library/react'
import { describe, expect, it } from 'vitest'
import { routes } from '../app/routes'
import { FROZEN_LIST, mockEditor } from '../test/editorApi'
import { renderRoutes } from '../test/render'

const LIST_PATH = '/spaces/7/handover-documents'

describe('고정된 과거 문서 목록', () => {
  it('FE5-26: 고정 문서를 최신순으로 보이고 각 문서는 읽기 화면으로 연결된다', async () => {
    // 근거: 정책 9.5(고정 문서), 이슈 #60 범위(과거 문서 목록, FE-6 화면으로 이동) (명세에 없는 케이스를 더함)
    // given
    mockEditor({
      frozen: [
        { ...FROZEN_LIST[0]!, id: 32, title: '두 번째 인수인계서', frozenReason: 'FORCED_REASSIGNMENT' },
        FROZEN_LIST[0]!,
      ],
    })

    // when
    renderRoutes(routes, LIST_PATH)

    // then
    const links = await screen.findAllByRole('link', { name: /인수인계서/ })
    expect(links.map((link) => link.getAttribute('href'))).toEqual(['/spaces/7/handover-documents/32', '/spaces/7/handover-documents/31'])
    expect(screen.getByText('인계 없이 종료')).toBeInTheDocument()
    expect(screen.getByText('인계 완료')).toBeInTheDocument()
  })

  it('FE5-26: 작성 중 문서가 있으면 편집기로 가는 링크를 보인다', async () => {
    // 근거: 이슈 #60 범위 (명세에 없는 케이스를 더함)
    // given
    mockEditor()

    // when
    renderRoutes(routes, LIST_PATH)

    // then
    expect(await screen.findByRole('link', { name: /작성 중/ })).toHaveAttribute('href', '/spaces/7/handover-document')
  })

  it('FE5-26: 고정 문서가 없으면 빈 목록 안내를 보인다', async () => {
    // 근거: 이슈 #60 범위 (명세에 없는 케이스를 더함)
    // given
    mockEditor({ doc: null, frozen: [] })

    // when
    renderRoutes(routes, LIST_PATH)

    // then
    expect(await screen.findByText('고정된 문서가 없어요')).toBeInTheDocument()
  })
})
