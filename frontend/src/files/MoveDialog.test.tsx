import { screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { http, HttpResponse } from 'msw'
import { describe, expect, it } from 'vitest'
import { routes } from '../app/routes'
import { problem } from '../test/api'
import { renderRoutes } from '../test/render'
import { server } from '../test/server'
import { MOVE_URL, SPACE_ID, file, folder, mockDrive, mockSpace } from '../test/spacesApi'

const PATH = `/spaces/${SPACE_ID}/files`

function tree() {
  return { '': [folder(12, '자료'), folder(13, '보관'), file(20, '계약서.pdf')], '12': [folder(14, '2026')], '13': [], '14': [] }
}

describe('옮기기 창', () => {
  it('FE4-15: 폴더를 골라 옮기면 POST 뒤 원래 목록에서 사라진다', async () => {
    // 근거: 정책 8.3, 이슈 #59 FE4-15
    // given
    mockSpace({ role: 'ASSIGNEE' })
    const drive = mockDrive(tree())
    let moved: unknown
    server.use(
      http.post(MOVE_URL, async ({ request, params }) => {
        moved = { id: params.itemId, body: await request.json() }
        drive.move(20, '12')
        return HttpResponse.json(file(20, '계약서.pdf'))
      }),
    )
    const user = userEvent.setup()
    renderRoutes(routes, PATH)

    // when
    await user.click(await screen.findByRole('button', { name: '계약서.pdf 이동' }))
    const dialog = await screen.findByRole('dialog', { name: '이동' })
    await user.click(await within(dialog).findByRole('button', { name: '자료' }))
    await within(dialog).findByText('2026')
    await user.click(within(dialog).getByRole('button', { name: '여기로 이동' }))

    // then
    await screen.findByRole('table', { name: '파일 목록' })
    expect(screen.queryByText('계약서.pdf')).not.toBeInTheDocument()
    expect(moved).toEqual({ id: '20', body: { targetFolderId: 12 } })
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument()
  })

  it('FE4-15: 옮기는 폴더 자신은 고를 수 있는 목록에 나오지 않는다', async () => {
    // 근거: 정책 8.3(자기 자신·하위로 이동 금지), 이슈 #59 FE4-15
    // given
    mockSpace({ role: 'ASSIGNEE' })
    mockDrive(tree())
    const user = userEvent.setup()
    renderRoutes(routes, PATH)

    // when
    await user.click(await screen.findByRole('button', { name: '자료 이동' }))
    const dialog = await screen.findByRole('dialog', { name: '이동' })

    // then
    expect(await within(dialog).findByRole('button', { name: '보관' })).toBeInTheDocument()
    expect(within(dialog).queryByRole('button', { name: '자료' })).not.toBeInTheDocument()
  })

  it('FE4-15: 옮길 수 없는 위치면 INVALID_MOVE_TARGET 문구를 창 안에 보여 준다', async () => {
    // 근거: 정책 8.3, 이슈 #59 FE4-15
    // given
    mockSpace({ role: 'ASSIGNEE' })
    mockDrive(tree())
    server.use(http.post(MOVE_URL, () => problem(400, 'INVALID_MOVE_TARGET', '이동 불가')))
    const user = userEvent.setup()
    renderRoutes(routes, PATH)

    // when
    await user.click(await screen.findByRole('button', { name: '계약서.pdf 이동' }))
    const dialog = await screen.findByRole('dialog', { name: '이동' })
    await user.click(await within(dialog).findByRole('button', { name: '보관' }))
    await user.click(within(dialog).getByRole('button', { name: '여기로 이동' }))

    // then
    expect(await within(dialog).findByText('그 위치로 옮길 수 없습니다. 다른 폴더를 골라 주세요.')).toBeInTheDocument()
  })
})
