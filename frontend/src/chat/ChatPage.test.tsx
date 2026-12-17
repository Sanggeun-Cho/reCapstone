import { screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { http, HttpResponse } from 'msw'
import { describe, expect, it } from 'vitest'
import { routes } from '../app/routes'
import { csrfHandler, problem } from '../test/api'
import { CHAT_MESSAGES_URL, chatMessage, documentSource, knowledge, mockChat } from '../test/chatApi'
import { renderRoutes } from '../test/render'
import { server } from '../test/server'
import { SPACE_ID, mockSpace } from '../test/spacesApi'
import { setViewportWidth } from '../test/viewport'

const PATH = `/spaces/${SPACE_ID}/chat`

/** 응답을 release()로 풀어 줄 때까지 붙잡아 두는 POST 핸들러. 보낸 본문은 bodies에 쌓인다. */
function holdAsk(reply: ReturnType<typeof chatMessage>) {
  let release: () => void = () => {}
  const gate = new Promise<void>((resolve) => {
    release = resolve
  })
  const bodies: unknown[] = []
  server.use(
    csrfHandler,
    http.post(CHAT_MESSAGES_URL, async ({ request }) => {
      bodies.push(await request.json())
      await gate
      return HttpResponse.json(reply, { status: 201 })
    }),
  )
  return { release, bodies }
}

function failAsk(status: number, code: string, detail: string, extra: Record<string, unknown> = {}) {
  server.use(csrfHandler, http.post(CHAT_MESSAGES_URL, () => problem(status, code, detail, extra)))
}

async function ask(user: ReturnType<typeof userEvent.setup>, text: string) {
  await user.type(await screen.findByRole('textbox', { name: '질문' }), text)
  await user.click(screen.getByRole('button', { name: '보내기' }))
}

describe('챗봇 화면', () => {
  it('FE8-01: 대화 기록 3건을 질문·답변 짝으로 시간순(오래된 것부터)으로 보여 준다', async () => {
    // 근거: 이슈 #63 FE8-01, 정책 6.3
    // given
    mockSpace({ role: 'ASSIGNEE' })
    mockChat({
      history: () => ({
        items: [
          chatMessage(1, '첫 질문', '첫 답변'),
          chatMessage(2, '둘째 질문', '둘째 답변'),
          chatMessage(3, '셋째 질문', '셋째 답변'),
        ],
      }),
    })

    // when
    renderRoutes(routes, PATH)
    const log = await screen.findByRole('log', { name: '대화 기록' })

    // then
    const text = log.textContent ?? ''
    const order = ['첫 질문', '첫 답변', '둘째 질문', '둘째 답변', '셋째 질문', '셋째 답변'].map((part) => text.indexOf(part))
    expect(order.every((index) => index >= 0)).toBe(true)
    expect(order).toEqual([...order].sort((a, b) => a - b))
  })

  it('FE8-01: 답변에 근거가 있으면 답변 아래에 근거 목록이 보인다', async () => {
    // 근거: 이슈 #63 "화면 설계"
    // given
    mockSpace({ role: 'ASSIGNEE' })
    mockChat({ history: () => ({ items: [chatMessage(1, '결산?', '월말에 합니다', [documentSource({ moduleTitle: '월 결산' })])] }) })

    // when
    renderRoutes(routes, PATH)

    // then
    const sources = await screen.findByRole('list', { name: '근거 목록' })
    expect(within(sources).getByRole('link', { name: /월 결산/ })).toBeInTheDocument()
  })

  it('FE8-02: 기록이 없으면 빈 상태와 예시 질문을 보이고, 예시를 누르면 입력창에 채워진다', async () => {
    // 근거: 이슈 #63 FE8-02
    // given
    mockSpace({ role: 'ASSIGNEE' })
    mockChat()
    const user = userEvent.setup()

    // when
    renderRoutes(routes, PATH)

    // then
    expect(await screen.findByText('아직 질문이 없어요')).toBeInTheDocument()
    const examples = within(screen.getByRole('group', { name: '예시 질문' })).getAllByRole('button')
    expect(examples.length).toBeGreaterThan(0)

    // when
    await user.click(examples[0]!)

    // then
    expect(screen.getByRole('textbox', { name: '질문' })).toHaveValue(examples[0]!.textContent)
  })

  it('FE8-03: 질문을 보내면 내 말풍선이 즉시 보이고 대기 표시 뒤 답변으로 교체된다', async () => {
    // 근거: 이슈 #63 FE8-03, 정책 6.1(스트리밍 없음)
    // given
    mockSpace({ role: 'ASSIGNEE' })
    mockChat()
    const held = holdAsk(chatMessage(9, '결산은 언제 해요?', '매월 5일에 합니다'))
    const user = userEvent.setup()
    renderRoutes(routes, PATH)

    // when
    await ask(user, '결산은 언제 해요?')

    // then: 응답 전에 이미 내 질문과 대기 표시가 보인다
    const log = screen.getByRole('log', { name: '대화 기록' })
    expect(within(log).getByText('결산은 언제 해요?')).toBeInTheDocument()
    expect(screen.getByText('답변을 만드는 중')).toBeInTheDocument()
    expect(screen.getByRole('textbox', { name: '질문' })).toHaveValue('')
    expect(held.bodies).toEqual([{ question: '결산은 언제 해요?' }])

    // when
    held.release()

    // then: 답변이 오면 대기 표시는 사라지고 질문은 한 번만 남는다
    expect(await within(log).findByText('매월 5일에 합니다')).toBeInTheDocument()
    expect(screen.queryByText('답변을 만드는 중')).not.toBeInTheDocument()
    expect(within(log).getAllByText('결산은 언제 해요?')).toHaveLength(1)
  })

  it('FE8-04: 서버가 400(필드 오류)을 주면 입력창에 그 메시지를 보이고 입력 내용을 유지한다', async () => {
    // 근거: 이슈 #63 FE8-04, ChatDto.AskReq(@NotBlank)
    // given
    mockSpace({ role: 'ASSIGNEE' })
    mockChat()
    failAsk(400, 'INVALID_INPUT', '입력한 값이 올바르지 않습니다.', { errors: [{ field: 'question', message: '질문을 입력해 주세요' }] })
    const user = userEvent.setup()
    renderRoutes(routes, PATH)

    // when
    await ask(user, '질문')

    // then
    expect(await screen.findByText('질문을 입력해 주세요')).toBeInTheDocument()
    expect(screen.getByRole('textbox', { name: '질문' })).toHaveValue('질문')
    expect(screen.queryByText('답변을 만드는 중')).not.toBeInTheDocument()
  })

  it('FE8-04: 길이 초과 400(필드 오류 없음)은 서버가 준 안내를 입력창 아래에 보인다', async () => {
    // 근거: 이슈 #63 "오류: 400(길이 초과)", ChatServiceImpl.ask
    // given
    mockSpace({ role: 'ASSIGNEE' })
    mockChat()
    failAsk(400, 'INVALID_INPUT', '질문은 2000자까지 쓸 수 있습니다. 질문을 줄여 다시 해 주세요.')
    const user = userEvent.setup()
    renderRoutes(routes, PATH)

    // when
    await ask(user, '긴 질문')

    // then
    expect(await screen.findByText(/2000자까지/)).toBeInTheDocument()
    expect(screen.getByRole('textbox', { name: '질문' })).toHaveValue('긴 질문')
  })

  it('FE8-09: 429면 안내 문구를 보이고 입력 내용과 대화 기록을 그대로 둔다', async () => {
    // 근거: 이슈 #63 FE8-09, 정책 6.5
    // given
    mockSpace({ role: 'ASSIGNEE' })
    mockChat({ history: () => ({ items: [chatMessage(1, '이전 질문', '이전 답변')] }) })
    failAsk(429, 'CHAT_RATE_LIMITED', '질문이 많아 잠시 기다려야 합니다. 약 30초 뒤 다시 질문해 주세요.')
    const user = userEvent.setup()
    renderRoutes(routes, PATH)
    await screen.findByText('이전 답변')

    // when
    await ask(user, '다시 쓸 질문')

    // then
    expect(await screen.findByRole('alert')).toHaveTextContent(/질문이 많아/)
    expect(screen.getByRole('textbox', { name: '질문' })).toHaveValue('다시 쓸 질문')
    expect(screen.queryByText('답변을 만드는 중')).not.toBeInTheDocument()
    expect(screen.getByText('이전 답변')).toBeInTheDocument()
  })

  it.each([
    [503, 'CHAT_MODEL_UNAVAILABLE', '챗봇이 지금 응답할 수 없습니다. 잠시 뒤 다시 질문해 주세요.', /응답할 수 없습니다/],
    [504, 'CHAT_MODEL_TIMEOUT', '답변을 만드는 데 시간이 너무 오래 걸렸습니다. 질문을 짧게 나눠 다시 해 주세요.', /너무 오래 걸렸습니다/],
  ])('FE8-10: %i면 오류 문구와 "다시 질문"을 보이고, 누르면 같은 질문을 다시 보낸다', async (status, code, detail, pattern) => {
    // 근거: 이슈 #63 FE8-10, 정책 6.5(실패하면 기록을 남기지 않는다)
    // given
    mockSpace({ role: 'ASSIGNEE' })
    mockChat()
    failAsk(status, code, detail)
    const user = userEvent.setup()
    renderRoutes(routes, PATH)
    await ask(user, '결산은 언제 해요?')
    expect(await screen.findByRole('alert')).toHaveTextContent(pattern)
    const log = screen.getByRole('log', { name: '대화 기록' })

    // then: 실패한 질문은 기록에 남지 않고 입력창에 돌아와 있다
    expect(within(log).queryByText('결산은 언제 해요?')).not.toBeInTheDocument()
    expect(screen.getByRole('textbox', { name: '질문' })).toHaveValue('결산은 언제 해요?')

    // given: 이번에는 성공
    const bodies: unknown[] = []
    server.use(
      http.post(CHAT_MESSAGES_URL, async ({ request }) => {
        bodies.push(await request.json())
        return HttpResponse.json(chatMessage(9, '결산은 언제 해요?', '매월 5일에 합니다'), { status: 201 })
      }),
    )

    // when
    await user.click(screen.getByRole('button', { name: '다시 질문' }))

    // then
    expect(await within(log).findByText('매월 5일에 합니다')).toBeInTheDocument()
    expect(bodies).toEqual([{ question: '결산은 언제 해요?' }])
    expect(screen.queryByRole('alert')).not.toBeInTheDocument()
  })

  it('FE8-11: 기록 조회가 403이면 담당자만 사용할 수 있다는 안내를 보이고 입력창을 그리지 않는다', async () => {
    // 근거: 이슈 #63 FE8-11, 정책 6.1·4.2
    // given
    mockSpace({ role: 'RECEIVER' })
    server.use(
      http.get(CHAT_MESSAGES_URL, () => problem(403, 'ACCESS_DENIED', '이 작업을 할 권한이 없습니다.')),
      http.get('*/api/v1/spaces/:spaceId/chat/knowledge', () => problem(403, 'ACCESS_DENIED', '이 작업을 할 권한이 없습니다.')),
    )

    // when
    renderRoutes(routes, PATH)

    // then
    expect(await screen.findByText(/담당자만/)).toBeInTheDocument()
    expect(screen.queryByRole('textbox', { name: '질문' })).not.toBeInTheDocument()
  })

  it('FE8-13: 다음 커서가 있으면 "이전 기록 더 보기"로 불러와 앞에 붙이고, 끝나면 버튼이 사라진다', async () => {
    // 근거: 이슈 #63 FE8-13, 정책 6.3(최신부터 거슬러 올라가는 커서)
    // given
    mockSpace({ role: 'ASSIGNEE' })
    const chat = mockChat({
      history: (cursor) =>
        cursor === null
          ? { items: [chatMessage(4, '넷째 질문', '넷째 답변'), chatMessage(5, '다섯째 질문', '다섯째 답변')], nextCursor: 4 }
          : { items: [chatMessage(2, '둘째 질문', '둘째 답변'), chatMessage(3, '셋째 질문', '셋째 답변')] },
    })
    const user = userEvent.setup()
    renderRoutes(routes, PATH)
    const log = await screen.findByRole('log', { name: '대화 기록' })
    expect(within(log).queryByText('둘째 질문')).not.toBeInTheDocument()

    // when
    await user.click(screen.getByRole('button', { name: '이전 기록 더 보기' }))

    // then: 이전 기록이 앞에 붙는다
    expect(await within(log).findByText('둘째 질문')).toBeInTheDocument()
    expect(chat.requests.map((request) => request.cursor)).toEqual([null, '4'])
    const text = log.textContent ?? ''
    const order = ['둘째 질문', '셋째 질문', '넷째 질문', '다섯째 질문'].map((part) => text.indexOf(part))
    expect(order).toEqual([...order].sort((a, b) => a - b))
    expect(screen.queryByRole('button', { name: '이전 기록 더 보기' })).not.toBeInTheDocument()
  })

  it('FE8-13: 다음 커서가 없으면 "이전 기록 더 보기"가 없다', async () => {
    // 근거: 이슈 #63 FE8-13
    // given
    mockSpace({ role: 'ASSIGNEE' })
    mockChat({ history: () => ({ items: [chatMessage(1, '질문', '답변')] }) })

    // when
    renderRoutes(routes, PATH)

    // then
    await screen.findByText('답변')
    expect(screen.queryByRole('button', { name: '이전 기록 더 보기' })).not.toBeInTheDocument()
  })

  it('FE8-12: 반영되지 않은 자료(실패·지원 안 함)가 있으면 입력창 위에 경고를 보이고, 모두 반영됐으면 없다', async () => {
    // 근거: 이슈 #63 "자료 반영 상태 패널", 정책 6.2 제2항
    // given
    mockSpace({ role: 'ASSIGNEE' })
    mockChat({
      knowledge: knowledge({
        files: { done: 3, pending: 0, failed: 1, unsupported: 0 },
        problems: [{ itemId: 2, name: '손상.pdf', path: '/손상.pdf', status: 'FAILED', errorCode: 'EMPTY_TEXT', message: '글자가 없는 파일입니다.' }],
      }),
    })

    // when
    renderRoutes(routes, PATH)

    // then
    expect(await screen.findByText(/반영되지 않은 자료/)).toBeInTheDocument()
  })

  it('FE8-12: 모두 반영됐으면 경고가 없다', async () => {
    // 근거: 이슈 #63 "자료 반영 상태 패널"
    // given
    mockSpace({ role: 'ASSIGNEE' })
    mockChat()

    // when
    renderRoutes(routes, PATH)

    // then
    await screen.findByRole('textbox', { name: '질문' })
    expect(screen.queryByText(/반영되지 않은 자료/)).not.toBeInTheDocument()
  })

  it('FE8-14: 모바일 폭에서는 입력창이 하단 고정이고 자료 반영 상태 패널은 접혀 있다', async () => {
    // 근거: 이슈 #63 FE8-14, 화면 구조(챗봇은 모바일 지원)
    // given
    setViewportWidth(375)
    mockSpace({ role: 'ASSIGNEE' })
    mockChat({
      knowledge: knowledge({
        files: { done: 0, pending: 0, failed: 1, unsupported: 0 },
        problems: [{ itemId: 2, name: '손상.pdf', path: '/손상.pdf', status: 'FAILED', errorCode: 'EMPTY_TEXT', message: '글자가 없는 파일입니다.' }],
      }),
    })

    // when
    renderRoutes(routes, PATH)

    // then
    expect(await screen.findByRole('form', { name: '질문 입력' })).toHaveClass('chat-input--dock')
    expect(await screen.findByText('손상.pdf')).not.toBeVisible()
  })

  it('FE8-14: PC 폭에서는 입력창이 고정되지 않고 자료 반영 상태 패널이 펼쳐져 있다', async () => {
    // 근거: 이슈 #63 FE8-14
    // given
    mockSpace({ role: 'ASSIGNEE' })
    mockChat({
      knowledge: knowledge({
        files: { done: 0, pending: 0, failed: 1, unsupported: 0 },
        problems: [{ itemId: 2, name: '손상.pdf', path: '/손상.pdf', status: 'FAILED', errorCode: 'EMPTY_TEXT', message: '글자가 없는 파일입니다.' }],
      }),
    })

    // when
    renderRoutes(routes, PATH)

    // then
    expect(await screen.findByRole('form', { name: '질문 입력' })).not.toHaveClass('chat-input--dock')
    expect(await screen.findByText('손상.pdf')).toBeVisible()
  })

  it('FE8-15: 담당자의 스페이스 메뉴에 챗봇 탭이 있고 누르면 챗봇 화면으로 이동한다', async () => {
    // 근거: 이슈 #63 "범위"(/spaces/:spaceId/chat), 정책 6.1
    // given
    mockSpace({ role: 'ASSIGNEE' })
    mockChat()
    const user = userEvent.setup()
    const { router } = renderRoutes(routes, `/spaces/${SPACE_ID}`)

    // when
    await user.click(await screen.findByRole('link', { name: '챗봇' }))

    // then
    expect(router.state.location.pathname).toBe(PATH)
    expect(await screen.findByRole('textbox', { name: '질문' })).toBeInTheDocument()
  })
})
