import { render, screen } from '@testing-library/react'
import { MemoryRouter } from 'react-router'
import { describe, expect, it } from 'vitest'
import { setViewportWidth } from '../test/viewport'
import { MobileEditGuard } from './MobileEditGuard'

function renderGuarded() {
  return render(
    <MemoryRouter>
      <MobileEditGuard>
        <h1>인수인계서 편집</h1>
      </MobileEditGuard>
    </MemoryRouter>,
  )
}

describe('모바일 편집 가드', () => {
  it('FE0-10: 모바일 폭이면 "PC에서 편집할 수 있어요" 안내를 보이고 편집 화면은 렌더하지 않는다', () => {
    // 근거: 이슈 #55 범위 "모바일 편집 가드", 화면 설계 "안내 문구와 '대시보드로' 버튼", docs/intent/프론트-화면-구조.md 기기 항목
    // given
    setViewportWidth(375)

    // when
    renderGuarded()

    // then
    expect(screen.getByText('PC에서 편집할 수 있어요')).toBeInTheDocument()
    expect(screen.getByRole('link', { name: '대시보드로' })).toHaveAttribute('href', '/')
    expect(screen.queryByRole('heading', { name: '인수인계서 편집' })).not.toBeInTheDocument()
  })

  it('FE0-10: 경계값 767px는 모바일로 본다', () => {
    // 근거: 이슈 #55 화면 설계 "모바일(폭 768px 미만)" (경계값, 명세에 없는 확인을 더함)
    // given
    setViewportWidth(767)

    // when
    renderGuarded()

    // then
    expect(screen.getByText('PC에서 편집할 수 있어요')).toBeInTheDocument()
  })

  it('FE0-11: PC 폭이면 자식 화면을 그대로 렌더한다', () => {
    // 근거: 이슈 #55 테스트 명세 FE0-11. 경계값 768px는 PC로 본다
    // given
    setViewportWidth(768)

    // when
    renderGuarded()

    // then
    expect(screen.getByRole('heading', { name: '인수인계서 편집' })).toBeInTheDocument()
    expect(screen.queryByText('PC에서 편집할 수 있어요')).not.toBeInTheDocument()
  })
})
