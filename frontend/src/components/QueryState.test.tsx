import { useQuery } from '@tanstack/react-query'
import { screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { delay, http, HttpResponse } from 'msw'
import { describe, expect, it } from 'vitest'
import { api } from '../api/client'
import { renderWithQuery } from '../test/render'
import { server } from '../test/server'
import { QueryState } from './QueryState'

const URL = '*/api/v1/test-items'

function Items() {
  const query = useQuery({ queryKey: ['test-items'], queryFn: () => api.get<{ name: string }>('/test-items') })
  return <QueryState query={query}>{(data) => <p>항목: {data.name}</p>}</QueryState>
}

describe('공용 로딩·오류 표시', () => {
  it('FE0-13: 쿼리가 로딩 중이면 로딩 표시를 보여 준다', async () => {
    // 근거: 이슈 #55 테스트 명세 FE0-13
    // given
    server.use(http.get(URL, async () => {
      await delay('infinite')
      return HttpResponse.json({ name: '안 옴' })
    }))

    // when
    renderWithQuery(<Items />)

    // then
    expect(await screen.findByRole('status')).toHaveTextContent('불러오는 중')
  })

  it('FE0-13: 500 응답이면 메시지와 "다시 시도" 버튼을 보이고, 누르면 다시 불러온다', async () => {
    // 근거: 이슈 #55 테스트 명세 FE0-13
    // given: 첫 요청은 500, 다시 시도하면 200
    let calls = 0
    server.use(http.get(URL, () => {
      calls += 1
      if (calls === 1) {
        return HttpResponse.json(
          { status: 500, code: 'INTERNAL_ERROR', detail: '요청을 처리하지 못했습니다. 잠시 뒤 다시 시도해 주세요.' },
          { status: 500, headers: { 'Content-Type': 'application/problem+json' } },
        )
      }
      return HttpResponse.json({ name: '첫 항목' })
    }))

    // when
    renderWithQuery(<Items />)

    // then
    const alert = await screen.findByRole('alert')
    expect(alert).toHaveTextContent('요청을 처리하지 못했습니다. 잠시 뒤 다시 시도해 주세요.')

    // when
    await userEvent.click(screen.getByRole('button', { name: '다시 시도' }))

    // then
    expect(await screen.findByText('항목: 첫 항목')).toBeInTheDocument()
    expect(calls).toBe(2)
  })
})
