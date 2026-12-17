import { describe, expect, it } from 'vitest'
import { displayName } from './format'

describe('displayName', () => {
  it('FE3-X27: 탈퇴한 사용자는 "이름 (탈퇴)", 아니면 이름 그대로 보인다', () => {
    // 근거: 정책 7.8 제3항
    expect(displayName('홍길동', true)).toBe('홍길동 (탈퇴)')
    expect(displayName('홍길동', false)).toBe('홍길동')
    expect(displayName('홍길동')).toBe('홍길동')
  })

  it('FE3-X27: 이름이 비어 있으면 탈퇴 여부만 보인다', () => {
    expect(displayName(undefined, true)).toBe('(탈퇴)')
    expect(displayName(null, false)).toBe('')
  })
})
