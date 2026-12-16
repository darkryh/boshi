const el = id => document.getElementById(id)
const button = el('send')
const statusLine = el('result')
let proof = ''
let lastAddress, key, widget
let blocked = false
const local = ['localhost', '127.0.0.1'].includes(location.hostname)

function resetBudget() {
  blocked = false
  el('count').textContent = '2 per day'
  document.querySelectorAll('i').forEach(bar => bar.classList.remove('used'))
  button.textContent = 'Send test email →'
  if (widget !== undefined) turnstile.reset(widget)
  else button.disabled = false
  statusLine.textContent = 'The new UTC day has started.'
}

function configure() {
  const sitekey = document.querySelector('meta[name="sitekey"]').content
  if (sitekey === 'local' && local) {
    button.disabled = false
    statusLine.textContent = 'Local test sink only.'
    return
  }
  const script = document.createElement('script')
  script.src = 'https://challenges.cloudflare.com/turnstile/v0/api.js?render=explicit'
  script.onerror = () => { statusLine.textContent = 'Verification unavailable. Reload to retry.' }
  script.onload = () => {
    widget = turnstile.render('#challenge', {
      sitekey, action: 'send', size: 'flexible',
      callback(token) { proof = token; button.disabled = blocked },
      'expired-callback'() { proof = ''; button.disabled = true }
    })
  }
  document.head.append(script)
}

document.querySelector('form').onsubmit = async event => {
  event.preventDefault()
  if (blocked || button.disabled) return
  const recipient = el('addr').value.trim()
  if (recipient !== lastAddress || !key) key = crypto.randomUUID()
  lastAddress = recipient
  button.disabled = true
  statusLine.textContent = 'Submitting…'
  try {
    const response = await fetch('/v1/demo/send', {
      method: 'POST', credentials: 'omit', redirect: 'error',
      headers: {'Content-Type':'application/json', 'Idempotency-Key':key},
      body: JSON.stringify({recipient, proof}), signal: AbortSignal.timeout(12000)
    })
    if (response.status === 202 || response.status === 429) {
      const retry = Number(response.headers.get('Retry-After'))
      if (response.status === 429 && !retry && !local) {
        statusLine.textContent = 'Too many attempts. Wait a minute and retry.'
        return
      }
      const receipt = response.status === 202 ? await response.json() : null
      const remaining = receipt?.remaining ?? 0
      key = null
      blocked = remaining === 0
      el('count').textContent = remaining + ' left'
      document.querySelectorAll('i').forEach((bar,i) => bar.classList.toggle('used', i >= remaining))
      statusLine.textContent = response.status === 202
        ? (local && widget === undefined ? 'Queued in the local sink. No external delivery.' : 'Queued. Check your inbox and spam folder. Delivery may take a few minutes.')
        : 'Daily limit reached. Try again after 00:00 UTC.'
      if (blocked) {
        button.textContent = 'Daily limit reached'
        const now = Date.now()
        const midnight = (Math.floor(now / 86400000) + 1) * 86400000
        const reset = receipt?.resetAt * 1000 || (retry ? now + retry * 1000 : midnight)
        setTimeout(resetBudget, Math.max(1000, reset - now + 1000))
      }
    } else {
      statusLine.textContent = response.status === 400 ? 'Check the recipient address.' : 'Unable to submit. Please try again later.'
    }
  } catch {
    statusLine.textContent = 'Could not confirm submission. Retry here with the same address.'
  } finally {
    if (widget !== undefined) {
      proof = ''
      if (!blocked) turnstile.reset(widget)
    } else button.disabled = blocked
  }
}
configure()
