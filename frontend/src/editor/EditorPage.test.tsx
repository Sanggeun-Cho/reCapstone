import { screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { http, HttpResponse } from 'msw'
import { describe, expect, it } from 'vitest'
import { routes } from '../app/routes'
import { problem } from '../test/api'
import { CURRENT_URL, EDITOR_PATH, defaultDraft, mockEditor } from '../test/editorApi'
import { renderRoutes } from '../test/render'
import { server } from '../test/server'
import { setViewportWidth } from '../test/viewport'

async function openOverview(user: ReturnType<typeof userEvent.setup>) {
  await user.click(await screen.findByRole('button', { name: '업무 개요 업무 개요 제목', expanded: false }))
  return within(screen.getByRole('region', { name: '업무 개요 업무 개요 제목' }))
}

async function changeTitleField(user: ReturnType<typeof userEvent.setup>, text: string) {
  const region = await openOverview(user)
  const input = region.getByRole('textbox', { name: '이름' })
  await user.clear(input)
  await user.type(input, text)
  return input
}

describe('편집기 저장', () => {
  it('FE5-12: 수정 후 저장하면 version을 담아 PUT하고, 성공하면 version이 갱신된다', async () => {
    // 근거: 정책 9.2 제5항(낙관적 잠금), 이슈 #60 FE5-12
    // given
    const state = mockEditor()
    const user = userEvent.setup()
    renderRoutes(routes, EDITOR_PATH)
    await changeTitleField(user, '새 총괄')

    // when
    await user.click(screen.getByRole('button', { name: '저장' }))

    // then
    expect(await screen.findByText('저장했어요')).toBeInTheDocument()
    expect(state.saves).toHaveLength(1)
    expect(state.saves[0]).toMatchObject({ version: 3, title: '재무 인수인계서' })
    expect(state.saves[0]!.modules).toHaveLength(7)
    expect(state.saves[0]!.modules[0]).toMatchObject({ id: 'm-1', type: 'OVERVIEW', data: { title: '새 총괄' } })

    // when: 다시 고쳐 저장한다
    await user.type(within(screen.getByRole('region', { name: /^업무 개요/ })).getByRole('textbox', { name: '메모' }), '추가')
    await user.click(screen.getByRole('button', { name: '저장' }))

    // then: 갱신된 version(4)으로 보낸다
    await waitFor(() => expect(state.saves).toHaveLength(2))
    expect(state.saves[1]!.version).toBe(4)
  })

  it('FE5-12: 문서 제목을 고칠 수 있고 저장 본문에 담긴다', async () => {
    // 근거: 정책 9.2(제목 1~100자), HandoverDocumentSaveReq.title (명세에 없는 확인을 더함)
    // given
    const state = mockEditor()
    const user = userEvent.setup()
    renderRoutes(routes, EDITOR_PATH)
    const title = await screen.findByRole('textbox', { name: '문서 제목' })

    // when
    await user.clear(title)
    await user.type(title, '재무 인계서 v2')
    await user.click(screen.getByRole('button', { name: '저장' }))

    // then
    await waitFor(() => expect(state.saves).toHaveLength(1))
    expect(state.saves[0]!.title).toBe('재무 인계서 v2')
  })

  it('FE5-12: 값이 빈 항목은 본문에서 빼고, NUMBER는 숫자로 보낸다', async () => {
    // 근거: 별표 1(NUMBER는 JSON 숫자, 빈 값은 보내지 않는다), HandoverDocumentValidator.checkNumber (명세에 없는 확인을 더함)
    // given
    const state = mockEditor({
      doc: defaultDraft({
        modules: [
          { id: 'm-1', type: 'OVERVIEW', data: { title: '개요', note: '' }, attachments: [] },
          { id: 'm-3', type: 'ONGOING_WORK', data: { title: '프로젝트', hours: 2.5 }, attachments: [] },
        ],
      }),
    })
    const user = userEvent.setup()
    renderRoutes(routes, EDITOR_PATH)
    await user.click(await screen.findByRole('button', { name: '진행 중 업무 프로젝트', expanded: false }))
    const hours = within(screen.getByRole('region', { name: '진행 중 업무 프로젝트' })).getByRole('textbox', { name: '소요' })
    await user.clear(hours)
    await user.type(hours, '4')

    // when
    await user.click(screen.getByRole('button', { name: '저장' }))

    // then
    await waitFor(() => expect(state.saves).toHaveLength(1))
    expect(state.saves[0]!.modules[0]!.data).toEqual({ title: '개요' })
    expect(state.saves[0]!.modules[1]!.data).toEqual({ title: '프로젝트', hours: 4 })
  })

  it('FE5-12: 형식이 틀린 값이 있으면 저장 요청을 보내지 않는다', async () => {
    // 근거: 정책 9.2 제6항(형식 검증), 이슈 #60 FE5-05 (명세에 없는 확인을 더함)
    // given
    const state = mockEditor({ doc: defaultDraft({ modules: [{ id: 'm-3', type: 'ONGOING_WORK', data: { title: '프로젝트' }, attachments: [] }] }) })
    const user = userEvent.setup()
    renderRoutes(routes, EDITOR_PATH)
    await user.click(await screen.findByRole('button', { name: '진행 중 업무 프로젝트', expanded: false }))
    await user.type(within(screen.getByRole('region', { name: '진행 중 업무 프로젝트' })).getByRole('textbox', { name: '소요' }), '1.55')

    // when
    await user.click(screen.getByRole('button', { name: '저장' }))

    // then
    expect(await screen.findByText('소수점 아래 1자리까지 입력할 수 있습니다.')).toBeInTheDocument()
    expect(state.saves).toHaveLength(0)
  })

  it('FE5-12: 삭제한 모듈은 확인한 id로 confirmDeletedModuleIds에 실어 보낸다', async () => {
    // 근거: 정책 9.2 제8항, MODULE_DELETE_UNCONFIRMED, 이슈 #60 화면 설계
    // given
    const state = mockEditor()
    const user = userEvent.setup()
    renderRoutes(routes, EDITOR_PATH)
    await user.click(await screen.findByRole('button', { name: '반복 업무 삭제' }))
    await user.click(within(await screen.findByRole('dialog')).getByRole('button', { name: '삭제' }))

    // when
    await user.click(screen.getByRole('button', { name: '저장' }))

    // then
    await waitFor(() => expect(state.saves).toHaveLength(1))
    expect(state.saves[0]!.modules.map((m) => m.id)).not.toContain('m-2')
    expect(state.saves[0]!.confirmDeletedModuleIds).toEqual(['m-2'])
  })

  it('FE5-13: 버전 충돌(409)이면 안내와 "새로 불러오기"를 보이고, 누르면 서버 내용으로 되돌린다', async () => {
    // 근거: 정책 9.2 제5항, 이슈 #60 FE5-13
    // given
    const state = mockEditor({ saveError: () => problem(409, 'HANDOVER_DOCUMENT_VERSION_CONFLICT', '다른 화면에서 먼저 저장된 내용이 있습니다.') })
    const user = userEvent.setup()
    renderRoutes(routes, EDITOR_PATH)
    await changeTitleField(user, '내 수정')

    // when
    await user.click(screen.getByRole('button', { name: '저장' }))

    // then
    expect(await screen.findByRole('alert')).toHaveTextContent('다른 화면에서 먼저 저장된 내용이 있습니다')

    // when: 그 사이 다른 곳에서 저장된 문서를 새로 불러온다
    state.doc = { ...state.doc!, title: '다른 곳 제목', version: 4 }
    await user.click(screen.getByRole('button', { name: '새로 불러오기' }))

    // then
    await waitFor(() => expect(screen.getByRole('textbox', { name: '문서 제목' })).toHaveValue('다른 곳 제목'))
    expect(screen.queryByRole('alert')).not.toBeInTheDocument()
  })

  it('FE5-14: 400 INVALID_HANDOVER_DOCUMENT이면 해당 모듈의 필드에 오류를 표시한다', async () => {
    // 근거: 정책 9.2 제6항, 이슈 #60 FE5-14
    // given
    const state = mockEditor({
      saveError: () =>
        problem(400, 'INVALID_HANDOVER_DOCUMENT', '입력한 내용 중 형식에 맞지 않는 항목이 있습니다.', {
          errors: [{ path: 'modules[1].data.title', reason: 'TOO_LONG', message: '서버: 100자 이하로 입력해 주세요.' }],
        }),
    })
    const user = userEvent.setup()
    renderRoutes(routes, EDITOR_PATH)
    await changeTitleField(user, '내 수정')

    // when
    await user.click(screen.getByRole('button', { name: '저장' }))

    // then: 두 번째 모듈(반복 업무)이 펼쳐지고 이름 칸에 오류가 보인다
    const region = within(await screen.findByRole('region', { name: '반복 업무 반복 업무 제목' }))
    expect(region.getByText('서버: 100자 이하로 입력해 주세요.')).toBeInTheDocument()
    expect(region.getByRole('textbox', { name: '이름' })).toHaveAttribute('aria-invalid', 'true')
    expect(state.saves).toHaveLength(1)
  })

  it('FE5-14: 문서 제목 오류와 특정 모듈에 속하지 않는 오류도 사용자에게 보인다', async () => {
    // 근거: 정책 9.2 제6항(제목 1~100자, 업무 개요 정확히 1개) (명세에 없는 확인을 더함)
    // given
    mockEditor({
      saveError: () =>
        problem(400, 'INVALID_HANDOVER_DOCUMENT', '입력한 내용 중 형식에 맞지 않는 항목이 있습니다.', {
          errors: [
            { path: 'title', reason: 'INVALID_TITLE', message: '서버: 제목을 확인해 주세요.' },
            { path: 'modules', reason: 'OVERVIEW_COUNT', message: '서버: 업무 개요 모듈은 정확히 1개 있어야 합니다.' },
          ],
        }),
    })
    const user = userEvent.setup()
    renderRoutes(routes, EDITOR_PATH)
    await changeTitleField(user, '내 수정')

    // when
    await user.click(screen.getByRole('button', { name: '저장' }))

    // then
    expect(await screen.findByText('서버: 제목을 확인해 주세요.')).toBeInTheDocument()
    expect(screen.getByText('서버: 업무 개요 모듈은 정확히 1개 있어야 합니다.')).toBeInTheDocument()
  })

  it.each([
    { name: '400 HANDOVER_DOCUMENT_TOO_LARGE', response: () => problem(400, 'HANDOVER_DOCUMENT_TOO_LARGE', '문서가 너무 깁니다.') },
    { name: '413', response: () => new HttpResponse(null, { status: 413 }) },
  ])('FE5-15: $name이면 크기 초과 안내를 보인다', async ({ response }) => {
    // 근거: 정책 9.2 제7항(512KB), 이슈 #60 FE5-15
    // given
    mockEditor({ saveError: response })
    const user = userEvent.setup()
    renderRoutes(routes, EDITOR_PATH)
    await changeTitleField(user, '내 수정')

    // when
    await user.click(screen.getByRole('button', { name: '저장' }))

    // then
    expect(await screen.findByRole('alert')).toHaveTextContent('문서가 너무 깁니다(최대 512KB). 긴 내용은 파일로 올려 모듈에 첨부해 주세요.')
  })

  it('FE5-16: 저장하지 않은 변경이 있으면 다른 경로로 이동할 때 경고하고, 계속 편집하면 머무른다', async () => {
    // 근거: 이슈 #60 화면 설계(저장 전 이탈 경고), FE5-16
    // given
    mockEditor()
    const user = userEvent.setup()
    renderRoutes(routes, EDITOR_PATH)
    await changeTitleField(user, '내 수정')

    // when
    await user.click(screen.getByRole('link', { name: '파일' }))

    // then
    const dialog = await screen.findByRole('dialog', { name: '저장하지 않은 변경이 있어요' })
    await userEvent.setup().click(within(dialog).getByRole('button', { name: '계속 편집' }))
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument()
    expect(screen.getByRole('list', { name: '모듈 목록' })).toBeInTheDocument()
    expect(screen.getByRole('textbox', { name: '이름' })).toHaveValue('내 수정')
  })

  it('FE5-16: 경고에서 나가기를 고르면 이동한다', async () => {
    // 근거: 이슈 #60 FE5-16
    // given
    mockEditor()
    const user = userEvent.setup()
    renderRoutes(routes, EDITOR_PATH)
    await changeTitleField(user, '내 수정')

    // when
    await user.click(screen.getByRole('link', { name: '파일' }))
    await user.click(within(await screen.findByRole('dialog', { name: '저장하지 않은 변경이 있어요' })).getByRole('button', { name: '나가기' }))

    // then
    await waitFor(() => expect(screen.queryByRole('list', { name: '모듈 목록' })).not.toBeInTheDocument())
    expect(screen.getByRole('link', { name: '파일' })).toHaveAttribute('aria-current', 'page')
  })

  it('FE5-16: 변경이 없거나 저장을 마쳤으면 경고 없이 이동한다', async () => {
    // 근거: 이슈 #60 FE5-16 (명세에 없는 확인을 더함)
    // given
    mockEditor()
    const user = userEvent.setup()
    renderRoutes(routes, EDITOR_PATH)
    await changeTitleField(user, '내 수정')
    await user.click(screen.getByRole('button', { name: '저장' }))
    await screen.findByText('저장했어요')

    // when
    await user.click(screen.getByRole('link', { name: '파일' }))

    // then
    await waitFor(() => expect(screen.getByRole('link', { name: '파일' })).toHaveAttribute('aria-current', 'page'))
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument()
  })

  it('FE5-22: 모바일 폭이면 편집 화면 대신 "PC에서 편집할 수 있어요" 안내를 보인다', async () => {
    // 근거: docs/intent/프론트-화면-구조.md(모바일은 편집 불가), 이슈 #60 FE5-22
    // given
    mockEditor()
    setViewportWidth(375)

    // when
    renderRoutes(routes, EDITOR_PATH)

    // then
    expect(await screen.findByText('PC에서 편집할 수 있어요')).toBeInTheDocument()
    expect(screen.queryByRole('list', { name: '모듈 목록' })).not.toBeInTheDocument()
    expect(screen.queryByRole('button', { name: '저장' })).not.toBeInTheDocument()
  })

  it.each(['OWNER', 'RECEIVER'] as const)('FE5-23: 담당자가 아닌 %s는 편집하지 못하고 읽기 링크만 본다', async (role) => {
    // 근거: 정책 9.1(작성은 담당자만), 이슈 #60 FE5-23
    // given
    mockEditor({ role })
    renderRoutes(routes, EDITOR_PATH)

    // then
    expect(await screen.findByText('담당자만 편집할 수 있어요')).toBeInTheDocument()
    expect(screen.queryByRole('button', { name: '저장' })).not.toBeInTheDocument()
    expect(screen.queryByRole('list', { name: '모듈 목록' })).not.toBeInTheDocument()
    expect(screen.getByRole('link', { name: '문서 읽기' })).toHaveAttribute('href', '/spaces/7/handover-document/view')
  })

  it('FE5-23: 인계 중이면 담당자도 편집하지 못한다', async () => {
    // 근거: 정책 9.1(인계 중에는 문서를 바꿀 수 없다), HANDOVER_IN_PROGRESS, 이슈 #60 FE5-23
    // given
    mockEditor({ locked: true })
    renderRoutes(routes, EDITOR_PATH)

    // then
    expect(await screen.findByText('인계 중이라 편집할 수 없어요')).toBeInTheDocument()
    expect(screen.queryByRole('button', { name: '저장' })).not.toBeInTheDocument()
    expect(screen.queryByRole('list', { name: '모듈 목록' })).not.toBeInTheDocument()
  })

  it('FE5-23: 조회가 403이면 접근 불가 안내를 보인다', async () => {
    // 근거: 정책 4.3(볼 수 없는 이유는 같은 안내), 이슈 #60 FE5-23
    // given
    mockEditor()
    server.use(http.get(CURRENT_URL, () => problem(403, 'ACCESS_DENIED', '이 작업을 할 권한이 없습니다.')))
    renderRoutes(routes, EDITOR_PATH)

    // then
    expect(await screen.findByText('이 문서를 편집할 수 없어요')).toBeInTheDocument()
    expect(screen.queryByRole('button', { name: '저장' })).not.toBeInTheDocument()
  })

  it('FE5-25: 응답을 기다리는 동안 스켈레톤을 보인다', async () => {
    // 근거: 이슈 #60 FE5-25
    // given
    mockEditor()
    // 공용 보정(setup.ts)이 진행 중인 요청이 끝나길 기다리므로, 시간 지연 대신 직접 열어 주는 응답으로 로딩 상태를 붙잡아 둔다
    let release: () => void = () => {}
    const gate = new Promise<void>((resolve) => {
      release = resolve
    })
    server.use(
      http.get(CURRENT_URL, async () => {
        await gate
        return HttpResponse.json(defaultDraft())
      }),
    )

    // when
    renderRoutes(routes, EDITOR_PATH)

    // then
    expect(await screen.findByRole('status', { name: '문서를 불러오는 중' })).toBeInTheDocument()
    release()
    expect(await screen.findByRole('list', { name: '모듈 목록' })).toBeInTheDocument()
    expect(screen.queryByRole('status', { name: '문서를 불러오는 중' })).not.toBeInTheDocument()
  })

  it('FE5-25: 조회가 실패하면 오류와 다시 시도 버튼을 보인다', async () => {
    // 근거: 이슈 #60 FE5-25 (명세에 없는 확인을 더함)
    // given
    mockEditor()
    server.use(http.get(CURRENT_URL, () => problem(500, 'INTERNAL_ERROR', '서버 오류')))

    // when
    renderRoutes(routes, EDITOR_PATH)

    // then
    expect(await screen.findByRole('button', { name: '다시 시도' })).toBeInTheDocument()
  })
})
