const KST_PARTS = new Intl.DateTimeFormat('en-CA', {
  timeZone: 'Asia/Seoul',
  year: 'numeric',
  month: '2-digit',
  day: '2-digit',
  hour: '2-digit',
  minute: '2-digit',
  hourCycle: 'h23',
})

/** ISO 시각을 한국 시간 "2026-12-17 14:30" 꼴로 바꾼다. 읽을 수 없는 값이면 원문을 그대로 돌려준다. */
export function formatKst(iso: string): string {
  const date = new Date(iso)
  if (Number.isNaN(date.getTime())) return iso
  const parts = Object.fromEntries(KST_PARTS.formatToParts(date).map((part) => [part.type, part.value]))
  return `${parts.year}-${parts.month}-${parts.day} ${parts.hour}:${parts.minute}`
}

/** ISO 시각의 한국 날짜만 "2026-12-17" 꼴로. */
export function formatKstDate(iso: string): string {
  const text = formatKst(iso)
  return text === iso ? iso : text.slice(0, 10)
}

/** 사람 이름을 화면에 보일 꼴로. 탈퇴한 사용자는 "홍길동 (탈퇴)"로 보인다(정책 7.8 제3항). */
export function displayName(name: string | null | undefined, withdrawn = false): string {
  const base = name ?? ''
  if (!withdrawn) return base
  return base ? `${base} (탈퇴)` : '(탈퇴)'
}

/** 바이트 수를 "2KB", "1.5MB" 꼴로. 값이 없으면 빈 문자열. */
export function formatBytes(size: number | null | undefined): string {
  if (size == null) return ''
  if (size < 1024) return `${size}B`
  const units = ['KB', 'MB', 'GB']
  let value = size / 1024
  let index = 0
  while (value >= 1024 && index < units.length - 1) {
    value /= 1024
    index += 1
  }
  return `${Number(value.toFixed(1))}${units[index]}`
}
