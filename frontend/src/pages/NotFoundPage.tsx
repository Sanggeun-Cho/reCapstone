import { Link } from 'react-router'

export function NotFoundPage() {
  return (
    <section className="state">
      <h1 className="page-title">찾는 화면이 없습니다</h1>
      <p>주소를 확인하거나 대시보드에서 다시 시작해 주세요.</p>
      <Link to="/" className="button button--primary">
        대시보드로
      </Link>
    </section>
  )
}
