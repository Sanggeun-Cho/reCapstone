import { screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { http, HttpResponse } from 'msw'
import { describe, expect, it } from 'vitest'
import { routes } from '../app/routes'
import { problem } from '../test/api'
import { renderRoutes } from '../test/render'
import { server } from '../test/server'
import { ITEM_URL, SPACE_ID, file, mockDrive, mockSpace } from '../test/spacesApi'

const PATH = `/spaces/${SPACE_ID}/files`

describe('이름 바꾸기 창', () => {
  it('FE4-14: 새 이름을 입력하면 PATCH 뒤 목록의 이름이 바뀐다', async () => {
    // 근거: 정책 8.3, 이슈 #59 FE4-14
    // given
    mockSpace({ role: 'ASSIGNEE' })
    const drive = mockDrive({ '': [file(20, '계약서.pdf')] })
    let patched: unknown
    server.use(
      http.patch(ITEM_URL, async ({ request, params }) => {
        patched = { id: params.itemId, body: await request.json() }
        drive.rename(20, '계약서_최종.pdf')
        return HttpResponse.json(file(20, '계약서_최종.pdf'))
      }),
    )
    const user = userEvent.setup()
    renderRoutes(routes, PATH)

    // when
    await user.click(await screen.findByRole('button', { name: '계약서.pdf 이름 변경' }))
    const dialog = await screen.findByRole('dialog', { name: '이름 변경' })
    const input = within(dialog).getByLabelText('새 이름')
    expect(input).toHaveValue('계약서.pdf')
    await user.clear(input)
    await user.type(input, '계약서_최종.pdf')
    await user.click(within(dialog).getByRole('button', { name: '변경' }))

    // then
    expect(await screen.findByText('계약서_최종.pdf')).toBeInTheDocument()
    expect(patched).toEqual({ id: '20', body: { name: '계약서_최종.pdf' } })
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument()
  })

  it('FE4-14: 쓸 수 없는 이름이면 오류 문구를 창 안에 보여 준다', async () => {
    // 근거: 정책 8.3, 이슈 #59 FE4-14
    // given
    mockSpace({ role: 'ASSIGNEE' })
    mockDrive({ '': [file(20, '계약서.pdf')] })
    server.use(http.patch(ITEM_URL, () => problem(400, 'INVALID_ITEM_NAME', '이름 오류')))
    const user = userEvent.setup()
    renderRoutes(routes, PATH)

    // when
    await user.click(await screen.findByRole('button', { name: '계약서.pdf 이름 변경' }))
    const dialog = await screen.findByRole('dialog', { name: '이름 변경' })
    await user.type(within(dialog).getByLabelText('새 이름'), '/')
    await user.click(within(dialog).getByRole('button', { name: '변경' }))

    // then
    expect(await within(dialog).findByText('쓸 수 없는 이름입니다. 다른 이름을 입력해 주세요.')).toBeInTheDocument()
  })

  it('FE4-14: 같은 이름이 있으면 409 문구를 창 안에 보여 준다', async () => {
    // 근거: 정책 8.3, 이슈 #59 FE4-14
    // given
    mockSpace({ role: 'ASSIGNEE' })
    mockDrive({ '': [file(20, '계약서.pdf'), file(21, '명세.pdf')] })
    server.use(http.patch(ITEM_URL, () => problem(409, 'NAME_CONFLICT', '이름 중복')))
    const user = userEvent.setup()
    renderRoutes(routes, PATH)

    // when
    await user.click(await screen.findByRole('button', { name: '계약서.pdf 이름 변경' }))
    const dialog = await screen.findByRole('dialog', { name: '이름 변경' })
    const input = within(dialog).getByLabelText('새 이름')
    await user.clear(input)
    await user.type(input, '명세.pdf')
    await user.click(within(dialog).getByRole('button', { name: '변경' }))

    // then
    expect(await within(dialog).findByText('같은 폴더에 같은 이름이 있습니다. 다른 이름을 써 주세요.')).toBeInTheDocument()
  })
})
