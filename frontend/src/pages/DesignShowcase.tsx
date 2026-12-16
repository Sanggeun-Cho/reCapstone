import { Link } from 'react-router'
import { ErrorState, LoadingState } from '../components/QueryState'
import { ApiError } from '../api/client'
import './DesignShowcase.css'

const PAPER_COLORS: Swatch[] = [
  { name: '종이', token: '--color-paper', hex: '#F5E6D6', use: '앱 바탕' },
  { name: '깊은 종이', token: '--color-paper-deep', hex: '#EFD9C3', use: '사이드바, 눌린 면' },
  { name: '낱장', token: '--color-sheet', hex: '#FFF8F0', use: '카드, 입력칸' },
  { name: '살구', token: '--color-apricot', hex: '#F2A66A', use: '알림 점, 선택 띠, 포커스 고리' },
  { name: '옅은 살구', token: '--color-apricot-soft', hex: '#FADCC0', use: '메뉴 위에 올렸을 때, 안내 상자' },
  { name: '선', token: '--color-line', hex: '#E2C9B2', use: '구분선' },
  { name: '진한 선', token: '--color-line-strong', hex: '#C9A88C', use: '입력 테두리, 겹친 종이 그림자' },
]

const INK_COLORS: Swatch[] = [
  { name: '잉크', token: '--color-ink', hex: '#3A271C', use: '본문 글자', contrast: '종이 위 11.5:1' },
  { name: '옅은 잉크', token: '--color-ink-soft', hex: '#6A4E3D', use: '보조 글자', contrast: '종이 위 6.2:1' },
  { name: '호두', token: '--color-walnut', hex: '#7B4426', use: '주 버튼, 링크', contrast: '흰 글자 7.8:1' },
  { name: '오류', token: '--color-danger', hex: '#9E3426', use: '오류 글자와 테두리', contrast: '종이 위 5.8:1' },
  { name: '이끼', token: '--color-moss', hex: '#4C6136', use: '완료 표시', contrast: '종이 위 5.6:1' },
]

const TYPE_SCALE = [
  { token: '--text-3xl', size: '40px', sample: '인수인계서', display: true },
  { token: '--text-2xl', size: '28px', sample: '2026 상반기 회계 인계', display: true },
  { token: '--text-xl', size: '23px', sample: '3. 정기 업무', display: true },
  { token: '--text-lg', size: '19px', sample: '월말 정산 절차', display: true },
  { token: '--text-md', size: '16px', sample: '매달 마지막 주 금요일에 영수증을 모아 장부에 옮겨 적습니다.', display: false },
  { token: '--text-sm', size: '14px', sample: '첨부 3개, 마지막 저장 12월 16일', display: false },
  { token: '--text-xs', size: '12px', sample: '서명 기한까지 9일 남았습니다', display: false },
]

/** 디자인 값 쇼케이스 (/_design). 로그인 없이 연다. */
export function DesignShowcase() {
  return (
    <main className="showcase">
      <header className="showcase__header">
        <span className="showcase__seal" aria-hidden="true">
          인
        </span>
        <div>
          <h1 className="showcase__title">인계점 디자인 값</h1>
          <p className="showcase__lead">
            살구빛 종이 위에 호두나무 갈색 잉크로 씁니다. 화면의 모든 색, 글꼴, 조작 요소는 이 페이지의 값에서 시작합니다.
          </p>
        </div>
      </header>

      <section className="showcase__section" aria-labelledby="sc-color">
        <h2 id="sc-color">색</h2>
        <p className="showcase__note">종이 계열은 면에, 잉크 계열은 글자와 선에 씁니다. 글자 대비는 모두 WCAG AA 이상입니다.</p>
        <h3 className="showcase__subhead">종이</h3>
        <SwatchGrid colors={PAPER_COLORS} />
        <h3 className="showcase__subhead">잉크</h3>
        <SwatchGrid colors={INK_COLORS} />
      </section>

      <section className="showcase__section" aria-labelledby="sc-type">
        <h2 id="sc-type">글꼴</h2>
        <div className="showcase__fonts">
          <div className="sheet">
            <p className="showcase__font-name">제목: 고운바탕</p>
            <p className="showcase__font-sample showcase__font-sample--display">넘겨받는 사람이 읽기 쉽게</p>
          </div>
          <div className="sheet">
            <p className="showcase__font-name">본문과 조작 요소: IBM Plex Sans KR</p>
            <p className="showcase__font-sample">담당 업무, 연락처, 남은 일을 빠짐없이 적어 주세요.</p>
          </div>
        </div>
        <ol className="showcase__scale">
          {TYPE_SCALE.map((step) => (
            <li key={step.token} className="showcase__scale-row">
              <span className="showcase__scale-meta">
                {step.size} <code>{step.token}</code>
              </span>
              <span style={{ fontSize: `var(${step.token})` }} className={step.display ? 'showcase__scale-display' : undefined}>
                {step.sample}
              </span>
            </li>
          ))}
        </ol>
      </section>

      <section className="showcase__section" aria-labelledby="sc-button">
        <h2 id="sc-button">버튼</h2>
        <p className="showcase__note">한 화면에 주 버튼은 하나만 둡니다. 버튼 이름은 누르면 일어나는 일을 그대로 적습니다.</p>
        <div className="showcase__row">
          <button type="button" className="button button--primary">
            인계 시작
          </button>
          <button type="button" className="button button--secondary">
            미리보기
          </button>
          <button type="button" className="button button--quiet">
            취소
          </button>
          <button type="button" className="button button--danger">
            스페이스 삭제
          </button>
          <button type="button" className="button button--primary" disabled>
            서명하기
          </button>
        </div>
      </section>

      <section className="showcase__section" aria-labelledby="sc-input">
        <h2 id="sc-input">입력</h2>
        <div className="showcase__inputs">
          <div className="field">
            <label className="field__label" htmlFor="sc-space-name">
              스페이스 이름
            </label>
            <input id="sc-space-name" className="input" placeholder="예: 학생회 회계" aria-describedby="sc-space-name-hint" />
            <span id="sc-space-name-hint" className="field__hint">
              그룹 안에서 겹치지 않게 지어 주세요.
            </span>
          </div>
          <div className="field">
            <label className="field__label" htmlFor="sc-email">
              인수자 이메일
            </label>
            <input id="sc-email" className="input" defaultValue="nextperson@" aria-invalid="true" aria-describedby="sc-email-error" />
            <span id="sc-email-error" className="field__error">
              이메일 형식이 올바르지 않습니다.
            </span>
          </div>
          <div className="field">
            <label className="field__label" htmlFor="sc-memo">
              인계 메모
            </label>
            <textarea id="sc-memo" className="input" defaultValue="거래처 담당자에게 인계 사실을 미리 알려 두었습니다." />
          </div>
        </div>
      </section>

      <section className="showcase__section" aria-labelledby="sc-card">
        <h2 id="sc-card">카드</h2>
        <p className="showcase__note">카드는 책상에 올린 낱장입니다. 그림자는 흐리게 번지지 않고 아래 한 장이 비치듯 어긋납니다.</p>
        <div className="showcase__cards">
          <article className="sheet">
            <h3 className="sheet__title">학생회 회계</h3>
            <p className="showcase__card-meta">인계자 김인계 → 인수자 박수령</p>
            <p>서명 차례: 인수자. 기한까지 9일 남았습니다.</p>
            <Link to="/_design" className="button button--primary showcase__card-action">
              서명하러 가기
            </Link>
          </article>
          <article className="sheet">
            <h3 className="sheet__title">불러오는 중</h3>
            <LoadingState />
          </article>
          <article className="sheet">
            <h3 className="sheet__title">오류</h3>
            <ErrorState error={new ApiError(500, 'INTERNAL_ERROR', undefined, [], null)} onRetry={() => {}} />
          </article>
        </div>
      </section>
    </main>
  )
}

interface Swatch {
  name: string
  token: string
  hex: string
  use: string
  contrast?: string
}

function SwatchGrid({ colors }: { colors: Swatch[] }) {
  return (
    <ul className="showcase__swatches">
      {colors.map((color) => (
        <li key={color.token} className="showcase__swatch">
          <span className="showcase__chip" style={{ background: `var(${color.token})` }} aria-hidden="true" />
          <span className="showcase__swatch-name">{color.name}</span>
          <code className="showcase__swatch-code">
            {color.token} {color.hex}
          </code>
          <span className="showcase__swatch-use">{color.use}</span>
          {color.contrast && <span className="showcase__swatch-use">대비 {color.contrast}</span>}
        </li>
      ))}
    </ul>
  )
}
