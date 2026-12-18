import { useQueryClient } from '@tanstack/react-query'
import { api } from '../../api/client'
import { operatorKey } from '../api'
import type { ActionInput } from './ActionModal'

/**
 * 운영 변경 작업 호출. 성공하면 운영자 조회 캐시를 모두 무효화한다.
 * 409(상태가 이미 달라짐)이면 화면이 낡았을 수 있어 새로 불러온 뒤 오류를 그대로 던진다.
 */
export function useOperatorAction() {
  const client = useQueryClient()
  return async function run(method: 'post' | 'put', path: string, input: ActionInput, extra: Record<string, unknown> = {}) {
    try {
      await api[method](`/operator${path}`, { ...extra, ...input })
    } catch (error) {
      if (typeof error === 'object' && error !== null && 'status' in error && error.status === 409) {
        void client.invalidateQueries({ queryKey: operatorKey })
      }
      throw error
    }
    void client.invalidateQueries({ queryKey: operatorKey })
  }
}
