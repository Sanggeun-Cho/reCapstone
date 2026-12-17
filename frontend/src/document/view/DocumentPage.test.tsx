import { screen } from '@testing-library/react'
import { http, HttpResponse } from 'msw'
import { describe, expect, it } from 'vitest'
import { routes } from '../../app/routes'
import { problem } from '../../test/api'
import { CURRENT_URL, DOCUMENT_URL, allModules, draftDocument, frozenDocument, mockModuleTypes } from '../../test/documentApi'
import { renderRoutes } from '../../test/render'
import { server } from '../../test/server'
import { SPACE_ID, mockSpace } from '../../test/spacesApi'

const FIXED = `/spaces/${SPACE_ID}/handover-documents/31`
const CURRENT = `/spaces/${SPACE_ID}/handover-document/view`

describe('문서 읽기 화면(경로)', () => {
  it('FE6-13: 문서가 없거나(404) 볼 수 없으면(403) 안내 화면을 보인다', async () => {
    // 근거: 정책 9.5(문서를 볼 수 없으면 404), 이슈 #61 FE6-13
    for (const [status, code] of [[404, 'HANDOVER_DOCUMENT_NOT_FOUND'], [403, 'FORBIDDEN']] as const) {
      // given
      mockSpace({ role: 'RECEIVER' })
      mockModuleTypes()
      server.use(http.get(DOCUMENT_URL, () => problem(status, code)))

      // when
      const { unmount } = renderRoutes(routes, FIXED)

      // then
      expect(await screen.findByRole('heading', { name: '볼 수 없는 문서예요' })).toBeInTheDocument()
      expect(screen.getByRole('link', { name: '스페이스로' })).toHaveAttribute('href', `/spaces/${SPACE_ID}`)
      unmount()
    }
  })

  it('FE6-15: 불러오는 동안 스켈레톤을 보인다', async () => {
    // 근거: 이슈 #61 FE6-15
    // given: 응답이 오지 않는다
    mockSpace({ role: 'OWNER' })
    mockModuleTypes()
    server.use(http.get(DOCUMENT_URL, () => new Promise(() => {})))

    // when
    renderRoutes(routes, FIXED)

    // then
    expect(await screen.findByRole('status', { name: '문서를 불러오는 중' })).toBeInTheDocument()
  })

  it('FE6-01: 고정 문서는 고정 시점의 인계자·작성일로 표지를 채우고 첨부를 연다', async () => {
    // 근거: 정책 9.5, 이슈 #61 확인 필요(HandoverDocumentFrozenRes)
    // given
    mockSpace({ role: 'OWNER' })
    mockModuleTypes()
    server.use(http.get(DOCUMENT_URL, () => HttpResponse.json(frozenDocument(allModules()))))

    // when
    renderRoutes(routes, FIXED)
    const cover = await screen.findByRole('region', { name: '표지' })

    // then: 인계자는 문서 작성자, 그룹·스페이스는 스페이스 정보
    expect(cover).toHaveTextContent('김인계')
    expect(cover).toHaveTextContent('재무팀')
    expect(cover).toHaveTextContent('재무 스페이스')
    expect(cover).toHaveTextContent('2026-12-10')
    expect(cover).toHaveTextContent('고정')
  })

  it('FE6-01: 작성 중 문서(current)는 인수자 없이 담당자를 인계자로 보이고 상태는 작성 중이다', async () => {
    // 근거: 이슈 #61 확인 필요(작성 중 문서에는 인수자가 없다)
    // given
    mockSpace({ role: 'ASSIGNEE' })
    mockModuleTypes()
    server.use(http.get(CURRENT_URL, () => HttpResponse.json(draftDocument(allModules()))))

    // when
    renderRoutes(routes, CURRENT)
    const cover = await screen.findByRole('region', { name: '표지' })

    // then
    expect(cover).toHaveTextContent('작성 중')
    expect(cover).toHaveTextContent('조상근')
    expect(cover).toHaveTextContent('2026-12-09')
    expect(screen.getAllByRole('heading', { level: 3 })).toHaveLength(10)
  })

  it('FE6-13: 작성 중 문서가 아직 없으면 안내를 보인다', async () => {
    // 근거: 정책 9.1(HANDOVER_DOCUMENT_NOT_CREATED), 이슈 #61 FE6-13
    mockSpace({ role: 'ASSIGNEE' })
    mockModuleTypes()
    server.use(http.get(CURRENT_URL, () => problem(404, 'HANDOVER_DOCUMENT_NOT_CREATED')))

    renderRoutes(routes, CURRENT)

    expect(await screen.findByRole('heading', { name: '작성 중인 문서가 없어요' })).toBeInTheDocument()
  })
})
