import { screen, within } from '@testing-library/react'
import { MemoryRouter } from 'react-router'
import { describe, expect, it } from 'vitest'
import { renderWithQuery } from '../../test/render'
import { MODULE_KINDS, allModules, attachment, moduleOf, specOf } from '../../test/documentApi'
import { ModuleSection } from './ModuleSection'

function renderSection(module: ReturnType<typeof moduleOf>, number = 1) {
  return renderWithQuery(
    <MemoryRouter>
      <ModuleSection spaceId="7" number={number} module={module} spec={specOf(module.type as (typeof MODULE_KINDS)[number])} />
    </MemoryRouter>,
  )
}

describe('모듈 절', () => {
  it('FE6-03: 모듈 10종이 모두 오류 없이 필드 표로 그려진다', () => {
    // 근거: 정책 9.2 별표 1, 이슈 #61 FE6-03
    for (const [index, module] of allModules().entries()) {
      // given / when
      const { unmount } = renderSection(module, index + 1)

      // then: 제목 필드 값이 절 제목이고, 값이 있는 항목이 표의 행이 된다
      expect(screen.getByRole('heading', { name: new RegExp(`${index + 1}\\..*${module.data.title}`) })).toBeInTheDocument()
      const rows = within(screen.getByRole('table')).getAllByRole('row')
      expect(rows.length).toBeGreaterThanOrEqual(1)
      unmount()
    }
  })

  it('FE6-05: 값이 없는 선택 항목은 행이 생략되고, 비어 있는 필수 항목은 "(미작성)"이다', () => {
    // 근거: 정책 9.4, 이슈 #61 FE6-05
    // given: 필수인 이름은 비고, 선택인 주기·자동화는 비어 있고, 메모만 있다
    renderSection(moduleOf('ROUTINE_TASK', 'm-1', { cycle: 'DAILY' }))

    // then
    const table = screen.getByRole('table')
    expect(within(table).getByRole('rowheader', { name: '이름' })).toBeInTheDocument()
    expect(within(table).getByText('(미작성)')).toBeInTheDocument()
    expect(within(table).getByText('매일')).toBeInTheDocument()
    expect(within(table).queryByRole('rowheader', { name: '자동화' })).not.toBeInTheDocument()
  })

  it('FE6-05: 아무 값도 없는 모듈은 이름 항목이 아닌 모듈 종류 이름이 절 제목이다', () => {
    // given
    renderSection(moduleOf('CONTACT', 'm-2', {}), 2)

    // then
    expect(screen.getByRole('heading', { name: /2\..*연락처/ })).toBeInTheDocument()
  })

  it('FE6-05: 주소 값은 http(s)일 때만 링크가 된다', () => {
    // 근거: 보안(javascript: 링크 방지)
    renderSection(moduleOf('CONTACT', 'm-3', { title: 'a', site: 'javascript:alert(1)' }))
    expect(screen.queryByRole('link', { name: /javascript/ })).not.toBeInTheDocument()
  })
})
