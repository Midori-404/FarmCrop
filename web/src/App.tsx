import { useEffect, useState, type ReactNode } from 'react'
import { Navigate, Route, Routes } from 'react-router-dom'
import type { Session } from '@supabase/supabase-js'
import { supabase } from './supabase.ts'
import { t } from './i18n.ts'
import HomePage from './pages/HomePage.tsx'
import AdminPage from './pages/AdminPage.tsx'
import FarmPage from './pages/FarmPage.tsx'
import LoginPage from './pages/LoginPage.tsx'
import LogOutButton from './pages/LogOutButton.tsx'

export default function App() {
  // undefined = still checking for a saved login
  const [session, setSession] = useState<Session | null>()
  useEffect(() => {
    const { data } = supabase.auth.onAuthStateChange((_event, s) => setSession(s))
    return () => data.subscription.unsubscribe()
  }, [])

  /** Each login opens its own page only. The database enforces the same rule on the records. */
  function pageFor(role: 'owner' | 'farm', page: ReactNode) {
    if (session === undefined) return null
    if (session === null) return <LoginPage />
    const mine = session.user.app_metadata.role
    if (mine === role) return page
    if (mine === 'owner') return <Navigate to="/admin" replace />
    if (mine === 'farm') return <Navigate to="/farm" replace />
    return (
      <main className="login">
        <p role="alert">{t('This login is not set up as Owner or Farm yet.')}</p>
        <LogOutButton />
      </main>
    )
  }

  return (
    <Routes>
      <Route path="/" element={<HomePage />} />
      <Route path="/admin/:section?" element={pageFor('owner', <AdminPage />)} />
      <Route path="/farm/:action?" element={pageFor('farm', <FarmPage />)} />
      <Route path="*" element={<HomePage />} />
    </Routes>
  )
}
