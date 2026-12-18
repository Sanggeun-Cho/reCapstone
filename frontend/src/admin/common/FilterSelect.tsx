interface Props {
  label: string
  value: string
  options: ReadonlyArray<readonly [value: string, text: string]>
  onChange: (value: string) => void
}

/** 라벨 붙은 선택 상자. */
export function FilterSelect({ label, value, options, onChange }: Props) {
  return (
    <label className="admin-select">
      <span className="field__label">{label}</span>
      <select className="input" value={value} onChange={(event) => onChange(event.target.value)}>
        {options.map(([optionValue, text]) => (
          <option key={optionValue} value={optionValue}>
            {text}
          </option>
        ))}
      </select>
    </label>
  )
}
