/** 브라우저 인쇄 창을 연다. 인쇄 창에서 PDF로 저장할 수 있다. */
export function PrintButton() {
  return (
    <button type="button" className="button button--secondary no-print" onClick={() => window.print()}>
      인쇄/PDF로 저장
    </button>
  )
}
