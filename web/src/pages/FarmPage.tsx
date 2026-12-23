import { Link, useParams } from 'react-router-dom'
import { t } from '../i18n.ts'
import LogOutButton from './LogOutButton.tsx'
import LanguageButton from './LanguageButton.tsx'
import TimeInOut from './farm/TimeInOut.tsx'
import ManualLog from './farm/ManualLog.tsx'
import FarmTasks from './farm/FarmTasks.tsx'
import AdvanceRequest from './farm/AdvanceRequest.tsx'

export const FARM_ACTIONS = [
  { slug: 'time', name: 'Time In / Out', icon: '⏱️', page: TimeInOut },
  { slug: 'tasks', name: 'Tasks', icon: '✅', page: FarmTasks },
  { slug: 'advance', name: 'Cash advance', icon: '💵', page: AdvanceRequest },
  { slug: 'manual', name: 'Manual log', icon: '✍️', page: ManualLog },
] as const

export default function FarmPage() {
  const { action } = useParams()
  const Page = FARM_ACTIONS.find((a) => a.slug === action)?.page
  return (
    <main className="farm">
      <header className="farm-header">
        <Link to={Page ? '/farm' : '/'} className="back">← {Page ? t('Farm') : 'FarmCrop'}</Link>
        <h1>{t('Farm')}</h1>
        <LanguageButton />
        <LogOutButton />
      </header>
      {Page ? <Page /> : (
        <nav className="big-buttons">
          {FARM_ACTIONS.map((a) => (
            <Link key={a.slug} to={`/farm/${a.slug}`} className="big-button"><span aria-hidden>{a.icon}</span>{t(a.name)}</Link>
          ))}
        </nav>
      )}
    </main>
  )
}
