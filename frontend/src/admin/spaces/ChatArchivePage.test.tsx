import { screen, within } from '@testing-library/react'
import { HttpResponse } from 'msw'
import { describe, expect, it } from 'vitest'
import { routes } from '../../app/routes'
import { CHAT_ARCHIVES_URL, chatArchive, mockOperator, pageOf, record } from '../../test/adminApi'
import { renderRoutes } from '../../test/render'

describe('지워진 대화 기록', () => {
  it('FE9-22: 질문·답변·질문한 사람·보관 기한을 보여 준다', async () => {
    // 근거: 이슈 #64 FE9-22, 정책 10.6, 6.3 제3항 (지워진 때부터 90일 보관)
    // given: 2026-12-10 09:00(KST)에 지워졌으니 보관 기한은 90일 뒤인 2027-03-10
    mockOperator()
    const calls = record('get', CHAT_ARCHIVES_URL, () => HttpResponse.json(pageOf([chatArchive(1, { resetAt: '2026-12-10T00:00:00Z' })])))

    // when
    renderRoutes(routes, '/admin/spaces/5/chat-archives')

    // then
    const table = within(await screen.findByRole('table', { name: '지워진 대화 기록' }))
    expect(table.getByText('정산 마감일이 언제예요?')).toBeInTheDocument()
    expect(table.getByText('매월 말일입니다.')).toBeInTheDocument()
    expect(table.getByText('박인수')).toBeInTheDocument()
    expect(table.getByText('2026-12-10 09:00')).toBeInTheDocument()
    expect(table.getByText('2027-03-10')).toBeInTheDocument()
    expect(calls[0]?.params.spaceId).toBe('5')
    expect(calls[0]?.search.get('page')).toBe('1')
  })

  it('FE9-22: 기록이 없으면 빈 상태 안내를 보여 준다', async () => {
    // 근거: 이슈 #64 FE9-22 "빈 상태"
    // given
    mockOperator()
    record('get', CHAT_ARCHIVES_URL, () => HttpResponse.json(pageOf([])))

    // when
    renderRoutes(routes, '/admin/spaces/5/chat-archives')

    // then
    expect(await screen.findByText('지워진 대화 기록이 없어요')).toBeInTheDocument()
    expect(screen.queryByRole('table')).not.toBeInTheDocument()
  })

  it('FE9-22: 읽을 수 없는 과거 기록의 출처는 비어 있어도 화면이 깨지지 않고, 출처가 있으면 이름을 보인다', async () => {
    // 근거: 이슈 #64 FE9-22 (명세에 없는 경계를 더함), 백엔드 `ChatArchiveRes.sources`(없을 수 있음)
    // given
    mockOperator()
    record('get', CHAT_ARCHIVES_URL, () =>
      HttpResponse.json(
        pageOf([
          { id: 1, user: { id: 8, name: '박인수' }, question: '질문 A', answer: '답 A', askedAt: '2026-12-01T00:00:00Z', resetAt: '2026-12-10T00:00:00Z' },
          {
            id: 2,
            user: { id: 8, name: '박인수' },
            question: '질문 B',
            answer: '답 B',
            askedAt: '2026-12-02T00:00:00Z',
            resetAt: '2026-12-10T00:00:00Z',
            sources: [{ type: 'FILE', name: '정산표.xlsx' }],
          },
        ]),
      ),
    )

    // when
    renderRoutes(routes, '/admin/spaces/5/chat-archives')

    // then
    const table = within(await screen.findByRole('table', { name: '지워진 대화 기록' }))
    expect(table.getByText('질문 A')).toBeInTheDocument()
    expect(table.getByText('정산표.xlsx')).toBeInTheDocument()
  })
})
