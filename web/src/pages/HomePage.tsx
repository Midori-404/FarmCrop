import { Link } from 'react-router-dom'
import { t } from '../i18n.ts'
import LanguageButton from './LanguageButton.tsx'

export default function HomePage() {
  return (
    <main className="home">
      <header className="brand">
        <img src="./favicon.svg" alt="" width={56} height={56} />
        <h1>FarmCrop</h1>
      </header>
      <p className="muted">{t('Choose how you want to open FarmCrop on this computer.')}</p>
      <nav className="mode-grid">
        <Link to="/admin" className="mode-card admin">
          <span className="mode-icon" aria-hidden>📊</span>
          <span className="mode-title">Admin</span>
          <span className="mode-desc">{t('Owner: workers, reports, approvals, payroll')}</span>
        </Link>
        <Link to="/farm" className="mode-card farm">
          <span className="mode-icon" aria-hidden>🌱</span>
          <span className="mode-title">{t('Farm')}</span>
          <span className="mode-desc">{t('Workers: time in/out, tasks, advances')}</span>
        </Link>
      </nav>
      <LanguageButton />
      <footer className="muted small">Version {__APP_VERSION__}</footer>
    </main>
  )
}
