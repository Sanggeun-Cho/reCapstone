import { useSyncExternalStore } from 'react'

// 화면 설계: 폭 768px 미만을 모바일로 본다. 767.98px로 써서 소수 픽셀 폭에서도 768px부터 PC가 된다.
export const MOBILE_QUERY = '(max-width: 767.98px)'

export function useMediaQuery(query: string): boolean {
  return useSyncExternalStore(
    (onChange) => {
      const list = window.matchMedia(query)
      list.addEventListener('change', onChange)
      return () => list.removeEventListener('change', onChange)
    },
    () => window.matchMedia(query).matches,
    () => false,
  )
}

export function useIsMobile(): boolean {
  return useMediaQuery(MOBILE_QUERY)
}
