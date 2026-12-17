import { http, HttpResponse } from 'msw'
import type { components } from '../api/schema'
import { problem } from './api'
import { server } from './server'

// FE-7(#62) 테스트가 함께 쓰는 목 데이터와 응답 등록 도구.

type Schemas = components['schemas']
export type HandoverDetail = Schemas['HandoverDetailRes']
export type HandoverSummary = Schemas['HandoverSummaryRes']

export const HANDOVER_URL = '*/api/v1/handovers/:handoverId'
export const SIGN_URL = '*/api/v1/handovers/:handoverId/signatures'
export const REJECT_URL = '*/api/v1/handovers/:handoverId/rejections'
export const READINESS_URL = '*/api/v1/spaces/:spaceId/handover-documents/current/readiness'

export const HANDOVER_ID = 5

/** ME(id 1, 조상근)가 인계자, 김인계(2)가 아닌 이인수(3)가 인수자, 박관리(9)가 OWNER인 인계. */
export const ASSIGNOR = { id: 1, name: '조상근', withdrawn: false }
export const RECEIVER = { id: 3, name: '이인수', withdrawn: false }
export const ADMIN = { id: 9, name: '박관리', withdrawn: false }

export function handoverDetail(overrides: Partial<HandoverDetail> = {}): HandoverDetail {
  return {
    id: HANDOVER_ID,
    spaceId: 7,
    status: 'ASSIGNOR_TURN',
    assignor: ASSIGNOR,
    receiver: RECEIVER,
    currentSigner: ASSIGNOR,
    startedAt: '2026-12-10T00:00:00Z',
    expiresAt: '2099-12-24T00:00:00Z',
    signatures: [],
    snapshot: { title: '재무 인수인계서', capturedAt: '2026-12-10T00:00:00Z', modules: [], exclusions: [], schemaVersion: 1 },
    ...overrides,
  }
}

export function summary(id: number, overrides: Partial<HandoverSummary> = {}): HandoverSummary {
  return {
    id,
    status: 'COMPLETED',
    assignor: ASSIGNOR,
    receiver: RECEIVER,
    startedAt: '2026-11-01T00:00:00Z',
    endedAt: '2026-11-03T00:00:00Z',
    ...overrides,
  }
}

/** 인계 상세 GET을 등록한다. 반환한 state.detail을 바꾸면 이후 응답이 바뀐다. */
export function mockHandoverDetail(initial: HandoverDetail = handoverDetail()) {
  const state = { detail: initial, gets: 0 }
  server.use(
    http.get(HANDOVER_URL, () => {
      state.gets += 1
      return HttpResponse.json(state.detail)
    }),
  )
  return state
}

export function mockReadiness(ready: boolean) {
  server.use(http.get(READINESS_URL, () => HttpResponse.json({ ready, blocking: ready ? {} : { documentMissing: true }, warnings: [] })))
}

export { problem }
