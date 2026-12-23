import { NavLink, Link, Navigate, useParams } from 'react-router-dom'
import { t } from '../i18n.ts'
import LogOutButton from './LogOutButton.tsx'
import LanguageButton from './LanguageButton.tsx'
import Report from './admin/Report.tsx'
import Approvals from './admin/Approvals.tsx'
import Workers from './admin/Workers.tsx'
import Tasks from './admin/Tasks.tsx'
import Advances from './admin/Advances.tsx'
import PayrollPage from './admin/PayrollPage.tsx'
import History from './admin/History.tsx'
import Spots from './admin/Spots.tsx'
import SettingsPage from './admin/SettingsPage.tsx'

export const ADMIN_SECTIONS = [
  { slug: 'report', name: 'Daily report', page: Report },
  { slug: 'approvals', name: 'Approvals', page: Approvals },
  { slug: 'workers', name: 'Workers', page: Workers },
  { slug: 'tasks', name: 'Tasks', page: Tasks },
  { slug: 'advances', name: 'Cash advances', page: Advances },
  { slug: 'payroll', name: 'Payroll & payslips', page: PayrollPage },
  { slug: 'history', name: 'History & Excel', page: History },
  { slug: 'spots', name: 'Farm spots', page: Spots },
  { slug: 'settings', name: 'Settings', page: SettingsPage },
] as const

export default function AdminPage() {
  const { section } = useParams()
  const Page = ADMIN_SECTIONS.find((s) => s.slug === section)?.page
  if (!Page) return <Navigate to="/admin/report" replace />
  return (
    <div className="layout">
      <aside className="sidebar no-print">
        <Link to="/" className="sidebar-brand">← FarmCrop</Link>
        <h2>Admin</h2>
        <nav>
          {ADMIN_SECTIONS.map((s) => <NavLink key={s.slug} to={`/admin/${s.slug}`}>{t(s.name)}</NavLink>)}
        </nav>
        <LanguageButton />
        <LogOutButton />
      </aside>
      <main className="content"><Page /></main>
    </div>
  )
}
