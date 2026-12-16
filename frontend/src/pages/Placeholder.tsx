import type { ReactNode } from 'react'

/** 이후 FE 이슈가 채울 화면 자리. 제목과 담당 이슈만 보여 준다. */
export function Placeholder({ title, issue, children }: { title: string; issue: string; children?: ReactNode }) {
  return (
    <section>
      <h1 className="page-title">{title}</h1>
      <p className="placeholder-note">이 화면은 {issue}에서 만듭니다.</p>
      {children}
    </section>
  )
}
