import { screen, within } from '@testing-library/react'
import { http, HttpResponse } from 'msw'
import { describe, expect, it } from 'vitest'
import { routes } from '../../app/routes'
import { mockOperator, OVERVIEW_URL, overview, TRENDS_URL, trends } from '../../test/adminApi'
import { problem } from '../../test/api'
import { renderRoutes } from '../../test/render'
import { server } from '../../test/server'

describe('운영 현황 카드', () => {
  it('FE9-05: /admin을 열면 카드 7종의 수치를 보여 준다', async () => {
    // 근거: 이슈 #64 화면 설계 "통계: 카드(이용자·운영자·그룹·스페이스·인계·파일·자료 반영)", 정책 10.5
    // given
    mockOperator()
    server.use(
      http.get(OVERVIEW_URL, () => HttpResponse.json(overview())),
      http.get(TRENDS_URL, () => HttpResponse.json(trends())),
    )

    // when
    renderRoutes(routes, '/admin')

    // then
    const card = async (name: string) => within(await screen.findByRole('group', { name }))
    const users = await card('이용자')
    expect(users.getByText('120')).toBeInTheDocument()
    expect(users.getByText(/탈퇴/)).toHaveTextContent('7')
    expect(users.getByText(/2단계 인증/)).toHaveTextContent('90')
    expect((await card('운영자')).getByText('3')).toBeInTheDocument()
    const groups = await card('그룹')
    expect(groups.getByText('14')).toBeInTheDocument()
    expect(groups.getByText(/보관/)).toHaveTextContent('2')
    const spaces = await card('스페이스')
    expect(spaces.getByText('31')).toBeInTheDocument()
    expect(spaces.getByText(/보관/)).toHaveTextContent('4')
    expect(spaces.getByText(/담당자 없음/)).toHaveTextContent('5')
    expect((await card('진행 중 인계')).getByText('6')).toBeInTheDocument()
    const files = await card('파일')
    expect(files.getByText('482')).toBeInTheDocument()
    expect(files.getByText('5MB')).toBeInTheDocument()
    const knowledge = await card('자료 반영')
    expect(knowledge.getByText(/대기/)).toHaveTextContent('8')
    expect(knowledge.getByText(/실패/)).toHaveTextContent('1')
    expect(knowledge.getByText(/미지원/)).toHaveTextContent('2')
    expect(screen.getAllByRole('group')).toHaveLength(7)
  })

  it('FE9-05: 현황을 불러오지 못하면 오류와 다시 시도 버튼을 보여 준다', async () => {
    // 근거: 이슈 #64 화면 설계 (명세에 없는 실패 경로를 더함), 정책 10.2 `OPERATOR_TWO_FACTOR_REQUIRED`
    // given
    mockOperator()
    server.use(
      http.get(OVERVIEW_URL, () => problem(403, 'OPERATOR_TWO_FACTOR_REQUIRED', '2FA 필요')),
      http.get(TRENDS_URL, () => HttpResponse.json(trends())),
    )

    // when
    renderRoutes(routes, '/admin')

    // then
    const alert = await screen.findByRole('alert')
    expect(alert).toHaveTextContent('2단계 인증을 먼저 등록')
    expect(within(alert).getByRole('button', { name: '다시 시도' })).toBeInTheDocument()
  })
})
