import '@testing-library/jest-dom/vitest'
import { cleanup, configure, getConfig } from '@testing-library/react'
import { afterAll, afterEach, beforeAll } from 'vitest'
import { installMultipartFetch } from './multipartFetch'
import { server } from './server'
import { resetViewport } from './viewport'

// 전체 화면(앱 틀 포함)을 처음 그리는 테스트는 CPU가 바쁠 때 findBy 기본 1초를 넘긴다. 단정은 그대로 두고 기다리는 시간만 늘린다.
configure({ asyncUtilTimeout: 10_000 })

// findBy·waitFor는 찾는 요소가 이미 있으면 바로 끝나, 그 사이 보낸 요청(DELETE와 뒤따르는 재조회)의 결과를 못 보고 단정으로 넘어갈 수 있다.
// CI처럼 빠른 환경에서만 드러나는 경쟁이다. 단정은 그대로 두고, 대기가 끝난 뒤 진행 중인 요청이 없어질 때까지 조금 더 기다린다.
const inflight = new Set<string>()
const settled = ['request:end', 'response:mocked', 'response:bypass', 'request:unhandled', 'unhandledException'] as const
server.events.on('request:start', ({ requestId }) => inflight.add(requestId))
for (const name of settled) server.events.on(name, (event) => inflight.delete((event as { requestId?: string }).requestId ?? ''))

async function settle() {
  let quiet = 0
  for (let tries = 0; quiet < 3 && tries < 200; tries += 1) {
    await new Promise((resolve) => setTimeout(resolve, 0))
    quiet = inflight.size === 0 ? quiet + 1 : 0
  }
}

const baseWrapper = getConfig().asyncWrapper
configure({
  asyncWrapper: (callback) =>
    baseWrapper(async () => {
      const result = await callback()
      await settle()
      return result
    }),
})

beforeAll(() => {
  server.listen({ onUnhandledFrame: 'error' })
  installMultipartFetch()
})
afterEach(() => {
  cleanup()
  server.resetHandlers()
  resetViewport()
  clearCookies()
})
afterAll(() => server.close())

function clearCookies() {
  for (const pair of document.cookie.split(';')) {
    const name = pair.split('=')[0]?.trim()
    if (name) document.cookie = `${name}=; expires=Thu, 01 Jan 1970 00:00:00 GMT; path=/`
  }
}
