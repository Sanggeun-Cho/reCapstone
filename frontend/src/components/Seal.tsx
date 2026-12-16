import './Seal.css'

const LETTERS = ['인', '계', '점'] as const

/**
 * 인계점 로고 도장. 서류 끝에 찍는 둥근 인감처럼 '인계점' 세 글자를 한 줄로 담는다.
 * 화면에서 유일하게 기울어진 요소다.
 * 글자는 한 줄 안에서 글자마다 span으로 둔다. 도장은 role="img"와 aria-label로 이름을 갖고,
 * 옆에 붙는 글자 로고 '인계점'과 텍스트가 겹쳐 찾히지 않게 하기 위해서다.
 */
export function Seal({ size = 'md' }: { size?: 'sm' | 'md' | 'lg' }) {
  return (
    <span className={`seal seal--${size}`} role="img" aria-label="인계점">
      <span className="seal__text" aria-hidden="true">
        {LETTERS.map((letter) => (
          <span key={letter}>{letter}</span>
        ))}
      </span>
    </span>
  )
}
