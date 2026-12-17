const assert = require('node:assert/strict')
const { chromium } = require('playwright')

async function exercise(browser, width, expected) {
  const page = await browser.newPage({ viewport: { width, height: 900 } })
  page.setDefaultTimeout(8000)
  const errors = []
  page.on('pageerror', error => errors.push(error))
  await page.goto('http://127.0.0.1:8181/')
  assert(await page.evaluate(() => document.body.scrollWidth <= window.innerWidth))
  await page.fill('#addr', 'invalid')
  await page.press('#addr', 'Enter')
  assert(await page.locator('#addr').evaluate(input => !input.validity.valid))
  await page.fill('#addr', 'test@example.com')
  const response = page.waitForResponse('**/v1/demo/send')
  await page.press('#addr', 'Enter')
  assert.equal((await response).status(), expected)
  await page.waitForFunction(() => /It worked|today’s limit/.test(document.querySelector('#result').textContent))
  if (width === 390) assert(await page.isDisabled('#send'))
  assert.deepEqual(errors, [])
  await page.close()
}

async function failurePaths(browser) {
  const page = await browser.newPage()
  page.setDefaultTimeout(8000)
  const keys = []
  await page.route('**/v1/demo/send', async route => {
    keys.push(route.request().headers()['idempotency-key'])
    if (keys.length === 1) return route.abort()
    await route.fulfill({ status: 503, body: 'Unavailable' })
  })
  await page.goto('http://127.0.0.1:8181/')
  await page.fill('#addr', 'test@example.com')
  await page.click('#send')
  await page.getByText(/lost the connection/).waitFor()
  await page.click('#send')
  await page.getByText(/couldn’t send/).waitFor()
  assert.ok(keys[0] && keys[0] === keys[1])
  assert(await page.isEnabled('#send'))
  await page.close()
}

async function main() {
  const browser = await chromium.launch({ channel: 'chrome', headless: true })
  try {
    await failurePaths(browser)
    await exercise(browser, 1300, 202)
    await exercise(browser, 390, 202)
    await exercise(browser, 390, 429)
  } finally {
    await browser.close()
  }
}

main().catch(error => {
  console.error(error)
  process.exitCode = 1
})
