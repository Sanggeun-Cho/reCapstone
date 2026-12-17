// 읽기 화면이 쓰는 문서 모양. 작성 중 문서와 고정 문서(스냅샷)를 같은 모양으로 맞춘 것이다.

export interface ViewAttachment {
  itemId?: number
  kind?: 'FILE' | 'FOLDER'
  name?: string
  path?: string
  /** 휴지통에 있는지. 스냅샷에는 휴지통 항목이 빠지므로 값이 없다 */
  trashed?: boolean
}

export interface ViewModule {
  id: string
  type: string
  data: Record<string, unknown>
  attachments: ViewAttachment[]
}

export interface ViewDocument {
  title: string
  modules: ViewModule[]
}

/** 표지에 보이는 문서 상태. 인계 취소·완료는 인계 기록에서 문서를 열 때 쓴다(FE-7). */
export type DocumentState = 'DRAFT' | 'FROZEN' | 'ENDED_WITHOUT_HANDOVER' | 'HANDOVER_CANCELED' | 'HANDOVER_COMPLETED'

export interface DocumentCover {
  group: string
  space: string
  assignor: string
  /** 작성 중 문서와 고정 문서에는 인수자 정보가 없다 */
  receiver?: string
  /** 작성일(ISO 시각). 작성 중이면 마지막 저장, 고정이면 고정 시각 */
  date: string
  state: DocumentState
}
