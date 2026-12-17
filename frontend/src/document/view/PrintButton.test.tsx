import { render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { describe, expect, it, vi } from 'vitest'
import { PrintButton } from './PrintButton'

describe('인쇄 버튼', () => {
  it('FE6-11: 누르면 window.print를 부른다', async () => {
    // 근거: 정책 없음(서버 PDF 범위 밖), 이슈 #61 FE6-11
    // given
    const print = vi.spyOn(window, 'print').mockImplementation(() => {})
    const user = userEvent.setup()
    render(<PrintButton />)

    // when
    await user.click(screen.getByRole('button', { name: '인쇄/PDF로 저장' }))

    // then
    expect(print).toHaveBeenCalledTimes(1)
  })
})
