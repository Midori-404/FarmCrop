import { useState, type FormEvent } from 'react'
import { Link } from 'react-router-dom'
import { supabase } from '../supabase.ts'
import { t } from '../i18n.ts'

export default function LoginPage() {
  const [error, setError] = useState('')
  const [busy, setBusy] = useState(false)

  async function logIn(e: FormEvent<HTMLFormElement>) {
    e.preventDefault()
    const form = new FormData(e.currentTarget)
    setBusy(true)
    setError('')
    const { error } = await supabase.auth.signInWithPassword({
      email: String(form.get('email')),
      password: String(form.get('password')),
    })
    setBusy(false)
    if (error) {
      setError(error.code === 'invalid_credentials' ? t('Wrong email or password.') : t('Could not log in: {0}', error.message))
    }
  }

  return (
    <main className="login">
      <Link to="/" className="back">← FarmCrop</Link>
      <h1>{t('Log in')}</h1>
      <form onSubmit={logIn}>
        <label>
          {t('Email')}
          <input name="email" type="email" autoComplete="username" required />
        </label>
        <label>
          {t('Password')}
          <input name="password" type="password" autoComplete="current-password" required />
        </label>
        {error && <p role="alert" className="error">{error}</p>}
        <button className="primary" disabled={busy}>{busy ? t('Logging in…') : t('Log in')}</button>
      </form>
    </main>
  )
}
