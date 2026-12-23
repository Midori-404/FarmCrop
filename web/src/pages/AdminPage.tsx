import { Link } from 'react-router-dom'
import LogOutButton from './LogOutButton.tsx'

/** Owner sections and the phase in which each one is built (see docs/PHASES.md). */
export const ADMIN_SECTIONS = [
  { name: 'Workers', phase: 2 },
  { name: 'Farm spots', phase: 3 },
  { name: 'Daily report', phase: 6 },
  { name: 'Approvals', phase: 7 },
  { name: 'Tasks', phase: 8 },
  { name: 'Cash advances', phase: 10 },
  { name: 'Payroll & payslips', phase: 11 },
  { name: 'History & Excel', phase: 12 },
] as const

export default function AdminPage() {
  return (
    <div className="layout">
      <aside className="sidebar">
        <Link to="/" className="sidebar-brand">← FarmCrop</Link>
        <h2>Admin</h2>
        <ul>
          {ADMIN_SECTIONS.map((s) => (
            <li key={s.name} className="disabled" title={`Coming in phase ${s.phase}`}>
              {s.name}
            </li>
          ))}
        </ul>
      </aside>
      <main className="content">
        <LogOutButton />
        <h1>Admin</h1>
        <p className="muted">Sections open as each phase is finished.</p>
        <div className="card-grid">
          {ADMIN_SECTIONS.map((s) => (
            <div key={s.name} className="card">
              <strong>{s.name}</strong>
              <span className="badge">Phase {s.phase}</span>
            </div>
          ))}
        </div>
      </main>
    </div>
  )
}
