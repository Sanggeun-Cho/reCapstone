import { readFileSync } from 'node:fs'
import { resolve } from 'node:path'
import { describe, expect, it } from 'vitest'
import { ApiError } from './client'
import { ERROR_MESSAGES, FALLBACK_MESSAGE, getErrorMessage, messageOf } from './errorMessages'

describe('오류 코드 → 한국어 메시지', () => {
  it('FE0-05: 매핑된 코드는 한국어 메시지를 돌려준다', () => {
    // 근거: 이슈 #55 범위 "오류 코드 → 한국어 메시지 매핑 모듈", 문구는 openapi 오류 예시와 같다
    // given
    const codes = ['INVALID_CREDENTIALS', 'HANDOVER_NOT_YOUR_TURN', 'CSRF_INVALID'] as const

    // when
    const messages = codes.map((code) => getErrorMessage(code))

    // then
    expect(messages).toEqual([
      '이메일 또는 비밀번호가 올바르지 않습니다.',
      '지금은 서명할 차례가 아닙니다. 앞 단계의 서명이 끝나면 다시 시도해 주세요.',
      '보안 토큰이 없거나 만료되었습니다. 페이지를 새로 고친 뒤 다시 시도해 주세요.',
    ])
  })

  it('FE0-06: 매핑에 없는 코드는 공통 문구로 대체한다', () => {
    // 근거: 이슈 #55 테스트 명세 FE0-06
    // given
    const unknownCode = 'SOMETHING_NEW_FROM_SERVER'

    // when
    const message = getErrorMessage(unknownCode)

    // then
    expect(message).toBe(FALLBACK_MESSAGE)
    expect(getErrorMessage(undefined)).toBe(FALLBACK_MESSAGE)
  })

  it('FE0-06: 매핑에 없는 코드라도 서버가 detail을 주면 detail을 쓴다', () => {
    // 근거: 이슈 #55 범위 "매핑에 없는 코드는 detail 또는 공통 문구로 대체한다"
    // given
    const detail = '서버가 보낸 안내 문구입니다.'

    // when
    const message = getErrorMessage('SOMETHING_NEW_FROM_SERVER', detail)

    // then
    expect(message).toBe(detail)
  })

  it('FE0-06: 오류 객체에서 메시지를 고른다(ApiError는 코드, 그 밖은 공통 문구)', () => {
    // 근거: 이슈 #55 범위 "오류 코드 → 한국어 메시지" (화면이 쓰는 진입점, 명세에 없는 확인을 더함)
    // given
    const apiError = new ApiError(401, 'INVALID_CREDENTIALS', 'x', [], null)
    const networkError = new TypeError('Failed to fetch')

    // when / then
    expect(messageOf(apiError)).toBe('이메일 또는 비밀번호가 올바르지 않습니다.')
    expect(messageOf(networkError)).toBe(FALLBACK_MESSAGE)
  })

  it('FE0-07: openapi ProblemDetail.code 열거값이 모두 매핑에 있다', () => {
    // 근거: 이슈 #55 테스트 명세 FE0-07. 백엔드에 코드가 늘면 이 테스트가 먼저 깨진다
    // given
    // vitest는 frontend/에서 실행한다
    const openapiPath = resolve(process.cwd(), '../docs/openapi.json')
    const openapi = JSON.parse(readFileSync(openapiPath, 'utf-8')) as {
      components: { schemas: { ProblemDetail: { properties: { code: { enum: string[] } } } } }
    }
    const codes = openapi.components.schemas.ProblemDetail.properties.code.enum

    // when
    const missing = codes.filter((code) => !ERROR_MESSAGES[code])

    // then
    expect(codes.length).toBeGreaterThan(0)
    expect(missing).toEqual([])
  })

  it('프로토타입 이름(toString 등)이나 공백뿐인 detail은 공통 문구로 대체한다', () => {
    // 근거: 이슈 #55 범위 "매핑에 없는 코드는 detail 또는 공통 문구" (Gemini PR 리뷰에서 더한 경계값)
    // given / when / then
    expect(getErrorMessage('toString')).toBe(FALLBACK_MESSAGE)
    expect(getErrorMessage('constructor', '   ')).toBe(FALLBACK_MESSAGE)
  })
})
