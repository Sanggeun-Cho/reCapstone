import { screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { http, HttpResponse } from 'msw'
import { describe, expect, it } from 'vitest'
import { routes } from '../app/routes'
import { problem } from '../test/api'
import { GROUPS_URL, groupSummary, mockSignedIn } from '../test/groupsApi'
import { renderRoutes } from '../test/render'
import { server } from '../test/server'

// Red 이후 코드 리뷰(Gemini)에서 나온 지적을 되짚는 보강 케이스. 기존 테스트 파일은 바꾸지 않았다.

describe('그룹 화면 보강 (코드 리뷰 반영)', () => {
  it('FE3-X25: 주소의 그룹 번호가 숫자가 아니면 API를 부르지 않고 접근 불가 안내를 보인다', async () => {
    // 근거: 주소 값을 그대로 API 경로에 넣으면 경로가 조작될 수 있다
    // given: 어떤 그룹 API 핸들러도 등록하지 않는다(호출되면 onUnhandledFrame 오류로 실패한다)
    mockSignedIn()

    // when
    renderRoutes(routes, '/groups/..%2F..%2Fusers')

    // then
    expect(await screen.findByRole('heading', { name: '이 그룹을 볼 수 없어요' })).toBeInTheDocument()
  })

  it('FE3-X26: "더 보기"가 실패하면 목록은 그대로 두고 오류를 알린다', async () => {
    // 근거: 다음 페이지 조회 실패를 삼키지 않는다
    // given
    mockSignedIn()
    server.use(
      http.get(GROUPS_URL, ({ request }) =>
        new URL(request.url).searchParams.get('cursor')
          ? problem(500, 'INTERNAL_ERROR', '서버 오류')
          : HttpResponse.json({ items: [groupSummary(1, '첫째 그룹', true)], nextCursor: 'CUR1' }),
      ),
    )
    const user = userEvent.setup()
    renderRoutes(routes, '/groups')

    // when
    await user.click(await screen.findByRole('button', { name: '더 보기' }))

    // then
    expect(await screen.findByRole('alert')).toHaveTextContent('다음 그룹을 불러오지 못했어요')
    expect(screen.getByText('첫째 그룹')).toBeInTheDocument()
  })
})
