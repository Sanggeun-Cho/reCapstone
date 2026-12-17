import { screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { http, HttpResponse } from 'msw'
import { describe, expect, it, vi } from 'vitest'
import type { ViewModule } from '../document/types'
import { editorModule, editorModuleTypes, READINESS_URL } from '../test/editorApi'
import { renderRoutes } from '../test/render'
import { server } from '../test/server'
import { mockSignedIn } from '../test/groupsApi'
import { ReadinessPanel, type Exclusion } from './ReadinessPanel'

const SPECS = editorModuleTypes().modules ?? []
const MODULES: ViewModule[] = [editorModule('OVERVIEW', 'm-1', {}), editorModule('ROUTINE_TASK', 'm-2', { title: '월말 결산' })]

const BLOCKED = {
  ready: false,
  blocking: {
    documentMissing: false,
    emptyModules: ['m-1'],
    missingRequired: [{ moduleId: 'm-1', type: 'OVERVIEW', field: 'title' }],
    unexplainedFiles: [{ itemId: 50, name: '견적서.xlsx', path: '/자료/견적서.xlsx' }],
  },
  warnings: [{ no: 1, code: 'NO_ATTACHMENT', message: '첨부가 하나도 없습니다.' }],
}

interface Options {
  dirty?: boolean
  exclusions?: Exclusion[]
  onGoTo?: (id: string) => void
  onExclusionsChange?: (next: Exclusion[]) => void
  onAttach?: (moduleId: string, attachment: unknown) => void
}

function show(options: Options = {}) {
  mockSignedIn()
  return renderRoutes(
    [
      {
        path: '*',
        element: (
          <ReadinessPanel
            spaceId="7"
            specs={SPECS}
            modules={MODULES}
            dirty={options.dirty ?? false}
            exclusions={options.exclusions ?? []}
            onExclusionsChange={options.onExclusionsChange ?? (() => {})}
            onAttach={options.onAttach ?? (() => {})}
            onGoTo={options.onGoTo ?? (() => {})}
            onClose={() => {}}
          />
        ),
      },
    ],
    '/x',
  )
}

describe('시작 전 확인', () => {
  it('FE5-19: 누락된 필수 항목을 모듈·항목별로 보이고 해당 모듈로 이동할 수 있다', async () => {
    // 근거: 정책 9.4 제1항, 이슈 #60 FE5-19
    // given
    server.use(http.get(READINESS_URL, () => HttpResponse.json(BLOCKED)))
    const onGoTo = vi.fn()
    const user = userEvent.setup()
    show({ onGoTo })

    // when
    const list = await screen.findByRole('list', { name: '필수 항목 누락' })
    const row = within(list).getByText('업무 개요 · 이름').closest('li')!
    await user.click(within(row).getByRole('button', { name: '이동' }))

    // then
    expect(onGoTo).toHaveBeenCalledWith('m-1')
  })

  it('FE5-19: 빈 모듈과 점검 목록(경고)도 보인다', async () => {
    // 근거: 정책 9.4 제1항(빈 모듈), 별표 2(점검 목록은 경고) 
    // given
    server.use(http.get(READINESS_URL, () => HttpResponse.json(BLOCKED)))
    show()

    // then
    const empty = await screen.findByRole('list', { name: '빈 모듈' })
    expect(within(empty).getByText('업무 개요')).toBeInTheDocument()
    expect(within(screen.getByRole('list', { name: '점검 목록' })).getByText('첨부가 하나도 없습니다.')).toBeInTheDocument()
  })

  it('FE5-19: 막는 항목이 없으면 시작할 수 있다고 알린다', async () => {
    // 근거: 정책 9.4 제1항 (명세에 없는 확인을 더함)
    // given
    server.use(
      http.get(READINESS_URL, () =>
        HttpResponse.json({ ready: true, blocking: { documentMissing: false, emptyModules: [], missingRequired: [], unexplainedFiles: [] }, warnings: [] }),
      ),
    )
    show()

    // then
    expect(await screen.findByText('인계를 시작할 수 있어요')).toBeInTheDocument()
  })

  it('FE5-19: 저장하지 않은 변경이 있으면 확인 결과에 반영되지 않았다고 알린다', async () => {
    // 근거: 이슈 #60 화면 설계(시작 전 확인은 저장된 문서 기준) (명세에 없는 확인을 더함)
    // given
    server.use(http.get(READINESS_URL, () => HttpResponse.json(BLOCKED)))
    show({ dirty: true })

    // then
    expect(await screen.findByText('저장하지 않은 변경은 반영되지 않았어요')).toBeInTheDocument()
  })

  it('FE5-20: 설명 없는 파일은 사유 없이 제외할 수 없고, 사유를 적으면 제외 표시가 된다', async () => {
    // 근거: 정책 9.3(첨부도 제외도 없는 파일), EXCLUSION_REASON_REQUIRED, 이슈 #60 FE5-20
    // given
    server.use(http.get(READINESS_URL, () => HttpResponse.json(BLOCKED)))
    const onExclusionsChange = vi.fn()
    const user = userEvent.setup()
    show({ onExclusionsChange })
    const list = await screen.findByRole('list', { name: '설명 없는 파일' })
    const row = within(list).getByText('/자료/견적서.xlsx').closest('li')!

    // when: 사유 없이
    await user.click(within(row).getByRole('button', { name: '제외 표시' }))

    // then
    expect(within(row).getByText('제외하는 사유를 적어 주세요.')).toBeInTheDocument()
    expect(onExclusionsChange).not.toHaveBeenCalled()

    // when: 공백만
    await user.type(within(row).getByRole('textbox', { name: '견적서.xlsx 제외 사유' }), '   ')
    await user.click(within(row).getByRole('button', { name: '제외 표시' }))

    // then
    expect(onExclusionsChange).not.toHaveBeenCalled()

    // when: 사유를 적는다
    await user.clear(within(row).getByRole('textbox', { name: '견적서.xlsx 제외 사유' }))
    await user.type(within(row).getByRole('textbox', { name: '견적서.xlsx 제외 사유' }), '내부 참고용')
    await user.click(within(row).getByRole('button', { name: '제외 표시' }))

    // then
    expect(onExclusionsChange).toHaveBeenCalledWith([{ itemId: 50, name: '견적서.xlsx', path: '/자료/견적서.xlsx', reason: '내부 참고용' }])
  })

  it('FE5-20: 설명 없는 파일을 모듈 첨부로 연결할 수 있다', async () => {
    // 근거: 정책 9.3(첨부로 연결), 이슈 #60 FE5-20
    // given
    server.use(http.get(READINESS_URL, () => HttpResponse.json(BLOCKED)))
    const onAttach = vi.fn()
    const user = userEvent.setup()
    show({ onAttach })
    const list = await screen.findByRole('list', { name: '설명 없는 파일' })
    const row = within(list).getByText('/자료/견적서.xlsx').closest('li')!

    // when
    await user.selectOptions(within(row).getByRole('combobox', { name: '견적서.xlsx 연결할 모듈' }), 'm-2')
    await user.click(within(row).getByRole('button', { name: '연결' }))

    // then
    expect(onAttach).toHaveBeenCalledWith('m-2', { itemId: 50, kind: 'FILE', name: '견적서.xlsx', path: '/자료/견적서.xlsx' })
  })

  it('FE5-20: 이미 제외 표시한 파일은 목록에서 해제할 수 있다', async () => {
    // 근거: 정책 9.3 (명세에 없는 확인을 더함)
    // given
    server.use(http.get(READINESS_URL, () => HttpResponse.json(BLOCKED)))
    const onExclusionsChange = vi.fn()
    const user = userEvent.setup()
    show({
      exclusions: [{ itemId: 60, name: '초안.docx', path: '/초안.docx', reason: '폐기' }],
      onExclusionsChange,
    })

    // when
    const list = await screen.findByRole('list', { name: '제외한 파일' })
    expect(within(list).getByText('폐기')).toBeInTheDocument()
    await user.click(within(list).getByRole('button', { name: '초안.docx 제외 해제' }))

    // then
    expect(onExclusionsChange).toHaveBeenCalledWith([])
  })
})
