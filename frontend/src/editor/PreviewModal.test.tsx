import { screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { describe, expect, it } from 'vitest'
import { routes } from '../app/routes'
import { EDITOR_PATH, mockEditor } from '../test/editorApi'
import { renderRoutes } from '../test/render'

describe('미리보기', () => {
  it('FE5-24: 미리보기 버튼을 누르면 모달에 FE-6 읽기 화면(표지·목차)이 열린다', async () => {
    // 근거: docs/intent/프론트-화면-구조.md(읽기 화면 재사용), 이슈 #60 FE5-24
    // given
    mockEditor()
    const user = userEvent.setup()
    renderRoutes(routes, EDITOR_PATH)

    // when
    await user.click(await screen.findByRole('button', { name: '미리보기' }))

    // then
    const dialog = await screen.findByRole('dialog', { name: '미리보기' })
    expect(await within(dialog).findByRole('region', { name: '표지' })).toBeInTheDocument()
    expect(within(dialog).getByRole('navigation', { name: '목차' })).toBeInTheDocument()
    expect(within(dialog).getAllByText('재무 인수인계서').length).toBeGreaterThan(0)

    // when
    await user.click(within(dialog).getByRole('button', { name: '닫기' }))

    // then
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument()
  })

  it('FE5-24: 저장하지 않은 변경이 있으면 저장된 내용을 보여 주고 있다고 알린다', async () => {
    // 근거: 이슈 #60 화면 설계(미리보기는 저장된 현재 문서) (명세에 없는 확인을 더함)
    // given
    mockEditor()
    const user = userEvent.setup()
    renderRoutes(routes, EDITOR_PATH)
    await user.type(await screen.findByRole('textbox', { name: '문서 제목' }), '!')

    // when
    await user.click(screen.getByRole('button', { name: '미리보기' }))

    // then
    expect(await within(await screen.findByRole('dialog', { name: '미리보기' })).findByText('저장하지 않은 변경은 반영되지 않았어요')).toBeInTheDocument()
  })
})
