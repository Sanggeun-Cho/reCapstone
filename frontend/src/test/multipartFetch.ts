import { File as NodeFile } from 'node:buffer'

// jsdom 환경의 FormData·File은 Node fetch(undici)가 알아보지 못해, 보낸 파일 이름이 "blob"으로 바뀐다.
// (실제 브라우저에서는 일어나지 않는 테스트 환경의 한계다.) jsdom FormData를 Node FormData로 옮겨 fetch에 넘긴다.
// msw가 fetch를 감싼 뒤(server.listen 뒤)에 불러야, msw가 요청을 만들기 전에 변환된다.
const NodeFormData = (await new Response('a=1', { headers: { 'content-type': 'application/x-www-form-urlencoded' } }).formData()).constructor as typeof FormData

export function installMultipartFetch() {
  const wrapped = globalThis.fetch
  globalThis.fetch = async (input, init) => {
    if (init?.body instanceof FormData) {
      const converted = new NodeFormData()
      for (const [key, value] of init.body.entries()) {
        if (typeof value === 'string') converted.append(key, value)
        else converted.append(key, new NodeFile([new Uint8Array(await value.arrayBuffer())], value.name, { type: value.type }) as unknown as Blob, value.name)
      }
      return wrapped(input, { ...init, body: converted })
    }
    return wrapped(input, init)
  }
}
