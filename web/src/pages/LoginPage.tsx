import { useState, type FormEvent } from 'react'
import { Link } from 'react-router-dom'
import { supabase } from '../supabase.ts'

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
      setError(error.code === 'invalid_credentials' ? 'Wrong email or password.' : `Could not log in: ${error.message}`)
    }
  }

  return (
    <main className="login">
      <Link to="/" className="back">← FarmCrop</Link>
      <h1>Log in</h1>
      <form onSubmit={logIn}>
        <label>
          Email
          <input name="email" type="email" autoComplete="username" required />
        </label>
        <label>
          Password
          <input name="password" type="password" autoComplete="current-password" required />
        </label>
        {error && <p role="alert" className="error">{error}</p>}
        <button className="primary" disabled={busy}>{busy ? 'Logging in…' : 'Log in'}</button>
      </form>
    </main>
  )
}
