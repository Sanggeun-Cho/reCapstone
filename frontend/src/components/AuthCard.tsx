import type { ReactNode } from 'react'
import { Seal } from './Seal'
import './AuthCard.css'

/** 앱 틀 없이 가운데 낱장 한 장. 가입·로그인·재설정 같은 인증 화면이 함께 쓴다. */
export function AuthCard({ title, children }: { title: string; children: ReactNode }) {
  return (
    <main className="auth-page">
      <div className="sheet auth-card">
        <Seal size="md" />
        <h1 className="auth-card__title">{title}</h1>
        {children}
      </div>
    </main>
  )
}
