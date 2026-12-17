import { screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { useState } from 'react'
import { describe, expect, it } from 'vitest'
import type { ViewAttachment } from '../document/types'
import { attachment } from '../test/documentApi'
import { renderRoutes } from '../test/render'
import { file, folder, mockDrive } from '../test/spacesApi'
import { AttachmentPicker } from './AttachmentPicker'

function Harness({ initial }: { initial: ViewAttachment[] }) {
  const [attachments, setAttachments] = useState(initial)
  return <AttachmentPicker spaceId="7" attachments={attachments} onChange={setAttachments} />
}

function show(initial: ViewAttachment[] = []) {
  return renderRoutes([{ path: '*', element: <Harness initial={initial} /> }], '/x')
}

describe('첨부 선택', () => {
  it('FE5-17: 드라이브에서 파일을 고르면 첨부 목록에 보이고, 제거할 수 있다', async () => {
    // 근거: 정책 9.3(첨부), 이슈 #60 FE5-17
    // given
    mockDrive({ '': [folder(10, '자료'), file(11, '계약서.pdf')] })
    const user = userEvent.setup()
    show()

    // when
    await user.click(screen.getByRole('button', { name: '첨부 추가' }))
    const dialog = await screen.findByRole('dialog')
    await user.click(await within(dialog).findByRole('button', { name: '계약서.pdf 선택' }))

    // then: 창이 닫히고 목록에 보인다
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument()
    const list = screen.getByRole('list', { name: '첨부 목록' })
    expect(within(list).getByText('계약서.pdf')).toBeInTheDocument()

    // when
    await user.click(within(list).getByRole('button', { name: '계약서.pdf 제거' }))

    // then
    expect(screen.queryByRole('list', { name: '첨부 목록' })).not.toBeInTheDocument()
  })

  it('FE5-17: 폴더를 열어 안의 파일을 고르면 경로가 함께 기록되고, 폴더 자체도 고를 수 있다', async () => {
    // 근거: 정책 9.3(파일·폴더 첨부), 이슈 #60 화면 설계(파일·폴더를 골라 연결)
    // given
    mockDrive({ '': [folder(10, '자료')], '10': [file(12, '보고서.xlsx')] })
    const user = userEvent.setup()
    show()

    // when: 폴더 안으로 들어가 파일을 고른다
    await user.click(screen.getByRole('button', { name: '첨부 추가' }))
    const dialog = await screen.findByRole('dialog')
    await user.click(await within(dialog).findByRole('button', { name: '자료 열기' }))
    await user.click(await within(dialog).findByRole('button', { name: '보고서.xlsx 선택' }))

    // then
    expect(within(screen.getByRole('list', { name: '첨부 목록' })).getByText('/자료/보고서.xlsx')).toBeInTheDocument()

    // when: 폴더도 고른다
    await user.click(screen.getByRole('button', { name: '첨부 추가' }))
    await user.click(await within(await screen.findByRole('dialog')).findByRole('button', { name: '자료 선택' }))

    // then
    expect(within(screen.getByRole('list', { name: '첨부 목록' })).getAllByRole('listitem')).toHaveLength(2)
  })

  it('FE5-17: 이미 첨부한 항목은 다시 고를 수 없다', async () => {
    // 근거: 정책 9.3(같은 모듈에 같은 항목은 한 번만) (명세에 없는 확인을 더함)
    // given
    mockDrive({ '': [file(11, '계약서.pdf')] })
    const user = userEvent.setup()
    show([attachment(11, '계약서.pdf')])

    // when
    await user.click(screen.getByRole('button', { name: '첨부 추가' }))
    const dialog = await screen.findByRole('dialog')

    // then
    expect(await within(dialog).findByRole('button', { name: '계약서.pdf 선택' })).toBeDisabled()
  })

  it('FE5-18: 휴지통에 있는 첨부는 "누락"으로 표시하고 휴지통 복구 링크를 보인다', () => {
    // 근거: 정책 9.3(휴지통 첨부는 누락), 이슈 #60 FE5-18
    // given / when
    show([attachment(11, '계약서.pdf', { trashed: true }), attachment(12, '보고서.xlsx')])

    // then
    const items = within(screen.getByRole('list', { name: '첨부 목록' })).getAllByRole('listitem')
    expect(within(items[0]!).getByText('누락')).toBeInTheDocument()
    expect(within(items[0]!).getByRole('link', { name: '휴지통에서 복구' })).toHaveAttribute('href', '/spaces/7/trash')
    expect(within(items[1]!).queryByText('누락')).not.toBeInTheDocument()
    expect(within(items[1]!).queryByRole('link', { name: '휴지통에서 복구' })).not.toBeInTheDocument()
  })

  it('FE5-18: 누락 첨부도 제거할 수 있다', async () => {
    // 근거: 정책 9.3 (명세에 없는 확인을 더함)
    // given
    const user = userEvent.setup()
    show([attachment(11, '계약서.pdf', { trashed: true })])

    // when
    await user.click(screen.getByRole('button', { name: '계약서.pdf 제거' }))

    // then
    expect(screen.queryByText('계약서.pdf')).not.toBeInTheDocument()
  })
})
