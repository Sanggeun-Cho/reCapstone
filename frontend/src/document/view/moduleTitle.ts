import type { ModuleSpec } from '../api'
import type { ViewModule } from '../types'
import { formatValue } from './formatValue'

/** 절 제목: 제목 항목의 값. 값이 없으면 모듈 종류 이름. */
export function moduleTitle(module: ViewModule, spec?: ModuleSpec): string {
  const titleField = spec?.fields?.find((field) => field.title)
  const text = titleField ? formatValue(titleField, module.data[titleField.key ?? '']) : null
  return text ?? spec?.label ?? module.type
}
