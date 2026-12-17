import { screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { http, HttpResponse } from 'msw'
import { describe, expect, it, vi } from 'vitest'
import { routes } from '../app/routes'
import { renderRoutes } from '../test/render'
import { server } from '../test/server'
import { FILES_URL, SPACE_ID, file, mockDrive, mockSpace } from '../test/spacesApi'

const PATH = `/spaces/${SPACE_ID}/files`

function setup() {
  mockSpace({ role: 'ASSIGNEE' })
  mockDrive({ '': [file(20, '계약서.pdf')] })
  const searches: string[] = []
  server.use(
    http.post(FILES_URL, ({ request }) => {
      searches.push(new URL(request.url).search)
      return HttpResponse.json({ created: [], skipped: [], failed: [] }, { status: 201 })
    }),
  )
  renderRoutes(routes, PATH)
  return searches
}

describe('같은 이름 파일 올리기', () => {
  it('FE4-12: 같은 이름의 파일이 있으면 묻고, 덮어쓰기를 고르면 onConflict=REPLACE로 보낸다', async () => {
    // 근거: 정책 8.4, 이슈 #59 FE4-12
    // given
    const searches = setup()
    const user = userEvent.setup()

    // when
    await user.upload(await screen.findByLabelText('업로드할 파일'), new File(['a'], '계약서.pdf'))
    const dialog = await screen.findByRole('dialog', { name: '같은 이름의 파일이 있어요' })
    expect(dialog).toHaveTextContent('계약서.pdf')
    await user.click(within(dialog).getByRole('button', { name: '덮어쓰기' }))

    // then
    await vi.waitFor(() => expect(searches).toEqual(['?onConflict=REPLACE']))
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument()
  })

  it('FE4-12: 둘 다 유지를 고르면 onConflict=RENAME으로 보내고, 취소하면 보내지 않는다', async () => {
    // 근거: 정책 8.4, 이슈 #59 FE4-12
    // given
    const searches = setup()
    const user = userEvent.setup()
    const input = await screen.findByLabelText('업로드할 파일')

    // when: 취소
    await user.upload(input, new File(['a'], '계약서.pdf'))
    await user.click(within(await screen.findByRole('dialog')).getByRole('button', { name: '취소' }))
    expect(searches).toEqual([])

    // when: 둘 다 유지
    await user.upload(input, new File(['a'], '계약서.pdf'))
    await user.click(within(await screen.findByRole('dialog')).getByRole('button', { name: '둘 다 유지' }))

    // then
    await vi.waitFor(() => expect(searches).toEqual(['?onConflict=RENAME']))
  })
})
