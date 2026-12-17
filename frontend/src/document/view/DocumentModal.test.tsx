import { screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { describe, expect, it, vi } from 'vitest'
import { allModules, mockModuleTypes } from '../../test/documentApi'
import { renderRoutes } from '../../test/render'
import { DocumentModal } from './DocumentModal'

describe('미리보기 모달', () => {
  it('FE6-16: 모달 안에서 같은 읽기 화면이 그려지고 Esc로 닫힌다', async () => {
    // 근거: 이슈 #61(FE-5 미리보기 재사용)
    // given
    mockModuleTypes()
    const onClose = vi.fn()
    const user = userEvent.setup()
    renderRoutes(
      [
        {
          path: '*',
          element: (
            <DocumentModal
              spaceId="7"
              document={{ title: '재무 인수인계서', modules: allModules().slice(0, 2) }}
              cover={{ group: '재무팀', space: '재무 스페이스', assignor: '김인계', date: '2026-12-09T05:00:00Z', state: 'DRAFT' }}
              onClose={onClose}
            />
          ),
        },
      ],
      '/x',
    )

    // when
    const dialog = await screen.findByRole('dialog')

    // then: 같은 읽기 화면
    expect(await screen.findByRole('region', { name: '표지' })).toBeInTheDocument()
    expect(dialog).toContainElement(screen.getByRole('navigation', { name: '목차' }))

    // when
    await user.keyboard('{Escape}')

    // then
    expect(onClose).toHaveBeenCalledTimes(1)
  })
})
