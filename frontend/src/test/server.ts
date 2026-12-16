import { setupServer } from 'msw/node'

// 테스트마다 server.use(...)로 필요한 응답만 붙인다. 등록하지 않은 요청은 실패로 처리한다.
export const server = setupServer()
