import { expect, test, type Browser, type Page } from '@playwright/test'

// FE7-E1: 가입·인증 → 그룹·스페이스 → 문서 작성 → 인계 시작 → 인계자·인수자·관리자 서명 → 완료.
// 인증 메일은 로컬 mailpit API로 읽는다. 계정은 실행마다 새로 만든다.

const MAILPIT = 'http://localhost:8025'
const PASSWORD = 'e2e-Passw0rd!'
const run = Date.now().toString(36)
const assignor = { name: '인계자', email: `assignor-${run}@example.com` }
const receiver = { name: '인수자', email: `receiver-${run}@example.com` }

async function verificationLink(email: string): Promise<string> {
  for (let attempt = 0; attempt < 30; attempt += 1) {
    const list = await fetch(`${MAILPIT}/api/v1/search?query=${encodeURIComponent(`to:${email}`)}`)
    const { messages } = (await list.json()) as { messages?: { ID: string }[] }
    const id = messages?.[0]?.ID
    if (id) {
      const mail = (await (await fetch(`${MAILPIT}/api/v1/message/${id}`)).json()) as { Text?: string; HTML?: string }
      const match = /https?:\/\/[^\s"<>]*verify-email\?token=[^\s"<>]+/.exec(`${mail.Text ?? ''} ${mail.HTML ?? ''}`)
      if (match) return match[0].replace(/&amp;/g, '&')
    }
    await new Promise((resolve) => setTimeout(resolve, 1000))
  }
  throw new Error(`인증 메일을 받지 못했습니다: ${email}`)
}

async function signUpAndVerify(page: Page, user: { name: string; email: string }) {
  await page.goto('/signup')
  await page.getByLabel('이름').fill(user.name)
  await page.getByLabel('이메일').fill(user.email)
  await page.getByLabel('비밀번호').fill(PASSWORD)
  await page.getByRole('button', { name: '가입' }).click()
  await page.goto(await verificationLink(user.email))
}

async function login(page: Page, user: { email: string }) {
  await page.goto('/login')
  await page.getByLabel('이메일').fill(user.email)
  await page.getByLabel('비밀번호').fill(PASSWORD)
  await page.getByRole('button', { name: '로그인' }).click()
  await expect(page).toHaveURL('/')
}

async function newSession(browser: Browser) {
  const context = await browser.newContext()
  return { context, page: await context.newPage() }
}

async function sign(page: Page) {
  await page.getByRole('button', { name: '서명하기' }).click()
  const dialog = page.getByRole('dialog')
  await dialog.getByLabel('비밀번호').fill(PASSWORD)
  await dialog.getByRole('button', { name: '서명', exact: true }).click()
  await expect(dialog).toBeHidden()
}

test('가입부터 인계 서명 완료까지', async ({ browser }) => {
  const a = await newSession(browser)
  const b = await newSession(browser)

  // 가입·인증·로그인
  await signUpAndVerify(a.page, assignor)
  await signUpAndVerify(b.page, receiver)
  await login(a.page, assignor)
  await login(b.page, receiver)

  // 그룹 만들기(인계자가 OWNER) → 인수자 초대·수락
  await a.page.goto('/groups')
  await a.page.getByRole('button', { name: '그룹 만들기' }).click()
  await a.page.getByLabel('그룹 이름').fill(`E2E 그룹 ${run}`)
  await a.page.getByRole('dialog').getByRole('button', { name: '만들기' }).click()
  await a.page.getByRole('link', { name: new RegExp(`E2E 그룹 ${run}`) }).click()
  await a.page.getByRole('link', { name: '초대' }).click()
  await a.page.getByLabel('초대할 이메일').fill(receiver.email)
  await a.page.getByRole('button', { name: '초대' }).last().click()
  await b.page.goto('/invitations')
  await b.page.getByRole('button', { name: new RegExp(`E2E 그룹 ${run} 초대 수락`) }).click()

  // 스페이스 만들기, 인계자를 담당자로 지정
  await a.page.getByRole('link', { name: '스페이스' }).click()
  await a.page.getByRole('button', { name: '스페이스 만들기' }).click()
  await a.page.getByLabel('스페이스 이름').fill('E2E 스페이스')
  await a.page.getByRole('dialog').getByRole('button', { name: '만들기' }).click()
  await a.page.getByRole('link', { name: 'E2E 스페이스' }).click()
  const spaceUrl = a.page.url()
  await a.page.getByRole('link', { name: '담당자' }).click()
  await a.page.getByLabel('담당자').selectOption({ label: assignor.name })
  await a.page.getByRole('button', { name: '지정' }).click()
  await expect(a.page.getByText(assignor.name, { exact: true }).first()).toBeVisible()

  // 인수인계서 작성(필수 항목만) 후 저장
  await a.page.getByRole('link', { name: '문서' }).click()
  await a.page.getByRole('button', { name: '빈 문서로 시작' }).click()
  await a.page.getByLabel('문서 제목').fill('E2E 인수인계서')
  await a.page.getByLabel('이 자리가 하는 일').fill('E2E 확인용 업무입니다.')
  await a.page.getByLabel('주요 책임').fill('종단 테스트 실행')
  await a.page.getByLabel('인수 후 첫 주에 꼭 할 일').fill('결과 확인')
  await a.page.getByRole('button', { name: '저장', exact: true }).click()
  await expect(a.page.getByText('저장했어요')).toBeVisible()

  // 인계 시작
  await a.page.getByRole('link', { name: '인계 기록' }).click()
  await a.page.getByRole('link', { name: '인계 시작' }).click()
  await a.page.getByLabel('인수자 이메일').fill(receiver.email)
  await a.page.getByRole('button', { name: '인계 시작' }).click()
  await a.page.getByRole('dialog').getByRole('button', { name: '시작', exact: true }).click()
  await expect(a.page.getByRole('heading', { name: '인계 상세' })).toBeVisible()
  const handoverUrl = a.page.url()

  // 인계자 → 인수자 → 관리자(인계자가 OWNER를 겸한다) 서명
  await sign(a.page)
  await b.page.goto(handoverUrl)
  await sign(b.page)
  await a.page.reload()
  await sign(a.page)

  // 완료: 서명 3건이 모두 찍히고, 인수자가 새 담당자가 된다
  await a.page.reload()
  await expect(a.page.getByText('완료', { exact: true }).first()).toBeVisible()
  await expect(a.page.getByRole('table', { name: '서명 현황' }).getByRole('row')).toHaveCount(4)
  await expect(a.page.getByRole('table', { name: '서명 현황' }).getByText('대기')).toHaveCount(0)
  await b.page.goto(`${spaceUrl}/assignee`)
  await expect(b.page.getByText(receiver.name, { exact: true }).first()).toBeVisible()
  await expect(b.page.getByRole('cell', { name: '인계 완료' })).toBeVisible()

  await a.context.close()
  await b.context.close()
})
