import { screen, within } from '@testing-library/react'
import { http, HttpResponse } from 'msw'
import { describe, expect, it } from 'vitest'
import { routes } from '../app/routes'
import { renderRoutes } from '../test/render'
import { server } from '../test/server'

const ME = '*/api/v1/users/me'

// 로고 도장은 '인계점' 세 글자를 모두 담는다(상근님 화면 확인 피드백, 2026-12-16).
// 글자를 두 줄(인계 / 점)로 나눠 써도 도장 하나의 이름은 '인계점'으로 읽혀야 한다.
function expectSeal(container: HTMLElement) {
  const seal = within(container).getByRole('img', { name: '인계점' })
  expect(seal.textContent?.replace(/\s/g, '')).toBe('인계점')
}

describe('로고 도장', () => {
  it('헤더 도장 안에 인계점 세 글자가 모두 있다', async () => {
    // 근거: 이슈 #55 화면 설계 "헤더: 로고", PR #65 화면 확인 피드백
    // given
    server.use(http.get(ME, () => HttpResponse.json({ id: 1, name: '김인계', role: 'USER' })))

    // when
    renderRoutes(routes, '/')

    // then
    expectSeal(await screen.findByRole('banner'))
  })

  it('쇼케이스 표제 도장 안에 인계점 세 글자가 모두 있다', async () => {
    // 근거: 이슈 #55 범위 "쇼케이스 페이지 /_design", PR #65 화면 확인 피드백
    // given / when
    renderRoutes(routes, '/_design')

    // then
    expectSeal(await screen.findByRole('main'))
  })

  it('로그인 자리 화면에도 같은 도장이 있다', async () => {
    // 근거: PR #65 화면 확인 피드백 "로고가 쓰이는 곳 모두 반영"
    // given / when
    renderRoutes(routes, '/login')

    // then
    expectSeal(await screen.findByRole('main'))
  })

  it('도장 안 인계점은 줄을 나누지 않고 한 줄로 쓴다', async () => {
    // 근거: PR #65 화면 확인 2차 피드백 "두 줄이 아니라 한 줄로" (2026-12-16)
    // given
    server.use(http.get(ME, () => HttpResponse.json({ id: 1, name: '김인계', role: 'USER' })))

    // when
    renderRoutes(routes, '/')

    // then: 도장 안 글자 줄은 하나이고, 그 줄에 세 글자가 모두 있다
    const seal = within(await screen.findByRole('banner')).getByRole('img', { name: '인계점' })
    const rows = Array.from(seal.children)
    expect(rows).toHaveLength(1)
    expect(rows[0]?.textContent?.trim()).toBe('인계점')
  })
})
