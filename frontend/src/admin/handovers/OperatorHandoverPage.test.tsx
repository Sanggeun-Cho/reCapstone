import { screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { http, HttpResponse } from 'msw'
import { describe, expect, it } from 'vitest'
import { routes } from '../../app/routes'
import { CANCELLATION_URL, HANDOVER_URL, handoverDetail, mockOperator, NO_CONTENT, record, type HandoverDetail } from '../../test/adminApi'
import { submitAction } from '../../test/adminUi'
import { problem } from '../../test/api'
import { renderRoutes } from '../../test/render'
import { server } from '../../test/server'

function openHandover(initial: HandoverDetail = handoverDetail()) {
  const state = { detail: initial }
  mockOperator()
  server.use(http.get(HANDOVER_URL, () => HttpResponse.json(state.detail)))
  renderRoutes(routes, `/admin/handovers/${initial.id}`)
  return state
}

const info = async () => within(await screen.findByLabelText('인계 정보'))

describe('운영자 인계 상세', () => {
  it('FE9-19: 진행 중인 인계를 사유와 재확인으로 강제 취소하면 상태가 취소로 바뀌고 버튼이 사라진다', async () => {
    // 근거: 이슈 #64 FE9-19, 정책 10.7 제4항
    // given
    const state = openHandover()
    const calls = record('post', CANCELLATION_URL, () => {
      state.detail = handoverDetail({ status: 'CANCELED', endedAt: '2026-12-18T00:00:00Z', cancellation: { reason: 'OPERATOR_CANCELLED' } })
      return NO_CONTENT()
    })
    expect(await (await info()).findByText('인수자 차례')).toBeInTheDocument()

    // when
    await userEvent.click(screen.getByRole('button', { name: '강제 취소' }))
    await submitAction('인계 강제 취소', '강제 취소')

    // then
    expect(await (await info()).findByText('취소 (운영자 취소)')).toBeInTheDocument()
    expect(screen.queryByRole('button', { name: '강제 취소' })).not.toBeInTheDocument()
    expect(calls[0]?.params.handoverId).toBe('9')
    expect(calls[0]?.body).toEqual({ reason: '약관 위반 신고', reauth: { code: '123456' } })
  })

  it.each([
    ['HANDOVER_ENDED', '이미 끝난 인계입니다.'],
    ['HANDOVER_EXPIRED', '인계 기한이 지나 취소되었습니다.'],
  ])('FE9-20: 이미 끝난 인계를 취소하면(%s) 오류 문구를 보이고 강제 취소 버튼을 없앤다', async (code, message) => {
    // 근거: 이슈 #64 FE9-20, 정책 10.7 제4항 (끝났거나 기한이 지난 인계는 취소할 수 없다)
    // given
    openHandover()
    record('post', CANCELLATION_URL, () => problem(409, code, '이미 끝남'))
    await (await info()).findByText('인수자 차례')

    // when
    await userEvent.click(screen.getByRole('button', { name: '강제 취소' }))
    await submitAction('인계 강제 취소', '강제 취소')

    // then
    expect(await screen.findByRole('alert')).toHaveTextContent(message)
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument()
    expect(screen.queryByRole('button', { name: '강제 취소' })).not.toBeInTheDocument()
  })

  it('FE9-19: 이미 끝난 인계에는 처음부터 강제 취소 버튼이 없다', async () => {
    // 근거: 이슈 #64 FE9-19 (명세에 없는 경계를 더함), 정책 10.7 제4항
    // given
    openHandover(handoverDetail({ status: 'COMPLETED', endedAt: '2026-12-17T00:00:00Z' }))

    // then
    expect(await (await info()).findByText('완료')).toBeInTheDocument()
    expect(screen.queryByRole('button', { name: '강제 취소' })).not.toBeInTheDocument()
  })

  it('FE9-19: 기한이 지난 진행 중 인계에도 강제 취소 버튼이 없다', async () => {
    // 근거: 이슈 #64 FE9-19 (명세에 없는 경계를 더함), 정책 10.7 제4항 (기한이 지난 인계는 취소할 수 없다)
    // given: 기한이 어제인데 상태는 아직 진행 중(정리 작업 전)
    openHandover(handoverDetail({ expiresAt: '2020-01-01T00:00:00Z' }))

    // then
    await (await info()).findByText('인수자 차례')
    expect(screen.queryByRole('button', { name: '강제 취소' })).not.toBeInTheDocument()
  })

  it('FE9-19: 인계자·인수자·시작·기한과 스페이스 링크를 보여 준다', async () => {
    // 근거: 이슈 #64 범위 `/admin/handovers/:handoverId` (명세에 없는 확인을 더함), 정책 10.6
    // given
    openHandover()

    // then
    expect(await (await info()).findByText('김인계')).toBeInTheDocument()
    expect((await info()).getByText('박인수')).toBeInTheDocument()
    expect((await info()).getByText('2026-12-15 09:00')).toBeInTheDocument()
    expect((await info()).getByText('2026-12-29 09:00')).toBeInTheDocument()
    expect(screen.getByRole('link', { name: '스페이스 보기' })).toHaveAttribute('href', '/admin/spaces/5')
  })
})
