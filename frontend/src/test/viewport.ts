// jsdom에는 matchMedia가 없다. 화면 폭을 정해 두고 max-width·min-width 조건만 계산하는 대역을 붙인다.
const PC_WIDTH = 1280

export function setViewportWidth(width: number) {
  window.matchMedia = (query: string) => ({
    matches: evaluate(query, width),
    media: query,
    onchange: null,
    addEventListener: () => {},
    removeEventListener: () => {},
    addListener: () => {},
    removeListener: () => {},
    dispatchEvent: () => false,
  })
}

export function resetViewport() {
  setViewportWidth(PC_WIDTH)
}

function evaluate(query: string, width: number): boolean {
  const max = /max-width:\s*([\d.]+)px/.exec(query)
  const min = /min-width:\s*([\d.]+)px/.exec(query)
  if (max && width > Number(max[1])) return false
  if (min && width < Number(min[1])) return false
  return Boolean(max || min)
}

resetViewport()
