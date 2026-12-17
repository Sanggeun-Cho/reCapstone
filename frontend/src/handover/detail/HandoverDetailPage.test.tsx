import { screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { http, HttpResponse } from 'msw'
import { describe, expect, it } from 'vitest'
import { routes } from '../../app/routes'
import { mockSignedIn } from '../../test/groupsApi'
import {
  ADMIN,
  HANDOVER_ID,
  HANDOVER_URL,
  RECEIVER,
  SIGN_URL,
  REJECT_URL,
  handoverDetail,
  mockHandoverDetail,
  problem,
} from '../../test/handoverApi'
import { MODULE_TYPES, MODULE_TYPES_URL } from '../../test/documentApi'
import { renderRoutes } from '../../test/render'
import { server } from '../../test/server'
import { SPACE_ID, mockSpace } from '../../test/spacesApi'
import { setViewportWidth } from '../../test/viewport'

const PATH = `/handovers/${HANDOVER_ID}`

const signedBy = (step: 'ASSIGNOR' | 'RECEIVER' | 'ADMIN', signer: { id: number; name: string; withdrawn: boolean }) => ({
  step,
  signer,
  signedAt: '2026-12-11T01:00:00Z',
})

describe('인계 상세 화면', () => {
  it('FE7-06: 내가 서명할 차례이면 서명하기·거부하기가 보이고, 다른 사람 차례이면 숨는다', async () => {
    // 근거: 정책 5.3, 이슈 #62 FE7-06
    // given: 인수자 차례(나는 인계자)
    mockSignedIn()
    mockHandoverDetail(handoverDetail({ status: 'RECEIVER_TURN', currentSigner: RECEIVER, signatures: [signedBy('ASSIGNOR', { id: 1, name: '조상근', withdrawn: false })] }))

    // when
    renderRoutes(routes, PATH)

    // then
    expect(await screen.findByRole('heading', { name: '인계 상세' })).toBeInTheDocument()
    expect(screen.queryByRole('button', { name: '서명하기' })).not.toBeInTheDocument()
    expect(screen.queryByRole('button', { name: '거부하기' })).not.toBeInTheDocument()
  })

  it('FE7-06: 내가 인계자 차례이면 서명하기·거부하기가 보이고 진행 막대가 지금 차례를 가리킨다', async () => {
    // 근거: 정책 5.3, 이슈 #62 FE7-06
    // given
    mockSignedIn()
    mockHandoverDetail()

    // when
    renderRoutes(routes, PATH)

    // then
    expect(await screen.findByRole('button', { name: '서명하기' })).toBeInTheDocument()
    expect(screen.getByRole('button', { name: '거부하기' })).toBeInTheDocument()
    const steps = screen.getByRole('list', { name: '진행 단계' })
    expect(within(steps).getByText('인계자').closest('li')).toHaveAttribute('aria-current', 'step')
    expect(within(steps).getByText('인수자').closest('li')).not.toHaveAttribute('aria-current')
    expect(screen.getByText('만료 시각')).toBeInTheDocument()
    expect(screen.getByText(/남은 시간/)).toBeInTheDocument()
  })

  it.each([
    ['HANDOVER_EXPIRED', '인계 기한이 지나 취소되었습니다. 담당자가 인계를 다시 시작해야 합니다.'],
    ['HANDOVER_ENDED', '이미 끝난 인계입니다. 인계 기록을 확인해 주세요.'],
  ])('FE7-10: 서명 중 409 %s이면 안내하고 서명·거부 버튼을 없앤다', async (code, message) => {
    // 근거: 정책 5.3, 5.5, 이슈 #62 FE7-10
    // given
    mockSignedIn()
    mockHandoverDetail()
    server.use(http.post(SIGN_URL, () => problem(409, code, '끝난 인계')))
    const user = userEvent.setup()
    renderRoutes(routes, PATH)

    // when
    await user.click(await screen.findByRole('button', { name: '서명하기' }))
    await user.type(within(await screen.findByRole('dialog')).getByLabelText('비밀번호'), 'pw-1234')
    await user.click(within(screen.getByRole('dialog')).getByRole('button', { name: '서명' }))

    // then
    expect(await screen.findByText(message)).toBeInTheDocument()
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument()
    expect(screen.queryByRole('button', { name: '서명하기' })).not.toBeInTheDocument()
    expect(screen.queryByRole('button', { name: '거부하기' })).not.toBeInTheDocument()
  })

  it('FE7-10: 거부 중 409 HANDOVER_EXPIRED이면 안내하고 서명·거부 버튼을 없앤다', async () => {
    // 근거: 정책 5.4, 5.5, 이슈 #62 FE7-10
    // given
    mockSignedIn()
    mockHandoverDetail()
    server.use(http.post(REJECT_URL, () => problem(409, 'HANDOVER_EXPIRED', '기한 지남')))
    const user = userEvent.setup()
    renderRoutes(routes, PATH)

    // when
    await user.click(await screen.findByRole('button', { name: '거부하기' }))
    await user.type(within(await screen.findByRole('dialog')).getByLabelText('거부 사유'), '금액 불일치')
    await user.click(within(screen.getByRole('dialog')).getByRole('button', { name: '거부' }))

    // then
    expect(await screen.findByText('인계 기한이 지나 취소되었습니다. 담당자가 인계를 다시 시작해야 합니다.')).toBeInTheDocument()
    expect(screen.queryByRole('button', { name: '서명하기' })).not.toBeInTheDocument()
    expect(screen.queryByRole('button', { name: '거부하기' })).not.toBeInTheDocument()
  })

  it('FE7-12: 관리자(OWNER)가 인계자를 겸하면 인계자 차례와 관리자 차례에 각각 서명 버튼이 나온다', async () => {
    // 근거: 정책 5.3, 이슈 #62 FE7-12
    // given: 인계자(나, id 1)가 OWNER이기도 하다. 인계자 차례
    mockSignedIn()
    const state = mockHandoverDetail()

    // when
    const view = renderRoutes(routes, PATH)

    // then
    expect(await screen.findByRole('button', { name: '서명하기' })).toBeInTheDocument()
    view.unmount()

    // given: 인계자·인수자 서명 뒤 관리자 차례(나)
    state.detail = handoverDetail({
      status: 'ADMIN_TURN',
      currentSigner: { id: 1, name: '조상근', withdrawn: false },
      signatures: [signedBy('ASSIGNOR', { id: 1, name: '조상근', withdrawn: false }), signedBy('RECEIVER', RECEIVER)],
    })

    // when
    renderRoutes(routes, PATH)

    // then
    expect(await screen.findByRole('button', { name: '서명하기' })).toBeInTheDocument()
    const table = screen.getByRole('table', { name: '서명 현황' })
    expect(within(table).getByText('대기')).toBeInTheDocument()
  })

  it('FE7-13: 완료된 인계는 서명 3건을 보이고 문서 보기로 스냅샷을 연다', async () => {
    // 근거: 정책 5.3, 5.6, 이슈 #62 FE7-13
    // given
    mockSignedIn()
    mockSpace({ role: 'OWNER' })
    server.use(http.get(MODULE_TYPES_URL, () => HttpResponse.json(MODULE_TYPES)))
    mockHandoverDetail(
      handoverDetail({
        status: 'COMPLETED',
        currentSigner: undefined,
        endedAt: '2026-12-12T01:00:00Z',
        signatures: [signedBy('ASSIGNOR', { id: 1, name: '조상근', withdrawn: false }), signedBy('RECEIVER', RECEIVER), signedBy('ADMIN', ADMIN)],
      }),
    )
    const user = userEvent.setup()

    // when
    renderRoutes(routes, PATH)

    // then
    const table = await screen.findByRole('table', { name: '서명 현황' })
    const rows = within(table).getAllByRole('row').slice(1)
    expect(rows).toHaveLength(3)
    expect(rows[0]).toHaveTextContent('조상근')
    expect(rows[1]).toHaveTextContent('이인수')
    expect(rows[2]).toHaveTextContent('박관리')
    expect(screen.queryByRole('button', { name: '서명하기' })).not.toBeInTheDocument()
    await user.click(screen.getByRole('button', { name: '문서 보기' }))
    expect(await screen.findByRole('dialog')).toHaveTextContent('재무 인수인계서')
  })

  it('FE7-14: 취소된 인계는 거부자·사유·시각·유형을 보인다', async () => {
    // 근거: 정책 5.4, 이슈 #62 FE7-14
    // given
    mockSignedIn()
    mockHandoverDetail(
      handoverDetail({
        status: 'CANCELED',
        currentSigner: undefined,
        endedAt: '2026-12-11T05:00:00Z',
        cancellation: { by: RECEIVER, at: '2026-12-11T05:00:00Z', reason: 'REJECTED', rejectionReason: '금액이 맞지 않아요' },
      }),
    )

    // when
    renderRoutes(routes, PATH)

    // then
    const region = await screen.findByRole('region', { name: '취소 정보' })
    expect(within(region).getByText('이인수')).toBeInTheDocument()
    expect(within(region).getByText('금액이 맞지 않아요')).toBeInTheDocument()
    expect(within(region).getByText('2026-12-11 14:00')).toBeInTheDocument()
    expect(within(region).getByText('거부')).toBeInTheDocument()
    expect(screen.queryByRole('button', { name: '서명하기' })).not.toBeInTheDocument()
  })

  it.each([403, 404])('FE7-16: 접근 권한이 없거나 없는 인계(%i)는 안내 화면을 보인다', async (status) => {
    // 근거: 정책 5.6, 이슈 #62 FE7-16
    // given
    mockSignedIn()
    server.use(http.get(HANDOVER_URL, () => problem(status, status === 403 ? 'ACCESS_DENIED' : 'NOT_FOUND', '볼 수 없음')))

    // when
    renderRoutes(routes, PATH)

    // then
    expect(await screen.findByRole('heading', { name: '이 인계를 볼 수 없어요' })).toBeInTheDocument()
    expect(screen.getByRole('link', { name: '대시보드로' })).toHaveAttribute('href', '/')
  })

  it('FE7-17: 모바일 폭에서도 상세에서 서명·거부할 수 있고, 시작 화면은 PC 안내를 보인다', async () => {
    // 근거: docs/intent/프론트-화면-구조.md, 이슈 #62 FE7-17
    // given
    setViewportWidth(375)
    mockSignedIn()
    mockHandoverDetail()

    // when
    const detail = renderRoutes(routes, PATH)

    // then
    expect(await screen.findByRole('button', { name: '서명하기' })).toBeInTheDocument()
    expect(screen.getByRole('button', { name: '거부하기' })).toBeInTheDocument()
    detail.unmount()

    // given
    mockSpace({ role: 'ASSIGNEE' })

    // when
    renderRoutes(routes, `/spaces/${SPACE_ID}/handovers/new`)

    // then
    expect(await screen.findByRole('heading', { name: 'PC에서 편집할 수 있어요' })).toBeInTheDocument()
    expect(screen.queryByLabelText('인수자 이메일')).not.toBeInTheDocument()
  })

  it('FE7-18: 불러오는 동안 스켈레톤을 보인다', async () => {
    // 근거: 이슈 #62 FE7-18
    // given: 응답이 오지 않는 상태
    mockSignedIn()
    let release: () => void = () => {}
    const gate = new Promise<void>((resolve) => (release = resolve))
    server.use(
      http.get(HANDOVER_URL, async () => {
        await gate
        return HttpResponse.json(handoverDetail())
      }),
    )

    // when
    renderRoutes(routes, PATH)

    // then
    expect(await screen.findByRole('status', { name: '인계를 불러오는 중' })).toBeInTheDocument()
    release()
    expect(await screen.findByRole('heading', { name: '인계 상세' })).toBeInTheDocument()
  })
})
