import { screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { http, HttpResponse } from 'msw'
import { afterEach, describe, expect, it, vi } from 'vitest'
import { csrfHandler } from '../../test/api'
import { attachment } from '../../test/documentApi'
import { renderWithQuery } from '../../test/render'
import { server } from '../../test/server'
import { DOWNLOAD_URL } from '../../test/spacesApi'
import { AttachmentList } from './AttachmentList'

afterEach(() => {
  vi.restoreAllMocks()
})

const ITEMS = [attachment(20, '계약서.pdf'), attachment(21, '옛 명세.pdf', { trashed: true })]

describe('첨부 목록', () => {
  it('FE6-06: 이름과 경로를 보이고, 휴지통에 있는 첨부는 "누락"으로 표시한다', () => {
    // 근거: 정책 9.1 제5항, 이슈 #61 FE6-06
    // given / when
    renderWithQuery(<AttachmentList spaceId="7" attachments={ITEMS} />)

    // then
    const rows = screen.getAllByRole('listitem')
    expect(rows).toHaveLength(2)
    expect(rows[0]).toHaveTextContent('계약서.pdf')
    expect(rows[0]).toHaveTextContent('/자료/계약서.pdf')
    expect(within(rows[0]!).queryByText('누락')).not.toBeInTheDocument()
    expect(rows[1]).toHaveTextContent('누락')
    // 휴지통 첨부는 열 수 없다
    expect(within(rows[1]!).queryByRole('button')).not.toBeInTheDocument()
  })

  it('FE6-07: 첨부를 누르면 download-url을 부르고 새 창으로 연다', async () => {
    // 근거: 이슈 #61 FE6-07
    // given
    let called: unknown
    server.use(
      csrfHandler,
      http.post(DOWNLOAD_URL, async ({ request, params }) => {
        called = { itemId: params.itemId, body: await request.json() }
        return HttpResponse.json({ url: 'https://files.example.com/signed', expiresAt: '2026-12-18T01:00:00Z' })
      }),
    )
    const open = vi.spyOn(window, 'open').mockReturnValue(null)
    const user = userEvent.setup()
    renderWithQuery(<AttachmentList spaceId="7" attachments={ITEMS} />)

    // when
    await user.click(screen.getByRole('button', { name: '계약서.pdf' }))

    // then
    await vi.waitFor(() => expect(open).toHaveBeenCalledWith('https://files.example.com/signed', '_blank', 'noopener'))
    expect(called).toMatchObject({ itemId: '20' })
  })

  it('FE6-06: 첨부가 없으면 아무것도 그리지 않는다', () => {
    const { container } = renderWithQuery(<AttachmentList spaceId="7" attachments={[]} />)
    expect(container).toBeEmptyDOMElement()
  })
})
