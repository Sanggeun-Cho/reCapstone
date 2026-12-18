import { useState, type FormEvent } from 'react'
import { Field } from '../../components/Field'

/** 검색어 입력과 검색 버튼. 제출할 때만 onSearch를 부른다. */
export function SearchBar({ value, onSearch }: { value: string; onSearch: (query: string) => void }) {
  const [draft, setDraft] = useState(value)
  function submit(event: FormEvent) {
    event.preventDefault()
    onSearch(draft.trim())
  }
  return (
    <form className="admin-filter" onSubmit={submit}>
      <Field label="검색어" maxLength={100} value={draft} onChange={(event) => setDraft(event.target.value)} />
      <button type="submit" className="button button--secondary">
        검색
      </button>
    </form>
  )
}
