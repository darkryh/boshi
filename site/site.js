const el = id => document.getElementById(id)
const button = el('send')
const statusLine = el('result')
let proof = ''
let lastAddress, key, widget
let blocked = false
const local = ['localhost', '127.0.0.1'].includes(location.hostname)

function say(message, tone = '') {
  statusLine.textContent = message
  statusLine.className = tone
}

// The envelope leaves, and a fresh one slides in with a stamp already used.
function mailEnvelope() {
  if (matchMedia('(prefers-reduced-motion: reduce)').matches) return
  document.querySelector('form').animate([
    { transform: 'none', easing: 'cubic-bezier(.3,0,.7,0)' },
    { transform: 'translate(-2vw, 10px) rotate(-1.5deg)', offset: .14, easing: 'cubic-bezier(.6,0,.9,.4)' },
    { transform: 'translate(115vw, -24vh) rotate(9deg)', opacity: 1, offset: .5, easing: 'steps(1)' },
    { transform: 'translate(0, 60px)', opacity: 0, offset: .52, easing: 'cubic-bezier(.16,1,.3,1)' },
    { transform: 'none', opacity: 1 }
  ], { duration: 1500 })
}

function resetBudget() {
  blocked = false
  el('count').textContent = '2 per day'
  document.querySelectorAll('i').forEach(bar => bar.classList.remove('used'))
  button.textContent = 'Send test email'
  if (widget !== undefined) turnstile.reset(widget)
  else button.disabled = false
  say('You can send test emails again.')
}

function configure() {
  const sitekey = document.querySelector('meta[name="sitekey"]').content
  if (sitekey === 'local' && local) {
    button.disabled = false
    say('Local preview. Emails stay on this computer.')
    return
  }
  const script = document.createElement('script')
  script.src = 'https://challenges.cloudflare.com/turnstile/v0/api.js?render=explicit'
  script.onerror = () => { say('The security check didn’t load. Refresh the page to try again.', 'error') }
  script.onload = () => {
    widget = turnstile.render('#challenge', {
      sitekey, action: 'send', size: window.innerWidth < 360 ? 'compact' : 'flexible', theme: 'light',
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
  say('Sending…')
  try {
    const response = await fetch('/v1/demo/send', {
      method: 'POST', credentials: 'omit', redirect: 'error',
      headers: {'Content-Type':'application/json', 'Idempotency-Key':key},
      body: JSON.stringify({recipient, proof}), signal: AbortSignal.timeout(12000)
    })
    if (response.status === 202 || response.status === 429) {
      const retry = Number(response.headers.get('Retry-After'))
      if (response.status === 429 && !retry && !local) {
        say('That was a bit fast. Wait a minute and try again.', 'error')
        return
      }
      const receipt = response.status === 202 ? await response.json() : null
      const remaining = receipt?.remaining ?? 0
      key = null
      blocked = remaining === 0
      el('count').textContent = remaining + ' left'
      document.querySelectorAll('i').forEach((bar,i) => bar.classList.toggle('used', i >= remaining))
      if (response.status === 202) {
        mailEnvelope()
        say(local && widget === undefined
          ? 'It worked! This email stayed on your computer.'
          : 'On its way! Check your inbox in a few minutes, and your spam folder too.', 'success')
      } else say('You’ve reached today’s limit. Please come back tomorrow.', 'error')
      if (blocked) {
        button.textContent = 'Come back tomorrow'
        const now = Date.now()
        const midnight = (Math.floor(now / 86400000) + 1) * 86400000
        const reset = receipt?.resetAt * 1000 || (retry ? now + retry * 1000 : midnight)
        setTimeout(resetBudget, Math.max(1000, reset - now + 1000))
      }
    } else {
      say(response.status === 400 ? 'Check the email address and try again.' : 'We couldn’t send your email. Please try again later.', 'error')
    }
  } catch {
    say('We lost the connection. Try again with the same address. You won’t get it twice.', 'error')
  } finally {
    if (widget !== undefined) {
      proof = ''
      if (!blocked) turnstile.reset(widget)
    } else button.disabled = blocked
  }
}
configure()
