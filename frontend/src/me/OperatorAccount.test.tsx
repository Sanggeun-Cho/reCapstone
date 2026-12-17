import { screen, waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { http, HttpResponse } from 'msw'
import { describe, expect, it } from 'vitest'
import { routes } from '../app/routes'
import { csrfHandler, ME, problem } from '../test/api'
import { renderRoutes } from '../test/render'
import { server } from '../test/server'

const OPERATOR = { ...ME, role: 'OPERATOR' as const }

describe('운영자 계정의 내 정보·보안 화면 (Gemini 리뷰 반영)', () => {
  it('FE1-26: 운영자에게는 탈퇴 탭이 없고 탈퇴 화면은 불가 안내만 보인다', async () => {
    // 근거: 정책 7.8 제1항(운영자 계정은 탈퇴할 수 없다), 10.1 제5항
    // given
    server.use(http.get('*/api/v1/users/me', () => HttpResponse.json({ ...OPERATOR, twoFactorEnabled: true })))

    // when
    renderRoutes(routes, '/me/withdrawal')

    // then
    expect(await screen.findByText('운영자 계정은 탈퇴할 수 없어요.')).toBeInTheDocument()
    expect(screen.queryByRole('link', { name: '탈퇴' })).not.toBeInTheDocument()
    expect(screen.queryByRole('button', { name: '탈퇴하기' })).not.toBeInTheDocument()
  })

  it('FE1-26: 2단계 인증을 등록하지 않은 운영자의 보안 화면은 등록만 보이고 세션·비밀번호는 부르지 않는다', async () => {
    // 근거: 정책 10.2 제2항(등록하기 전에는 등록·내 정보·로그아웃만). 세션 목록 핸들러가 없어 호출되면 테스트가 실패한다
    // given
    server.use(http.get('*/api/v1/users/me', () => HttpResponse.json({ ...OPERATOR, twoFactorEnabled: false })))

    // when
    renderRoutes(routes, '/me/security')

    // then
    expect(await screen.findByRole('button', { name: '2단계 인증 설정 시작' })).toBeInTheDocument()
    expect(screen.queryByRole('heading', { name: '로그인한 기기' })).not.toBeInTheDocument()
    expect(screen.queryByLabelText('현재 비밀번호')).not.toBeInTheDocument()
  })

  it('FE1-26: 운영자에게는 알림 메일 설정이 보이지 않는다', async () => {
    // 근거: 정책 10.1(운영자 세션이 쓰는 기능은 허용 목록뿐, 알림 설정은 이용자 기능)
    // given
    server.use(http.get('*/api/v1/users/me', () => HttpResponse.json({ ...OPERATOR, twoFactorEnabled: true })))

    // when
    renderRoutes(routes, '/me')

    // then
    expect(await screen.findByLabelText('이름')).toBeInTheDocument()
    expect(screen.queryByRole('checkbox', { name: '알림 메일 받기' })).not.toBeInTheDocument()
  })
})

describe('화면에 칸이 없는 필드 오류 (Gemini 리뷰 반영)', () => {
  it('FE1-27: 입력 칸이 없는 필드의 400 오류도 알림으로 보여 준다', async () => {
    // 근거: 이슈 #56 화면 설계 "입력 오류는 필드 아래에" — 칸이 없는 필드(token)는 알림으로 보여야 한다
    // given
    server.use(
      csrfHandler,
      http.post('*/api/v1/auth/password-reset/confirm', () =>
        problem(400, 'INVALID_INPUT', '입력 오류', { errors: [{ field: 'token', message: '토큰이 올바르지 않습니다.' }] }),
      ),
    )
    renderRoutes(routes, '/password-reset/confirm?token=t1')

    // when
    const user = userEvent.setup()
    await user.type(await screen.findByLabelText('새 비밀번호'), 'newpassword1')
    await user.type(screen.getByLabelText('새 비밀번호 확인'), 'newpassword1')
    await user.click(screen.getByRole('button', { name: '비밀번호 바꾸기' }))

    // then
    expect(await screen.findByRole('alert')).toBeInTheDocument()
  })

  it('FE1-27: 메일 링크의 token은 읽은 뒤 주소창에서 지운다', async () => {
    // 근거: 일회용 token이 방문 기록에 남지 않게 함 (정책 7.1, 7.6 token은 한 번만 쓴다)
    // given / when
    const { router } = renderRoutes(routes, '/password-reset/confirm?token=t1')
    await screen.findByLabelText('새 비밀번호')

    // then: 폼은 열려 있고 주소에는 token이 없다
    await waitFor(() => expect(router.state.location.search).toBe(''))
  })

  it('FE1-27: 공백뿐인 token은 무효 안내를 보여 준다', async () => {
    // 근거: 정책 7.6 (유효하지 않은 token)
    // given / when
    renderRoutes(routes, '/password-reset/confirm?token=%20')

    // then
    expect(await screen.findByRole('alert')).toHaveTextContent('링크가 유효하지 않거나 만료되었습니다.')
  })
})
