import type { ReactNode } from 'react'

/** 폼 위쪽에 두는 오류 알림. 스크린 리더가 바로 읽도록 role="alert". */
export function FormAlert({ children }: { children: ReactNode }) {
  return (
    <div className="notice notice--error" role="alert">
      {children}
    </div>
  )
}

/** 성공·안내 메시지. role="status". */
export function FormStatus({ children }: { children: ReactNode }) {
  return (
    <p className="notice notice--ok" role="status">
      {children}
    </p>
  )
}

/** 불러오는 동안 자리를 잡아 두는 막대들. 이름 있는 status로 스크린 리더에도 알린다. */
export function Skeleton({ label, lines = 3 }: { label: string; lines?: number }) {
  return (
    <div className="skeleton" role="status" aria-label={label}>
      {Array.from({ length: lines }, (_, index) => (
        <span key={index} className="skeleton__line" aria-hidden="true" />
      ))}
    </div>
  )
}
