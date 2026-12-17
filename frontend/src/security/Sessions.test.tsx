import { screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { http, HttpResponse } from 'msw'
import { describe, expect, it } from 'vitest'
import { csrfHandler } from '../test/api'
import { renderWithQuery } from '../test/render'
import { server } from '../test/server'
import { Sessions } from './Sessions'

const LIST = '*/api/v1/auth/sessions'
const base = { createdAt: '2026-12-16T00:00:00Z', lastUsedAt: '2026-12-16T01:00:00Z' }
const CURRENT = { ...base, id: 's1', device: 'Chrome · Windows', current: true }
const PHONE = { ...base, id: 's2', device: 'Safari · iPhone', current: false }
const TABLET = { ...base, id: 's3', device: 'Chrome · Android', current: false }

function waitGone(text: string) {
  return waitFor(() => expect(screen.queryByText(text)).not.toBeInTheDocument())
}

function mockList(initial: unknown[]) {
  let sessions = initial
  server.use(
    csrfHandler,
    http.get(LIST, () => HttpResponse.json(sessions)),
  )
  return (next: unknown[]) => {
    sessions = next
  }
}

describe('세션 목록', () => {
  it('FE1-22: 현재 세션에는 "이 기기" 표시가 있고 종료 버튼이 없다', async () => {
    // 근거: 이슈 #56 FE1-22, 정책 7.4
    // given
    mockList([CURRENT, PHONE])

    // when
    renderWithQuery(<Sessions />)

    // then
    const rows = await screen.findAllByRole('listitem')
    expect(rows).toHaveLength(2)
    expect(within(rows[0]!).getByText('이 기기')).toBeInTheDocument()
    expect(within(rows[0]!).queryByRole('button')).not.toBeInTheDocument()
    expect(within(rows[1]!).queryByText('이 기기')).not.toBeInTheDocument()
  })

  it('FE1-22: 세션 하나를 종료하면 DELETE를 호출하고 목록이 갱신된다', async () => {
    // 근거: 이슈 #56 FE1-22, 정책 7.4
    // given
    const setSessions = mockList([CURRENT, PHONE, TABLET])
    let deleted = ''
    server.use(
      http.delete(`${LIST}/:id`, ({ params }) => {
        deleted = String(params.id)
        setSessions([CURRENT, TABLET])
        return new HttpResponse(null, { status: 204 })
      }),
    )
    const user = userEvent.setup()
    renderWithQuery(<Sessions />)
    await screen.findByText('Safari · iPhone')

    // when
    await user.click(screen.getByRole('button', { name: 'Safari · iPhone 세션 종료' }))

    // then
    await waitGone('Safari · iPhone')
    expect(deleted).toBe('s2')
    expect(screen.getByText('Chrome · Android')).toBeInTheDocument()
  })

  it('FE1-22: 다른 기기 모두 종료를 누르면 현재 세션만 남는다', async () => {
    // 근거: 이슈 #56 FE1-22, 정책 7.4 (현재 기기를 뺀 나머지를 종료)
    // given
    const setSessions = mockList([CURRENT, PHONE, TABLET])
    let called = 0
    server.use(
      http.delete(LIST, () => {
        called += 1
        setSessions([CURRENT])
        return new HttpResponse(null, { status: 204 })
      }),
    )
    const user = userEvent.setup()
    renderWithQuery(<Sessions />)
    await screen.findByText('Safari · iPhone')

    // when
    await user.click(screen.getByRole('button', { name: '다른 기기 모두 종료' }))

    // then
    await waitGone('Safari · iPhone')
    expect(called).toBe(1)
    expect(screen.queryByText('Chrome · Android')).not.toBeInTheDocument()
    expect(screen.getByText('Chrome · Windows')).toBeInTheDocument()
  })
})
