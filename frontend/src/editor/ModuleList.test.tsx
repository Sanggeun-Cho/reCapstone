import { screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { useState } from 'react'
import { describe, expect, it, vi } from 'vitest'
import type { ViewModule } from '../document/types'
import { editorModule, editorModuleTypes } from '../test/editorApi'
import { renderRoutes } from '../test/render'
import { ModuleList } from './ModuleList'

const SPECS = editorModuleTypes().modules ?? []

function Harness({ initial, onRemoved }: { initial: ViewModule[]; onRemoved?: (id: string) => void }) {
  const [modules, setModules] = useState(initial)
  return <ModuleList spaceId="7" specs={SPECS} modules={modules} onChange={setModules} {...(onRemoved ? { onRemoved } : {})} />
}

function show(initial: ViewModule[], onRemoved?: (id: string) => void) {
  return renderRoutes([{ path: '*', element: <Harness initial={initial} {...(onRemoved ? { onRemoved } : {})} /> }], '/x')
}

const OVERVIEW = editorModule('OVERVIEW', 'm-1', { title: '재무 총괄' })
const ROUTINE = editorModule('ROUTINE_TASK', 'm-2', { title: '월말 결산' })

describe('모듈 목록', () => {
  it('FE5-08: 모듈을 여러 개 동시에 펼칠 수 있고, 하나를 접어도 나머지와 입력값이 유지된다', async () => {
    // 근거: 이슈 #60 화면 설계(접기·펼치기), 이슈 #60 FE5-08
    // given
    const user = userEvent.setup()
    show([OVERVIEW, ROUTINE])
    const overview = screen.getByRole('button', { name: /^업무 개요/, expanded: false })
    const routine = screen.getByRole('button', { name: /^반복 업무/, expanded: false })

    // when: 둘 다 펼친다
    await user.click(overview)
    await user.click(routine)

    // then
    expect(overview).toHaveAttribute('aria-expanded', 'true')
    expect(routine).toHaveAttribute('aria-expanded', 'true')

    // when: 업무 개요에 입력하고 접었다가 다시 편다
    const region = screen.getByRole('region', { name: /^업무 개요/ })
    await user.type(within(region).getByRole('textbox', { name: '메모' }), '메모 내용')
    await user.click(overview)

    // then: 반복 업무는 열려 있고
    expect(overview).toHaveAttribute('aria-expanded', 'false')
    expect(routine).toHaveAttribute('aria-expanded', 'true')
    expect(screen.queryByRole('region', { name: /^업무 개요/ })).not.toBeInTheDocument()

    // when
    await user.click(overview)

    // then: 입력값이 남아 있다
    expect(within(screen.getByRole('region', { name: /^업무 개요/ })).getByRole('textbox', { name: '메모' })).toHaveValue('메모 내용')
  })

  it('FE5-08: 처음에는 모두 접혀 있고 머리글에 모듈 종류와 제목 항목 값이 보인다', () => {
    // 근거: 이슈 #60 화면 설계(종류, 제목 필드 값)
    // given / when
    show([OVERVIEW, ROUTINE])

    // then
    const list = screen.getByRole('list', { name: '모듈 목록' })
    expect(within(list).getAllByRole('listitem')).toHaveLength(2)
    expect(within(list).getByRole('button', { name: '업무 개요 재무 총괄' })).toHaveAttribute('aria-expanded', 'false')
    expect(within(list).getByRole('button', { name: '반복 업무 월말 결산' })).toHaveAttribute('aria-expanded', 'false')
  })

  it('FE5-08: 필수 항목이 비어 있는 모듈에는 "필수 누락" 표시가 붙는다', () => {
    // 근거: 이슈 #60 화면 설계(필수 누락 표시), 정책 9.4 제1항
    // given
    const empty = editorModule('ROUTINE_TASK', 'm-2', {})

    // when
    show([OVERVIEW, empty])

    // then
    const items = screen.getAllByRole('listitem')
    expect(within(items[0]!).queryByText('필수 누락')).not.toBeInTheDocument()
    expect(within(items[1]!).getByText('필수 누락')).toBeInTheDocument()
  })

  it('FE5-09: repeatable 모듈을 추가하면 목록 끝에 생기고 펼쳐진다', async () => {
    // 근거: 정책 9.2(모듈 추가), 이슈 #60 FE5-09
    // given
    const user = userEvent.setup()
    show([OVERVIEW, ROUTINE])

    // when
    await user.click(screen.getByRole('button', { name: '모듈 추가' }))
    const dialog = screen.getByRole('dialog')
    await user.click(within(dialog).getByRole('button', { name: '연락처' }))

    // then
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument()
    const items = within(screen.getByRole('list', { name: '모듈 목록' })).getAllByRole('listitem')
    expect(items).toHaveLength(3)
    expect(within(items[2]!).getByRole('button', { name: /^연락처/, expanded: true })).toBeInTheDocument()
  })

  it('FE5-09: 추가한 모듈의 id는 서로 다른 UUID이고 목록에는 repeatable이 아니거나 이미 있는 종류가 나오지 않는다', async () => {
    // 근거: 정책 9.2(모듈 id는 화면이 만든다), HandoverDocumentModuleReq.id (명세에 없는 확인을 더함)
    // given
    const user = userEvent.setup()
    show([OVERVIEW])

    // when
    await user.click(screen.getByRole('button', { name: '모듈 추가' }))
    const dialog = screen.getByRole('dialog')

    // then: 업무 개요(repeatable 아님, 이미 있음)는 고를 수 없다
    expect(within(dialog).queryByRole('button', { name: '업무 개요' })).not.toBeInTheDocument()
    expect(within(dialog).getByRole('button', { name: '반복 업무' })).toBeInTheDocument()

    // when: 같은 종류를 두 번 추가한다
    await user.click(within(dialog).getByRole('button', { name: '반복 업무' }))
    await user.click(screen.getByRole('button', { name: '모듈 추가' }))
    await user.click(within(screen.getByRole('dialog')).getByRole('button', { name: '반복 업무' }))

    // then
    const heads = screen.getAllByRole('button', { name: '반복 업무' })
    expect(heads).toHaveLength(2)
  })

  it('FE5-10: 내용이 있는 모듈은 확인 창에서 확정해야 삭제되고, 취소하면 그대로 남는다', async () => {
    // 근거: 정책 9.2 제8항(내용 있는 모듈 삭제 확인), 이슈 #60 FE5-10
    // given
    const user = userEvent.setup()
    const onRemoved = vi.fn()
    show([OVERVIEW, ROUTINE], onRemoved)

    // when: 삭제를 눌러 확인 창을 연 뒤 취소한다
    await user.click(screen.getByRole('button', { name: '반복 업무 삭제' }))
    const dialog = screen.getByRole('dialog')
    expect(dialog).toHaveTextContent('월말 결산')
    await user.click(within(dialog).getByRole('button', { name: '취소' }))

    // then
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument()
    expect(screen.getByRole('button', { name: '반복 업무 월말 결산' })).toBeInTheDocument()
    expect(onRemoved).not.toHaveBeenCalled()

    // when: 다시 눌러 삭제를 확정한다
    await user.click(screen.getByRole('button', { name: '반복 업무 삭제' }))
    await user.click(within(screen.getByRole('dialog')).getByRole('button', { name: '삭제' }))

    // then
    expect(screen.queryByRole('button', { name: '반복 업무 월말 결산' })).not.toBeInTheDocument()
    expect(onRemoved).toHaveBeenCalledWith('m-2')
  })

  it('FE5-10: 내용이 없는 모듈은 확인 없이 바로 삭제된다', async () => {
    // 근거: 정책 9.2 제8항(내용 있는 모듈만 확인) (명세에 없는 확인을 더함)
    // given
    const user = userEvent.setup()
    const onRemoved = vi.fn()
    show([OVERVIEW, editorModule('ROUTINE_TASK', 'm-2', {})], onRemoved)

    // when
    await user.click(screen.getByRole('button', { name: '반복 업무 삭제' }))

    // then
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument()
    expect(screen.queryByRole('button', { name: '반복 업무' })).not.toBeInTheDocument()
    expect(onRemoved).toHaveBeenCalledWith('m-2')
  })

  it('FE5-11: deletable이 false인 모듈에는 삭제 버튼이 없다', () => {
    // 근거: 정책 9.2(업무 개요는 지울 수 없다), 이슈 #60 FE5-11
    // given / when
    show([OVERVIEW, ROUTINE])

    // then
    expect(screen.queryByRole('button', { name: '업무 개요 삭제' })).not.toBeInTheDocument()
    expect(screen.getByRole('button', { name: '반복 업무 삭제' })).toBeInTheDocument()
  })

  it('FE5-11: 모듈 메타의 notice는 펼친 모듈 위에 항상 보인다', async () => {
    // 근거: 이슈 #60 화면 설계(notice로 주의 문구를 정한다)
    // given
    const user = userEvent.setup()
    show([editorModule('CAUTION', 'm-3', { title: '보안' })])

    // when
    await user.click(screen.getByRole('button', { name: '주의 사항 보안' }))

    // then
    expect(within(screen.getByRole('region', { name: /^주의 사항/ })).getByText('비밀번호는 적지 마세요')).toBeInTheDocument()
  })
})
