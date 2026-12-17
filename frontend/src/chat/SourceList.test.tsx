import { screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { http, HttpResponse } from 'msw'
import { afterEach, describe, expect, it, vi } from 'vitest'
import { csrfHandler } from '../test/api'
import { documentSource, fileSource } from '../test/chatApi'
import { renderRoutes } from '../test/render'
import { server } from '../test/server'
import { DOWNLOAD_URL } from '../test/spacesApi'
import { SourceList } from './SourceList'
import type { ChatSource } from '../test/chatApi'

const CHAT_PATH = '/spaces/7/chat'

function renderList(sources: ChatSource[] | undefined) {
  return renderRoutes(
    [
      { path: CHAT_PATH, element: <SourceList spaceId="7" sources={sources} /> },
      { path: '*', element: <p>이동한 화면</p> },
    ],
    CHAT_PATH,
  )
}

afterEach(() => {
  vi.restoreAllMocks()
})

describe('근거 목록', () => {
  it('FE8-05: 문서 근거를 누르면 문서 읽기 경로의 해당 모듈 앵커로 이동한다', async () => {
    // 근거: 이슈 #63 FE8-05, 정책 6.1
    // given
    const user = userEvent.setup()
    const { router } = renderList([documentSource({ documentId: 31, moduleId: 'm1', moduleTitle: '월 결산', state: 'FROZEN' })])

    // when
    expect(screen.getByText(/인수인계서/)).toBeInTheDocument()
    await user.click(screen.getByRole('link', { name: /월 결산/ }))

    // then
    expect(router.state.location.pathname).toBe('/spaces/7/handover-documents/31')
    expect(router.state.location.hash).toBe('#module-m1')
  })

  it('FE8-06: 작성 중(DRAFT) 근거를 누르면 작성 중 문서 읽기 경로로 이동한다', async () => {
    // 근거: 이슈 #63 FE8-06, 정책 9.5
    // given
    const user = userEvent.setup()
    const { router } = renderList([documentSource({ documentId: 40, moduleId: 'm2', moduleTitle: '연락처', state: 'DRAFT' })])

    // when
    expect(screen.getByText('작성 중')).toBeInTheDocument()
    await user.click(screen.getByRole('link', { name: /연락처/ }))

    // then
    expect(router.state.location.pathname).toBe('/spaces/7/handover-document/view')
    expect(router.state.location.hash).toBe('#module-m2')
  })

  it('FE8-07: 파일 근거는 이름·경로·쪽수를 보이고, 누르면 download-url을 불러 새 창으로 연다', async () => {
    // 근거: 이슈 #63 FE8-07, 정책 8.5
    // given
    const open = vi.spyOn(window, 'open').mockReturnValue(null)
    const requested: unknown[] = []
    server.use(
      csrfHandler,
      http.post(DOWNLOAD_URL, async ({ request, params }) => {
        requested.push({ itemId: params.itemId, body: await request.json() })
        return HttpResponse.json({ url: 'https://files.example.com/signed', expiresAt: '2026-12-18T04:00:00Z' })
      }),
    )
    const user = userEvent.setup()
    renderList([fileSource({ itemId: 20, name: '계약서.pdf', path: '/자료/계약서.pdf', page: 3 })])

    // then: 이름·경로·쪽수
    expect(screen.getByText('/자료/계약서.pdf')).toBeInTheDocument()
    expect(screen.getByText(/3쪽/)).toBeInTheDocument()

    // when
    await user.click(screen.getByRole('button', { name: /계약서\.pdf/ }))

    // then
    await vi.waitFor(() => expect(open).toHaveBeenCalledWith('https://files.example.com/signed', '_blank', 'noopener'))
    expect(requested).toEqual([{ itemId: '20', body: { disposition: 'INLINE' } }])
  })

  it('FE8-07: 쪽수를 모르는 파일 근거는 쪽수 없이 보인다', () => {
    // 근거: 이슈 #63 FE8-07, ChatSourceRes.page(알 수 없으면 없음)
    // given / when
    const source = fileSource({ name: '명세.pdf', path: '/명세.pdf' })
    delete source.page
    renderList([source])

    // then
    expect(screen.getByRole('button', { name: /명세\.pdf/ })).toBeInTheDocument()
    expect(screen.queryByText(/쪽/)).not.toBeInTheDocument()
  })

  it.each([
    ['빈 목록', [] as ChatSource[]],
    ['sources 없음(읽을 수 없는 과거 기록)', undefined],
  ])('FE8-08: 근거 없는 답변(%s)은 근거 영역을 그리지 않는다', (_name, sources) => {
    // 근거: 이슈 #63 FE8-08, ChatMessageRes.sources
    // given / when
    renderList(sources)

    // then
    expect(screen.queryByRole('list', { name: '근거 목록' })).not.toBeInTheDocument()
    expect(screen.queryByText('근거')).not.toBeInTheDocument()
  })
})
