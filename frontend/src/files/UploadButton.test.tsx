import { fireEvent, screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { http, HttpResponse } from 'msw'
import { describe, expect, it } from 'vitest'
import { routes } from '../app/routes'
import { problem } from '../test/api'
import { renderRoutes } from '../test/render'
import { server } from '../test/server'
import { FILES_URL, SPACE_ID, file, mockDrive, mockSpace } from '../test/spacesApi'

const PATH = `/spaces/${SPACE_ID}/files`

function setup(initialPath = PATH) {
  mockSpace({ role: 'ASSIGNEE' })
  const drive = mockDrive({ '': [file(20, '계약서.pdf')], '12': [] })
  renderRoutes(routes, initialPath)
  return drive
}

/** multipart 요청에서 files 파트의 이름과 쿼리를 읽어 둔다. */
function captureUpload(drive: ReturnType<typeof mockDrive>, folderKey: string, result: object = {}) {
  const seen: { names: string[]; contentType: string | null; search: string }[] = []
  server.use(
    http.post(FILES_URL, async ({ request }) => {
      const form = await request.formData()
      const files = form.getAll('files') as File[]
      seen.push({ names: files.map((item) => item.name), contentType: request.headers.get('content-type'), search: new URL(request.url).search })
      for (const [index, item] of files.entries()) drive.add(folderKey, file(40 + index, item.name))
      return HttpResponse.json(
        { created: files.map((item, index) => ({ id: 40 + index, name: item.name, replaced: false })), skipped: [], failed: [], ...result },
        { status: 201 },
      )
    }),
  )
  return seen
}

describe('파일 올리기', () => {
  it('FE4-12: 파일을 고르면 files 파트로 multipart 전송하고 목록을 새로 불러온다', async () => {
    // 근거: 정책 8.2, 이슈 #59 FE4-12
    // given
    const drive = setup()
    const seen = captureUpload(drive, '')
    const user = userEvent.setup()

    // when
    const input = await screen.findByLabelText('업로드할 파일')
    await user.upload(input, [new File(['a'], '메모.txt', { type: 'text/plain' }), new File(['b'], '표.xlsx')])

    // then
    expect(await screen.findByText('메모.txt')).toBeInTheDocument()
    expect(screen.getByText('표.xlsx')).toBeInTheDocument()
    expect(seen).toHaveLength(1)
    expect(seen[0]?.names).toEqual(['메모.txt', '표.xlsx'])
    expect(seen[0]?.contentType).toMatch(/^multipart\/form-data; boundary=/)
    expect(seen[0]?.search).toBe('')
  })

  it('FE4-12: 폴더 안에서 올리면 folderId 쿼리를 함께 보낸다', async () => {
    // 근거: 정책 8.2, 이슈 #59 FE4-12(확인 필요: 업로드 대상 폴더는 folderId 쿼리)
    // given
    const drive = setup(`${PATH}?folder=12`)
    const seen = captureUpload(drive, '12')
    const user = userEvent.setup()

    // when
    await user.upload(await screen.findByLabelText('업로드할 파일'), new File(['a'], '안쪽.txt'))

    // then
    expect(await screen.findByText('안쪽.txt')).toBeInTheDocument()
    expect(seen[0]?.search).toBe('?folderId=12')
  })

  it('FE4-12: 끌어다 놓아도 같은 방식으로 올린다', async () => {
    // 근거: 이슈 #59 화면 설계(드래그 앤 드롭), 정책 8.2
    // given
    const drive = setup()
    const seen = captureUpload(drive, '')

    // when
    const zone = await screen.findByRole('group', { name: '파일 놓는 곳' })
    fireEvent.drop(zone, { dataTransfer: { files: [new File(['a'], '끌어온.txt')] } })

    // then
    expect(await screen.findByText('끌어온.txt')).toBeInTheDocument()
    expect(seen[0]?.names).toEqual(['끌어온.txt'])
  })

  it('FE4-12: 일부만 실패하면 실패한 파일 이름과 이유를 알려 준다', async () => {
    // 근거: 정책 8.2(일부 실패는 성공한 파일만 저장), 이슈 #59 FE4-12
    // given
    const drive = setup()
    captureUpload(drive, '', { failed: [{ name: '큰파일.zip', code: 'FILE_TOO_LARGE' }], skipped: ['빈파일.txt'] })
    const user = userEvent.setup()

    // when
    await user.upload(await screen.findByLabelText('업로드할 파일'), [new File(['a'], '정상.txt'), new File(['b'], '큰파일.zip')])

    // then
    const alert = await screen.findByRole('alert')
    expect(alert).toHaveTextContent('큰파일.zip')
    expect(alert).toHaveTextContent('파일은 1개당 200MB')
    expect(alert).toHaveTextContent('빈파일.txt')
  })

  it.each([
    ['413 FILE_TOO_LARGE', 413, 'FILE_TOO_LARGE', '파일은 1개당 200MB, 한 번에 모두 합해 500MB까지 올릴 수 있습니다.'],
    ['409 TOO_MANY_FILES', 409, 'TOO_MANY_FILES', '한 번에 20개까지 올릴 수 있습니다.'],
    ['503 STORAGE_UNAVAILABLE', 503, 'STORAGE_UNAVAILABLE', '파일 저장소를 쓸 수 없습니다. 잠시 뒤 다시 시도하세요.'],
  ])('FE4-13: %s이면 각 오류 문구를 보여 준다', async (_label, status, code, message) => {
    // 근거: 정책 8.2, 8.4, 이슈 #59 FE4-13
    // given
    setup()
    server.use(http.post(FILES_URL, () => problem(status, code, '업로드 오류')))
    const user = userEvent.setup()

    // when
    await user.upload(await screen.findByLabelText('업로드할 파일'), new File(['a'], '메모.txt'))

    // then
    const alert = await screen.findByRole('alert')
    expect(within(alert).getByText(message)).toBeInTheDocument()
  })
})
