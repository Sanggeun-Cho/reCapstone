import { render, screen, within } from '@testing-library/react'
import { describe, expect, it } from 'vitest'
import { knowledge } from '../test/chatApi'
import { KnowledgePanel } from './KnowledgePanel'

describe('자료 반영 상태 패널', () => {
  it('FE8-12: 파일 수 집계를 보인다', () => {
    // 근거: 이슈 #63 FE8-12, 정책 6.2 제2항
    // given
    const data = knowledge({ files: { done: 5, pending: 2, failed: 1, unsupported: 1 } })

    // when
    render(<KnowledgePanel knowledge={data} />)

    // then
    const panel = screen.getByRole('group', { name: /자료 반영 상태/ })
    expect(panel).toHaveTextContent('완료 5')
    expect(panel).toHaveTextContent('대기 2')
    expect(panel).toHaveTextContent('실패 1')
    expect(panel).toHaveTextContent('지원 안 함 1')
  })

  it('FE8-12: 문제 종류마다 문구를 달리 보이고 해당 파일 이름·경로를 함께 보인다', () => {
    // 근거: 이슈 #63 FE8-12, ChatProblemRes(errorCode로 분기)
    // given
    const data = knowledge({
      files: { done: 1, pending: 0, failed: 4, unsupported: 1 },
      problems: [
        { itemId: 1, name: '표.hwp', path: '/표.hwp', status: 'UNSUPPORTED', message: '챗봇이 읽을 수 없는 형식입니다.' },
        { itemId: 2, name: '손상.pdf', path: '/a/손상.pdf', status: 'FAILED', errorCode: 'TEXT_EXTRACTION_FAILED', message: '글자를 읽지 못했습니다.' },
        { itemId: 3, name: '저장소.pdf', path: '/저장소.pdf', status: 'FAILED', errorCode: 'STORAGE_READ_FAILED', message: '파일을 불러오지 못했습니다.' },
        { itemId: 4, name: '스캔.pdf', path: '/스캔.pdf', status: 'FAILED', errorCode: 'EMPTY_TEXT', message: '글자가 없는 파일입니다.' },
        { itemId: 5, name: '반영.pdf', path: '/반영.pdf', status: 'FAILED', errorCode: 'EMBEDDING_FAILED', message: '반영하지 못했습니다.' },
      ],
    })

    // when
    render(<KnowledgePanel knowledge={data} />)

    // then: 행마다 파일과 그 종류의 문구가 짝으로 보인다
    const rows = screen.getAllByRole('listitem')
    expect(rows).toHaveLength(5)
    const pairs: [string, string, string][] = [
      ['표.hwp', '/표.hwp', '읽을 수 없는 형식'],
      ['손상.pdf', '/a/손상.pdf', '글자를 읽지 못했습니다'],
      ['저장소.pdf', '/저장소.pdf', '파일을 불러오지 못했습니다'],
      ['스캔.pdf', '/스캔.pdf', '글자가 없는 파일'],
      ['반영.pdf', '/반영.pdf', '반영하지 못했습니다'],
    ]
    pairs.forEach(([name, path, message], index) => {
      const row = within(rows[index]!)
      expect(row.getByText(name)).toBeInTheDocument()
      expect(row.getByText(path)).toBeInTheDocument()
      expect(rows[index]).toHaveTextContent(message)
    })
  })

  it('FE8-12: 문제가 없으면 문제 목록을 그리지 않는다', () => {
    // 근거: 이슈 #63 FE8-12
    // given / when
    render(<KnowledgePanel knowledge={knowledge()} />)

    // then
    expect(screen.queryByRole('list')).not.toBeInTheDocument()
  })
})
