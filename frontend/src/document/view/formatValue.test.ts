import { describe, expect, it } from 'vitest'
import { AUTOMATED, CYCLE, DUE, HOURS, NOTE, PERIOD } from '../../test/documentApi'
import { formatValue } from './formatValue'

describe('값 포맷', () => {
  it('FE6-04: SELECT는 라벨, BOOLEAN은 예/아니오, DATE_RANGE는 "시작 ~ 끝", NUMBER는 단위를 붙인다', () => {
    // 근거: 정책 9.2, 이슈 #61 FE6-04
    // given / when / then
    expect(formatValue(CYCLE, 'WEEKLY')).toBe('매주')
    expect(formatValue(AUTOMATED, true)).toBe('예')
    expect(formatValue(AUTOMATED, false)).toBe('아니오')
    expect(formatValue(PERIOD, { start: '2026-12-01', end: '2026-12-31' })).toBe('2026-12-01 ~ 2026-12-31')
    expect(formatValue(HOURS, 1.5)).toBe('1.5 시간')
    expect(formatValue(DUE, '2026-12-24')).toBe('2026-12-24')
  })

  it('FE6-04: 비어 있는 값은 null이다(false·0은 값이다)', () => {
    // 근거: 이슈 #61 FE6-05
    expect(formatValue(NOTE, undefined)).toBeNull()
    expect(formatValue(NOTE, null)).toBeNull()
    expect(formatValue(NOTE, '  ')).toBeNull()
    expect(formatValue(AUTOMATED, false)).not.toBeNull()
    expect(formatValue(HOURS, 0)).toBe('0.0 시간')
  })

  it('FE6-04: 선택지에 없는 코드는 코드 그대로 보인다', () => {
    // 근거: 인계 뒤 선택지가 바뀌어도 스냅샷을 읽을 수 있어야 한다(정책 5.2 제3항)
    expect(formatValue(CYCLE, 'MONTHLY')).toBe('MONTHLY')
  })
})
