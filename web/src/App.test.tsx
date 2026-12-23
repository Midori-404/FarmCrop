import { beforeEach, describe, expect, it, vi } from 'vitest'
import { render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter } from 'react-router-dom'
import App from './App.tsx'
import { ADMIN_SECTIONS } from './pages/AdminPage.tsx'
import { FARM_ACTIONS } from './pages/FarmPage.tsx'

// Stand-in for Supabase: two known logins, and one that nobody gave a role.
const auth = vi.hoisted(() => {
  type S = { user: { app_metadata: { role?: string } } } | null
  let tell: (event: string, s: S) => void = () => {}
  const roles: Record<string, string | undefined> = { 'owner@x.ph': 'owner', 'farm@x.ph': 'farm', 'other@x.ph': undefined }
  return {
    saved: null as S,
    onAuthStateChange(cb: typeof tell) {
      tell = cb
      cb('INITIAL_SESSION', auth.saved)
      return { data: { subscription: { unsubscribe() {} } } }
    },
    async signInWithPassword({ email, password }: { email: string; password: string }) {
      if (!(email in roles) || password !== 'right') {
        return { error: { code: 'invalid_credentials', message: 'Invalid login credentials' } }
      }
      tell('SIGNED_IN', { user: { app_metadata: { role: roles[email] } } })
      return { error: null }
    },
    async signOut() {
      tell('SIGNED_OUT', null)
    },
  }
})
// Pages find an empty database here; src/test/pages.test.tsx tests them with real data.
const empty = vi.hoisted(() => {
  const query: object = new Proxy({}, { get: (_, key) => key === 'then' ? (done: (r: object) => void) => done({ data: [], error: null }) : () => query })
  return { from: () => query, rpc: () => query }
})
vi.mock('./supabase.ts', () => ({ supabase: { auth, ...empty } }))

beforeEach(() => {
  auth.saved = null
})

function renderAt(path: string, role?: string) {
  if (role) auth.saved = { user: { app_metadata: { role } } }
  return render(
    <MemoryRouter initialEntries={[path]}>
      <App />
    </MemoryRouter>,
  )
}

async function logIn(email: string, password = 'right') {
  await userEvent.type(screen.getByLabelText('Email'), email)
  await userEvent.type(screen.getByLabelText('Password'), password)
  await userEvent.click(screen.getByRole('button', { name: 'Log in' }))
}

const pageTitle = () => screen.getByRole('heading', { level: 1 }).textContent

describe('FarmCrop website', () => {
  it('home page offers Admin and Farm', () => {
    renderAt('/')
    expect(screen.getByRole('link', { name: /admin/i })).toBeInTheDocument()
    expect(screen.getByRole('link', { name: /farm/i })).toBeInTheDocument()
  })

  it('owner opens the admin page with every section', async () => {
    renderAt('/', 'owner')
    await userEvent.click(screen.getByRole('link', { name: /admin/i }))
    expect(pageTitle()).toBe('Daily report')
    for (const s of ADMIN_SECTIONS) {
      expect(screen.getByRole('link', { name: s.name })).toBeInTheDocument()
    }
  })

  it('farm opens the farm page with big buttons', async () => {
    renderAt('/', 'farm')
    await userEvent.click(screen.getByRole('link', { name: /farm/i }))
    expect(pageTitle()).toBe('Farm')
    for (const a of FARM_ACTIONS) {
      expect(screen.getByRole('link', { name: new RegExp(a.name) })).toBeInTheDocument()
    }
  })

  it('unknown address falls back to the home page', () => {
    renderAt('/does-not-exist')
    expect(screen.getByRole('link', { name: /admin/i })).toBeInTheDocument()
  })
})

describe('login', () => {
  it.each(['/admin', '/farm'])('%s asks a logged-out visitor to log in', (path) => {
    renderAt(path)
    expect(pageTitle()).toBe('Log in')
  })

  it.each(['/admin', '/farm'])('from %s, each login lands on its own page', async (path) => {
    const { unmount } = renderAt(path)
    await logIn('owner@x.ph')
    expect(pageTitle()).toBe('Daily report')
    unmount()
    renderAt(path)
    await logIn('farm@x.ph')
    expect(pageTitle()).toBe('Farm')
  })

  it('wrong password is refused', async () => {
    renderAt('/admin')
    await logIn('owner@x.ph', 'wrong')
    expect(screen.getByRole('alert')).toHaveTextContent('Wrong email or password.')
    expect(pageTitle()).toBe('Log in')
  })

  it('a login without a role opens neither page', async () => {
    renderAt('/admin')
    await logIn('other@x.ph')
    expect(screen.getByRole('alert')).toHaveTextContent('not set up')
  })

  it('logging out returns to the login page', async () => {
    renderAt('/admin', 'owner')
    await userEvent.click(screen.getByRole('button', { name: 'Log out' }))
    expect(pageTitle()).toBe('Log in')
  })
})
