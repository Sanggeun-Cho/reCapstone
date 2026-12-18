interface Props {
  page: number
  totalPages: number
  onChange: (page: number) => void
}

const WINDOW = 2

/** 페이지 번호 이동. 한 쪽뿐이면 보이지 않는다. */
export function Pager({ page, totalPages, onChange }: Props) {
  if (totalPages <= 1) return null
  const first = Math.max(1, page - WINDOW)
  const last = Math.min(totalPages, page + WINDOW)
  const numbers = Array.from({ length: last - first + 1 }, (_, index) => first + index)
  return (
    <nav className="admin-pager" aria-label="페이지">
      <button type="button" className="button button--quiet" disabled={page <= 1} onClick={() => onChange(page - 1)}>
        이전
      </button>
      {numbers.map((number) => (
        <button
          key={number}
          type="button"
          className={number === page ? 'button button--primary' : 'button button--secondary'}
          aria-current={number === page ? 'page' : undefined}
          onClick={() => onChange(number)}
        >
          {number}
        </button>
      ))}
      <button type="button" className="button button--quiet" disabled={page >= totalPages} onClick={() => onChange(page + 1)}>
        다음
      </button>
    </nav>
  )
}
