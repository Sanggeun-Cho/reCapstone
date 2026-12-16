import './Seal.css'

/**
 * 인계점 로고 도장. 서류 끝에 찍는 둥근 인감처럼 '인계점' 세 글자를 두 줄(인계 / 점)로 담는다.
 * 화면에서 유일하게 기울어진 요소다.
 */
export function Seal({ size = 'md' }: { size?: 'sm' | 'md' | 'lg' }) {
  return (
    <span className={`seal seal--${size}`} role="img" aria-label="인계점">
      <span className="seal__row" aria-hidden="true">
        인계
      </span>
      <span className="seal__row" aria-hidden="true">
        점
      </span>
    </span>
  )
}
