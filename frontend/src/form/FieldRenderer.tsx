import { useId } from 'react'
import type { FieldSpec } from '../document/api'
import { validateField } from './validate'

interface Props {
  spec: FieldSpec
  value: unknown
  onChange: (value: unknown) => void
  /** 서버가 알려 준 오류. 있으면 입력 검사 결과보다 먼저 보인다 */
  error?: string | undefined
}

const text = (value: unknown) => (value === undefined || value === null ? '' : String(value))

/**
 * 모듈 항목 하나를 필드 메타데이터(type, required, maxLength, min·max·scale, options, hint, example)만으로 그린다.
 * 값은 호출한 쪽이 가진다: 글·날짜·선택 코드는 문자열, 기간은 {start, end}, 체크는 boolean, 숫자는 입력한 글 그대로 올려 준다.
 */
export function FieldRenderer({ spec, value, onChange, error }: Props) {
  const id = useId()
  const noteId = `${id}-note`
  const shownError = error ?? validateField(spec, value)
  const note = shownError ?? spec.hint
  const common = {
    id,
    'aria-required': spec.required ? true : undefined,
    'aria-invalid': shownError ? true : undefined,
    'aria-describedby': note ? noteId : undefined,
  }
  const noteView = note && (
    <p id={noteId} className={shownError ? 'field__error' : 'field__hint'} aria-live={shownError ? 'polite' : undefined}>
      {note}
    </p>
  )

  if (spec.type === 'BOOLEAN') {
    return (
      <div className="field field--wide">
        <label className="switch" htmlFor={id}>
          <input {...common} type="checkbox" checked={value === true} onChange={(event) => onChange(event.target.checked)} />
          {spec.label}
        </label>
        {noteView}
      </div>
    )
  }

  if (spec.type === 'DATE_RANGE') {
    const range = (typeof value === 'object' && value !== null ? value : {}) as { start?: string; end?: string }
    return (
      <div className="field field--wide">
        <div className="field-range" role="group" aria-label={spec.label} aria-describedby={note ? noteId : undefined}>
          <RangeInput label={`${spec.label} 시작`} value={text(range.start)} invalid={Boolean(shownError)} onChange={(start) => onChange({ ...range, start })} />
          <RangeInput label={`${spec.label} 종료`} value={text(range.end)} invalid={Boolean(shownError)} onChange={(end) => onChange({ ...range, end })} />
        </div>
        {noteView}
      </div>
    )
  }

  let control
  switch (spec.type) {
    case 'LONG_TEXT':
      control = <textarea {...common} className="input input--area" rows={4} placeholder={spec.example} value={text(value)} onChange={(event) => onChange(event.target.value)} />
      break
    case 'DATE':
      control = <input {...common} className="input" type="date" value={text(value)} onChange={(event) => onChange(event.target.value)} />
      break
    case 'NUMBER':
      control = (
        <span className="field-unit">
          <input {...common} className="input" type="text" inputMode="decimal" placeholder={spec.example} value={text(value)} onChange={(event) => onChange(event.target.value)} />
          {spec.unit && <span>{spec.unit}</span>}
        </span>
      )
      break
    case 'SELECT':
      control = (
        <select {...common} className="input" value={text(value)} onChange={(event) => onChange(event.target.value)}>
          <option value="">선택 안 함</option>
          {spec.options?.map((option) => (
            <option key={option.code} value={option.code}>
              {option.label}
            </option>
          ))}
        </select>
      )
      break
    case 'URL':
      control = <input {...common} className="input" type="url" placeholder={spec.example} value={text(value)} onChange={(event) => onChange(event.target.value)} />
      break
    default:
      control = <input {...common} className="input" type="text" placeholder={spec.example} value={text(value)} onChange={(event) => onChange(event.target.value)} />
  }

  return (
    <div className="field field--wide">
      <label className="field__label" htmlFor={id}>
        {spec.label}
      </label>
      {control}
      {noteView}
    </div>
  )
}

function RangeInput({ label, value, invalid, onChange }: { label: string; value: string; invalid: boolean; onChange: (value: string) => void }) {
  const id = useId()
  return (
    <span className="field-range__part">
      <label className="field__label" htmlFor={id}>
        {label}
      </label>
      <input id={id} className="input" type="date" value={value} aria-invalid={invalid ? true : undefined} onChange={(event) => onChange(event.target.value)} />
    </span>
  )
}
