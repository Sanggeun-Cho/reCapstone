import '@testing-library/jest-dom/vitest'
import { cleanup, configure } from '@testing-library/react'
import { afterAll, afterEach, beforeAll } from 'vitest'
import { installMultipartFetch } from './multipartFetch'
import { server } from './server'
import { resetViewport } from './viewport'

// 전체 화면(앱 틀 포함)을 처음 그리는 테스트는 CPU가 바쁠 때 findBy 기본 1초를 넘긴다. 단정은 그대로 두고 기다리는 시간만 늘린다.
configure({ asyncUtilTimeout: 5000 })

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
