import { useId, type InputHTMLAttributes } from 'react'

interface Props extends Omit<InputHTMLAttributes<HTMLInputElement>, 'id'> {
  label: string
  error?: string | undefined
  hint?: string
}

/** 라벨 + 입력 + 오류. 오류가 있으면 aria-invalid와 aria-describedby로 입력에 묶어 읽는다. */
export function Field({ label, error, hint, className, ...inputProps }: Props) {
  const id = useId()
  const noteId = `${id}-note`
  const note = error ?? hint
  return (
    <div className="field">
      <label className="field__label" htmlFor={id}>
        {label}
      </label>
      <input
        {...inputProps}
        id={id}
        className={className ? `input ${className}` : 'input'}
        aria-invalid={error ? true : undefined}
        aria-describedby={note ? noteId : undefined}
      />
      {note && (
        <p id={noteId} className={error ? 'field__error' : 'field__hint'} aria-live={error ? 'polite' : undefined}>
          {note}
        </p>
      )}
    </div>
  )
}
