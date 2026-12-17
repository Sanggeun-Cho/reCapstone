import { useRef } from 'react'

/** 파일 올리기 버튼. 고른 파일은 onFiles로 넘기고, 올리는 일은 호출한 쪽이 한다(끌어다 놓기와 같은 길을 쓰려고). */
export function UploadButton({ disabled, busy, onFiles }: { disabled: boolean; busy: boolean; onFiles: (files: File[]) => void }) {
  const input = useRef<HTMLInputElement>(null)
  return (
    <>
      <button type="button" className="button button--primary" disabled={disabled || busy} onClick={() => input.current?.click()}>
        {busy ? '올리는 중…' : '파일 올리기'}
      </button>
      <input
        ref={input}
        type="file"
        multiple
        className="visually-hidden"
        aria-label="업로드할 파일"
        tabIndex={-1}
        disabled={disabled || busy}
        onChange={(event) => {
          const files = Array.from(event.target.files ?? [])
          event.target.value = ''
          if (files.length > 0) onFiles(files)
        }}
      />
    </>
  )
}
