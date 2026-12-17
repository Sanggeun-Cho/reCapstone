import { render, screen, within } from '@testing-library/react'
import { describe, expect, it } from 'vitest'
import { SignatureBlock } from './SignatureBlock'

describe('서명란', () => {
  it('FE6-08: 서명한 칸은 서명자와 시각을 보이고, 서명하지 않은 칸은 비어 있다', () => {
    // 근거: 정책 5.3, 이슈 #61 FE6-08
    // given: 인계자만 서명했다
    render(
      <SignatureBlock
        signatures={[{ step: 'ASSIGNOR', signedAt: '2026-12-10T05:30:00Z', signer: { id: 2, name: '김인계', withdrawn: false } }]}
      />,
    )

    // then
    const cells = screen.getAllByRole('listitem')
    expect(cells).toHaveLength(3)
    expect(cells[0]).toHaveTextContent('인계자')
    expect(cells[0]).toHaveTextContent('김인계')
    expect(cells[0]).toHaveTextContent('2026-12-10 14:30')
    expect(cells[1]).toHaveTextContent('인수자')
    expect(cells[2]).toHaveTextContent('관리자')
    for (const empty of [cells[1]!, cells[2]!]) {
      expect(within(empty).queryByText(/\d{4}-\d{2}-\d{2}/)).not.toBeInTheDocument()
      expect(empty.querySelector('.signature__name')).toBeEmptyDOMElement()
    }
  })

  it('FE6-08: 서명하지 않은 칸이 모두 빈칸이어도 세 칸이 그려진다', () => {
    render(<SignatureBlock signatures={[]} />)
    expect(screen.getAllByRole('listitem')).toHaveLength(3)
  })
})
