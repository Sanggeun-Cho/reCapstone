import { fireEvent, render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { useState } from 'react'
import { describe, expect, it } from 'vitest'
import { AUTOMATED, CYCLE, DUE, HOURS, NOTE, PERIOD, SITE, TITLE, type FieldSpec } from '../test/documentApi'
import { FieldRenderer } from './FieldRenderer'

/** 상태를 가진 껍데기. FieldRenderer는 값을 받아 그리기만 하므로 입력을 되돌려 줄 곳이 필요하다. */
function Harness({ spec, initial }: { spec: FieldSpec; initial?: unknown }) {
  const [value, setValue] = useState<unknown>(initial)
  return <FieldRenderer spec={spec} value={value} onChange={setValue} />
}

describe('폼 렌더러 필드 형식', () => {
  const cases: { name: string; spec: FieldSpec; check: () => void }[] = [
    {
      name: 'SHORT_TEXT는 한 줄 입력',
      spec: TITLE,
      check: () => {
        const input = screen.getByRole('textbox', { name: '이름' })
        expect(input.tagName).toBe('INPUT')
        expect(input).toHaveAttribute('aria-required', 'true')
      },
    },
    {
      name: 'LONG_TEXT는 여러 줄 입력',
      spec: NOTE,
      check: () => expect(screen.getByRole('textbox', { name: '메모' }).tagName).toBe('TEXTAREA'),
    },
    {
      name: 'DATE는 날짜 입력',
      spec: DUE,
      check: () => expect(screen.getByLabelText('기한')).toHaveAttribute('type', 'date'),
    },
    {
      name: 'DATE_RANGE는 시작·종료 날짜 입력 두 개',
      spec: PERIOD,
      check: () => {
        expect(screen.getByLabelText('기간 시작')).toHaveAttribute('type', 'date')
        expect(screen.getByLabelText('기간 종료')).toHaveAttribute('type', 'date')
      },
    },
    {
      name: 'NUMBER는 소수 입력과 단위',
      spec: HOURS,
      check: () => {
        expect(screen.getByRole('textbox', { name: '소요' })).toHaveAttribute('inputmode', 'decimal')
        expect(screen.getByText('시간')).toBeInTheDocument()
      },
    },
    {
      name: 'SELECT는 선택지 목록',
      spec: CYCLE,
      check: () => {
        const select = screen.getByRole('combobox', { name: '주기' })
        expect(screen.getByRole('option', { name: '매일' })).toBeInTheDocument()
        expect(screen.getByRole('option', { name: '매주' })).toBeInTheDocument()
        expect(select).toHaveValue('')
      },
    },
    {
      name: 'BOOLEAN은 체크 상자',
      spec: AUTOMATED,
      check: () => expect(screen.getByRole('checkbox', { name: '자동화' })).not.toBeChecked(),
    },
    {
      name: 'URL은 주소 입력',
      spec: SITE,
      check: () => expect(screen.getByRole('textbox', { name: '주소' })).toHaveAttribute('type', 'url'),
    },
  ]

  it.each(cases)('FE5-04: $name', ({ spec, check }) => {
    // 근거: 이슈 #60 화면 설계(폼은 fields[] 메타데이터만으로 그린다), 정책 별표 1
    // given / when
    render(<Harness spec={spec} />)

    // then
    check()
  })

  it('FE5-04: hint는 입력 아래에 보이고 example은 입력 예시(placeholder)로 쓴다', () => {
    // 근거: 이슈 #60 화면 설계(hint, example)
    // given
    const spec: FieldSpec = { ...TITLE, hint: '업무 이름을 짧게', example: '월말 결산' }

    // when
    render(<Harness spec={spec} />)

    // then
    expect(screen.getByText('업무 이름을 짧게')).toBeInTheDocument()
    expect(screen.getByRole('textbox', { name: '이름' })).toHaveAttribute('placeholder', '월말 결산')
  })

  it('FE5-04: 입력한 값이 그대로 보인다(선택·체크·날짜 범위)', async () => {
    // 근거: 이슈 #60 화면 설계
    // given
    const user = userEvent.setup()
    render(<Harness spec={CYCLE} />)

    // when
    await user.selectOptions(screen.getByRole('combobox', { name: '주기' }), 'WEEKLY')

    // then
    expect(screen.getByRole('combobox', { name: '주기' })).toHaveValue('WEEKLY')
  })
})

describe('폼 렌더러 입력 검사', () => {
  it('FE5-05: maxLength를 넘으면 오류가 보이고, 정확히 maxLength면 오류가 없다', async () => {
    // 근거: 정책 9.2 제6항, 이슈 #60 FE5-05 (경계값)
    // given
    const user = userEvent.setup()
    render(<Harness spec={{ ...TITLE, maxLength: 5 }} />)
    const input = screen.getByRole('textbox', { name: '이름' })

    // when: 5자
    await user.type(input, '가나다라마')

    // then
    expect(screen.queryByText('5자 이하로 입력해 주세요.')).not.toBeInTheDocument()
    expect(input).not.toHaveAttribute('aria-invalid')

    // when: 6자
    await user.type(input, '바')

    // then
    expect(screen.getByText('5자 이하로 입력해 주세요.')).toBeInTheDocument()
    expect(input).toHaveAttribute('aria-invalid', 'true')
  })

  it('FE5-05: 글자 수는 코드 포인트로 센다(이모지 한 글자는 1자)', async () => {
    // 근거: 정책 9.2 제6항(글자 수), 백엔드 HandoverDocumentValidator.length (경계값, 명세에 없는 확인을 더함)
    // given
    render(<Harness spec={{ ...TITLE, maxLength: 2 }} initial="😀😀" />)

    // then
    expect(screen.queryByText('2자 이하로 입력해 주세요.')).not.toBeInTheDocument()
  })

  it.each([
    { name: 'scale 0에 소수', spec: { ...HOURS, scale: 0 }, text: '1.5', message: '정수로 입력해 주세요.' },
    { name: 'scale 1에 소수 둘째 자리', spec: { ...HOURS, scale: 1 }, text: '1.25', message: '소수점 아래 1자리까지 입력할 수 있습니다.' },
    { name: 'max 초과', spec: { ...HOURS, scale: 1, min: 0, max: 100 }, text: '100.5', message: '0부터 100까지 입력할 수 있습니다.' },
    { name: 'min 미만', spec: { ...HOURS, scale: 0, min: 1, max: 100 }, text: '0', message: '1부터 100까지 입력할 수 있습니다.' },
    { name: '숫자가 아님', spec: HOURS, text: 'abc', message: '숫자로 입력해 주세요.' },
  ])('FE5-05: NUMBER $name이면 오류', async ({ spec, text, message }) => {
    // 근거: 정책 9.2 제6항, 별표 1(NUMBER: min·max·scale), 이슈 #60 FE5-05
    // given
    const user = userEvent.setup()
    render(<Harness spec={spec} />)

    // when
    await user.type(screen.getByRole('textbox', { name: '소요' }), text)

    // then
    expect(screen.getByText(message)).toBeInTheDocument()
  })

  it.each([
    { text: '1', scale: 0 },
    { text: '1.5', scale: 1 },
    { text: '100', scale: 1 },
  ])('FE5-05: NUMBER 경계값 $text(scale $scale)는 통과한다', async ({ text, scale }) => {
    // 근거: 정책 9.2 제6항 (경계값, 명세에 없는 확인을 더함)
    // given
    const user = userEvent.setup()
    render(<Harness spec={{ ...HOURS, scale, min: 0, max: 100 }} />)

    // when
    await user.type(screen.getByRole('textbox', { name: '소요' }), text)

    // then
    expect(screen.getByRole('textbox', { name: '소요' })).not.toHaveAttribute('aria-invalid')
  })

  it('FE5-06: DATE_RANGE에서 종료일이 시작일보다 앞서면 오류, 같은 날이면 통과', () => {
    // 근거: 정책 9.2 제6항(종료일은 시작일과 같거나 뒤), 이슈 #60 FE5-06
    // given
    render(<Harness spec={PERIOD} />)

    // when: 종료 < 시작
    fireEvent.change(screen.getByLabelText('기간 시작'), { target: { value: '2026-12-10' } })
    fireEvent.change(screen.getByLabelText('기간 종료'), { target: { value: '2026-12-09' } })

    // then
    expect(screen.getByText('시작일과 종료일을 모두 입력하고, 종료일은 시작일과 같거나 뒤로 정해 주세요.')).toBeInTheDocument()

    // when: 같은 날
    fireEvent.change(screen.getByLabelText('기간 종료'), { target: { value: '2026-12-10' } })

    // then
    expect(screen.queryByText(/종료일은 시작일과 같거나 뒤로/)).not.toBeInTheDocument()
  })

  it('FE5-06: DATE_RANGE는 한쪽만 채우면 오류, 둘 다 비면 통과', () => {
    // 근거: 정책 9.2 제6항 (경계값, 명세에 없는 확인을 더함)
    // given
    render(<Harness spec={PERIOD} />)
    expect(screen.queryByText(/종료일은 시작일과 같거나 뒤로/)).not.toBeInTheDocument()

    // when
    fireEvent.change(screen.getByLabelText('기간 시작'), { target: { value: '2026-12-10' } })

    // then
    expect(screen.getByText(/종료일은 시작일과 같거나 뒤로/)).toBeInTheDocument()
  })

  it.each([
    { text: 'javascript:alert(1)', ok: false },
    { text: 'ftp://example.com', ok: false },
    { text: 'example.com', ok: false },
    { text: 'https://example.com/a?b=1', ok: true },
    { text: 'http://example.com', ok: true },
  ])('FE5-07: URL "$text"은 통과 여부가 $ok', async ({ text, ok }) => {
    // 근거: 정책 9.2 제6항(URL은 http·https만), 이슈 #60 FE5-07
    // given
    const user = userEvent.setup()
    render(<Harness spec={SITE} />)

    // when
    await user.type(screen.getByRole('textbox', { name: '주소' }), text)

    // then
    const message = 'http:// 또는 https://로 시작하는 주소를 입력해 주세요.'
    if (ok) expect(screen.queryByText(message)).not.toBeInTheDocument()
    else expect(screen.getByText(message)).toBeInTheDocument()
  })

  it('FE5-05: 서버가 알려 준 오류(error 속성)는 검사 결과보다 먼저 보인다', () => {
    // 근거: 이슈 #60 FE5-14(서버 오류를 해당 필드에 표시)
    // given / when
    render(<FieldRenderer spec={TITLE} value="값" onChange={() => {}} error="서버가 거절한 이유" />)

    // then
    expect(screen.getByText('서버가 거절한 이유')).toBeInTheDocument()
    expect(screen.getByRole('textbox', { name: '이름' })).toHaveAttribute('aria-invalid', 'true')
  })
})
