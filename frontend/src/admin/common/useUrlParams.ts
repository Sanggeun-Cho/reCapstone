import { useSearchParams } from 'react-router'

/** 목록의 필터·쪽 번호를 주소(?q=&page=)에 둔다. 필터를 바꾸면 1쪽으로 돌아간다. */
export function useUrlParams() {
  const [params, setParams] = useSearchParams()
  const page = Math.max(1, Math.floor(Number(params.get('page'))) || 1)
  return {
    page,
    get: (key: string) => params.get(key) ?? '',
    update(changes: Record<string, string | undefined>) {
      const next = new URLSearchParams(params)
      for (const [key, value] of Object.entries(changes)) {
        if (value) next.set(key, value)
        else next.delete(key)
      }
      if (!('page' in changes)) next.delete('page')
      setParams(next)
    },
  }
}
