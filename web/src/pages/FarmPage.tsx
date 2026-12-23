import { Link } from 'react-router-dom'
import LogOutButton from './LogOutButton.tsx'

export const FARM_ACTIONS = [
  { name: 'Time In / Out', icon: '⏱️', phase: 4 },
  { name: 'Tasks', icon: '✅', phase: 8 },
  { name: 'Cash advance', icon: '💵', phase: 10 },
] as const

export default function FarmPage() {
  return (
    <main className="farm">
      <header className="farm-header">
        <Link to="/" className="back">← FarmCrop</Link>
        <h1>Farm</h1>
        <LogOutButton />
      </header>
      <div className="big-buttons">
        {FARM_ACTIONS.map((a) => (
          <button key={a.name} className="big-button" disabled title={`Coming in phase ${a.phase}`}>
            <span aria-hidden>{a.icon}</span>
            {a.name}
            <small>Phase {a.phase}</small>
          </button>
        ))}
      </div>
    </main>
  )
}
