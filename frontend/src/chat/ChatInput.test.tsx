import { render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { describe, expect, it, vi } from 'vitest'
import { ChatInput } from './ChatInput'

describe('질문 입력', () => {
  it('FE8-04: 빈 질문(공백만 포함)이면 보내기 버튼이 비활성이다', async () => {
    // 근거: 이슈 #63 FE8-04, ChatDto.AskReq(@NotBlank)
    // given
    const onSubmit = vi.fn().mockResolvedValue(undefined)
    const user = userEvent.setup()
    render(<ChatInput onSubmit={onSubmit} />)
    const send = screen.getByRole('button', { name: '보내기' })

    // then: 비어 있음
    expect(send).toBeDisabled()

    // when: 공백만 입력
    await user.type(screen.getByRole('textbox', { name: '질문' }), '   ')

    // then
    expect(send).toBeDisabled()
    expect(onSubmit).not.toHaveBeenCalled()
  })

  it('FE8-04: 질문을 쓰면 보낼 수 있고, 보낸 뒤 입력창이 비워진다', async () => {
    // 근거: 이슈 #63 FE8-03·04
    // given
    const onSubmit = vi.fn().mockResolvedValue(undefined)
    const user = userEvent.setup()
    render(<ChatInput onSubmit={onSubmit} />)

    // when
    await user.type(screen.getByRole('textbox', { name: '질문' }), '결산은 언제 해요?')
    await user.click(screen.getByRole('button', { name: '보내기' }))

    // then
    expect(onSubmit).toHaveBeenCalledWith('결산은 언제 해요?')
    expect(screen.getByRole('textbox', { name: '질문' })).toHaveValue('')
  })

  it('FE8-04: 서버가 400을 주면 입력창 아래에 필드 오류를 보이고 입력 내용을 유지한다', () => {
    // 근거: 이슈 #63 FE8-04 "400이면 필드 오류"
    // given / when
    render(<ChatInput onSubmit={vi.fn()} error="질문을 입력해 주세요" />)

    // then
    const box = screen.getByRole('textbox', { name: '질문' })
    expect(box).toHaveAttribute('aria-invalid', 'true')
    expect(box).toHaveAccessibleDescription('질문을 입력해 주세요')
  })

  it('FE8-04: 보내기가 실패하면(onSubmit이 reject) 입력 내용이 남는다', async () => {
    // 근거: 이슈 #63 FE8-09 "입력 내용 유지"
    // given
    const user = userEvent.setup()
    render(<ChatInput onSubmit={() => Promise.reject(new Error('실패'))} />)

    // when
    await user.type(screen.getByRole('textbox', { name: '질문' }), '남아야 하는 질문')
    await user.click(screen.getByRole('button', { name: '보내기' }))

    // then
    expect(screen.getByRole('textbox', { name: '질문' })).toHaveValue('남아야 하는 질문')
  })

  it('FE8-04: 질문은 2000자까지만 입력할 수 있다', () => {
    // 근거: ChatDto.AskReq (app.chat.question-max 2000)
    // given / when
    render(<ChatInput onSubmit={vi.fn()} />)

    // then
    expect(screen.getByRole('textbox', { name: '질문' })).toHaveAttribute('maxLength', '2000')
  })
})
