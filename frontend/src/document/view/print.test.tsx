import { readFileSync } from 'node:fs'
import { join } from 'node:path'
import { screen } from '@testing-library/react'
import { http, HttpResponse } from 'msw'
import { describe, expect, it } from 'vitest'
import { routes } from '../../app/routes'
import { renderRoutes } from '../../test/render'
import { server } from '../../test/server'
import { CURRENT_URL, allModules, draftDocument, mockModuleTypes } from '../../test/documentApi'
import { SPACE_ID, mockSpace } from '../../test/spacesApi'

describe('인쇄 모드', () => {
  it('FE6-12: 앱 틀(헤더·메뉴)과 버튼에 인쇄 숨김 클래스가 붙어 있다', async () => {
    // 근거: 이슈 #61 인쇄 CSS
    // given
    mockSpace({ role: 'ASSIGNEE' })
    mockModuleTypes()
    server.use(http.get(CURRENT_URL, () => HttpResponse.json(draftDocument(allModules()))))

    // when
    renderRoutes(routes, `/spaces/${SPACE_ID}/handover-document/view`)
    const button = await screen.findByRole('button', { name: '인쇄/PDF로 저장' })

    // then
    expect(button).toHaveClass('no-print')
    expect(screen.getByRole('banner')).toHaveClass('no-print')
    expect(screen.getByRole('navigation', { name: '주 메뉴' })).toHaveClass('no-print')
  })

  it('FE6-12: 인쇄 스타일은 숨김 클래스, 절 단위 쪽 나눔 방지, 표지 뒤 쪽 나눔, 쪽 번호, 링크 주소 병기를 정의한다', () => {
    // 근거: 이슈 #61 인쇄 CSS. jsdom은 스타일을 계산하지 않으므로 스타일 원문을 확인한다
    // given
    const css = readFileSync(join(import.meta.dirname, 'document.css'), 'utf8')
    const print = css.slice(css.indexOf('@media print'))

    // then
    expect(css).toContain('@media print')
    expect(print).toMatch(/\.no-print\s*\{[^}]*display:\s*none/)
    expect(print).toMatch(/break-inside:\s*avoid/)
    expect(print).toMatch(/break-after:\s*page/)
    expect(css).toMatch(/@page[^{]*\{[\s\S]*counter\(page\)/)
    expect(print).toMatch(/a\[href\]::after\s*\{[^}]*attr\(href\)/)
  })
})
