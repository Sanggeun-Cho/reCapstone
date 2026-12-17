import { screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { http, HttpResponse } from 'msw'
import { describe, expect, it } from 'vitest'
import { routes } from '../../app/routes'
import { mockSignedIn } from '../../test/groupsApi'
import { HANDOVER_ID, REJECT_URL, handoverDetail, mockHandoverDetail } from '../../test/handoverApi'
import { renderRoutes } from '../../test/render'
import { server } from '../../test/server'

const PATH = `/handovers/${HANDOVER_ID}`

async function openRejectModal(user: ReturnType<typeof userEvent.setup>) {
  await user.click(await screen.findByRole('button', { name: '거부하기' }))
  return await screen.findByRole('dialog')
}

describe('거부 사유 창', () => {
  it('FE7-11: 사유가 비어 있으면 요청 없이 막고, 입력하면 POST한 뒤 취소 상태를 보인다', async () => {
    // 근거: 정책 5.4, 이슈 #62 FE7-11
    // given
    mockSignedIn()
    const state = mockHandoverDetail()
    let body: unknown
    let posts = 0
    server.use(
      http.post(REJECT_URL, async ({ request }) => {
        posts += 1
        body = await request.json()
        state.detail = handoverDetail({
          status: 'CANCELED',
          currentSigner: undefined,
          endedAt: '2026-12-11T05:00:00Z',
          cancellation: { by: { id: 1, name: '조상근', withdrawn: false }, at: '2026-12-11T05:00:00Z', reason: 'REJECTED', rejectionReason: '금액 불일치' },
        })
        return HttpResponse.json(state.detail)
      }),
    )
    const user = userEvent.setup()
    renderRoutes(routes, PATH)

    // when: 사유 없이 제출
    const dialog = await openRejectModal(user)
    await user.click(within(dialog).getByRole('button', { name: '거부' }))

    // then
    expect(await within(dialog).findByText('거부 사유를 입력해 주세요')).toBeInTheDocument()
    expect(posts).toBe(0)

    // when: 사유 입력 후 제출
    await user.type(within(dialog).getByLabelText('거부 사유'), '금액 불일치')
    await user.click(within(dialog).getByRole('button', { name: '거부' }))

    // then
    const region = await screen.findByRole('region', { name: '취소 정보' })
    expect(within(region).getByText('금액 불일치')).toBeInTheDocument()
    expect(body).toEqual({ reason: '금액 불일치' })
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument()
    expect(screen.queryByRole('button', { name: '거부하기' })).not.toBeInTheDocument()
  })

  it('FE7-11: 사유가 500자를 넘으면 요청 없이 막고, 500자는 보낼 수 있다', async () => {
    // 근거: 정책 5.4 (사유 1~500자), 이슈 #62 FE7-11
    // given
    mockSignedIn()
    mockHandoverDetail()
    let body: { reason?: string } | undefined
    server.use(
      http.post(REJECT_URL, async ({ request }) => {
        body = (await request.json()) as { reason?: string }
        return HttpResponse.json(handoverDetail({ status: 'CANCELED', currentSigner: undefined }))
      }),
    )
    const user = userEvent.setup()
    renderRoutes(routes, PATH)
    const dialog = await openRejectModal(user)
    const reason = within(dialog).getByLabelText('거부 사유')

    // when: 501자
    await user.click(reason)
    await user.paste('가'.repeat(501))
    await user.click(within(dialog).getByRole('button', { name: '거부' }))

    // then
    expect(await within(dialog).findByText('500자 이내로 입력해 주세요')).toBeInTheDocument()
    expect(body).toBeUndefined()

    // when: 500자
    await user.clear(reason)
    await user.click(reason)
    await user.paste('가'.repeat(500))
    await user.click(within(dialog).getByRole('button', { name: '거부' }))

    // then
    await screen.findByRole('region', { name: '취소 정보' })
    expect(body?.reason).toHaveLength(500)
  })
})
