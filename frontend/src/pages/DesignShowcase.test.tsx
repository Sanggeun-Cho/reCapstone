import { screen } from '@testing-library/react'
import { describe, expect, it } from 'vitest'
import { routes } from '../app/routes'
import { renderRoutes } from '../test/render'

describe('디자인 쇼케이스', () => {
  it('FE0-14: /_design에 색·글꼴·버튼·입력·카드 섹션이 모두 있다', async () => {
    // 근거: 이슈 #55 범위 "쇼케이스 페이지 /_design(색·글꼴·버튼·입력·카드)". 로그인 없이 볼 수 있다(백엔드 없이 디자인 확인)
    // given / when
    renderRoutes(routes, '/_design')

    // then
    for (const name of ['색', '글꼴', '버튼', '입력', '카드']) {
      expect(await screen.findByRole('heading', { level: 2, name })).toBeInTheDocument()
    }
  })
})
