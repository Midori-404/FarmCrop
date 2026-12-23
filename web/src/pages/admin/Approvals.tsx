import { supabase } from '../../supabase.ts'
import { dayOf, ok, peso, time, today, useAction, useLoad } from '../../lib.ts'
import { t, tFlags } from '../../i18n.ts'
import type { Alert, Approval, PhotoCheck } from '../../types.ts'
import { ErrorText, loadWorkers, Photo, Table } from '../ui.tsx'
import { ALERTS, STATUSES } from '../labels.ts'

const titles: Record<string, string> = {
  'IN MANUAL': 'Manual time in', 'OUT MANUAL': 'Manual time out', 'IN CAMERA': 'Time in', 'OUT CAMERA': 'Time out',
  'IN WEBSITE': 'Time in', 'OUT WEBSITE': 'Time out',
}

export default function Approvals() {
  const { data, error, reload } = useLoad(async () => {
    const [approvals, alerts, checks, workers] = await Promise.all([
      ok<Approval[]>(supabase.rpc('approvals')),
      ok<Alert[]>(supabase.rpc('alerts')),
      ok<PhotoCheck[]>(supabase.from('photo_checks').select('*').eq('work_date', today()).order('scheduled_at')),
      loadWorkers(),
    ])
    return { approvals, alerts, checks, names: new Map(workers.map((w) => [w.id, w.name])) }
  })
  const action = useAction()

  async function decide(a: Approval, approve: boolean) {
    await action.run(() => ok(supabase.rpc('review', { kind: a.kind, record_id: a.id, approve })))
    reload()
  }

  return (
    <>
      <h1>{t('Approvals')}</h1>
      <button onClick={reload}>{t('Refresh')}</button>
      <ErrorText>{error ?? action.error}</ErrorText>
      {data?.approvals.length === 0 && <p>{t('Nothing is waiting.')}</p>}
      {data?.approvals.map((a) => (
        <div key={a.id} className="panel approval">
          {a.before_photo_path && <figure><Photo path={a.before_photo_path} label={t('Before')} /><figcaption>{t('Before')}</figcaption></figure>}
          {a.photo_path && <figure><Photo path={a.photo_path} label={a.worker_name} />{a.before_photo_path && <figcaption>{t('After')}</figcaption>}</figure>}
          <div className="grow">
            <strong>{a.worker_name}</strong> – {t(titles[a.title] ?? a.title)} {a.amount_centavos !== null && peso(a.amount_centavos)}
            <br />{dayOf(a.at)} {time(a.at)}
            <br /><span className="muted">{tFlags(a.detail)}</span>
          </div>
          <button className="primary" disabled={action.busy} onClick={() => decide(a, true)}>{t('Approve')}</button>
          <button disabled={action.busy} onClick={() => decide(a, false)}>{t('Reject')}</button>
        </div>
      ))}
      <h2>{t('Alerts')}</h2>
      <ul>
        {data?.alerts.filter((a) => a.kind !== 'review').map((a) => (
          <li key={a.alert_key}><strong>{t(ALERTS[a.kind])}</strong>: {a.who} {a.detail}</li>
        ))}
        {data?.alerts.every((a) => a.kind === 'review') && <li>{t('No alerts today.')}</li>}
      </ul>
      <h2>{t('Photo checks today')}</h2>
      <Table head={['', t('Name'), t('Time'), t('Status')]}>
        {data?.checks.map((c) => (
          <tr key={c.id}>
            <td><Photo path={c.photo_path} label={data.names.get(c.worker_id) ?? '?'} /></td>
            <td>{data.names.get(c.worker_id)}</td><td>{time(c.scheduled_at)}</td>
            <td>{t(STATUSES[c.status])} {c.responded_at && time(c.responded_at)} {tFlags(c.flag_reason)}</td>
          </tr>
        ))}
      </Table>
    </>
  )
}
