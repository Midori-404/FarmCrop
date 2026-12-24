import { useState, type FormEvent } from 'react'
import { supabase } from '../../supabase.ts'
import { checkPin, nextPunch, ok, today, useAction, useLoad } from '../../lib.ts'
import { t } from '../../i18n.ts'
import type { Settings } from '../../types.ts'
import { ErrorText, Field, loadActiveWorkers, WorkerSelect } from '../ui.tsx'
import { lastPunch } from './TimeInOut.tsx'

const REASONS = ['Camera broken', 'No GPS', 'Forgot']

export default function ManualLog() {
  const { data: workers, error } = useLoad(loadActiveWorkers)
  const action = useAction()
  const [saved, setSaved] = useState(false)

  async function save(e: FormEvent<HTMLFormElement>) {
    e.preventDefault()
    const el = e.currentTarget
    const form = new FormData(el)
    setSaved(false)
    const done = await action.run(async () => {
      const [settings] = await ok<Settings[]>(supabase.from('settings').select('*'))
      if (!settings.caretaker_pin) throw new Error('The owner has not set a caretaker PIN yet.')
      if (!(await checkPin(String(form.get('pin')), settings.caretaker_pin))) throw new Error('Wrong PIN.')
      const at = new Date(`${form.get('day')}T${form.get('time')}:00+08:00`)
      if (at > new Date()) throw new Error('This time is still in the future.')
      const worker = workers!.find((w) => w.id === form.get('worker'))!
      const type = form.get('type')
      // A time-out belongs to the day of its time-in, also past midnight.
      const next = nextPunch(await lastPunch(worker, at), at)
      await ok(supabase.from('attendance').insert({
        worker_id: worker.id, type, timestamp: at.toISOString(), work_date: type === 'OUT' && next.type === 'OUT' ? next.work_date : form.get('day'),
        source: 'MANUAL', manual_reason: form.get('reason'), status: 'PENDING_REVIEW',
      }))
    })
    if (done) el.reset()
    setSaved(done)
  }

  return (
    <form onSubmit={save} className="panel">
      <h2>{t('Manual log')}</h2>
      <p className="muted">{t('For the caretaker. The owner must approve it before it counts.')}</p>
      <WorkerSelect workers={workers ?? []} />
      <Field label={t('Time in or out')}><select name="type"><option value="IN">{t('TIME IN')}</option><option value="OUT">{t('TIME OUT')}</option></select></Field>
      <Field label={t('Day')}><input name="day" type="date" required max={today()} defaultValue={today()} /></Field>
      <Field label={t('Time')}><input name="time" type="time" required /></Field>
      <Field label={t('Reason')}><select name="reason">{REASONS.map((r) => <option key={r} value={r}>{t(r)}</option>)}</select></Field>
      <Field label={t('Caretaker PIN')}><input name="pin" type="password" inputMode="numeric" autoComplete="off" required /></Field>
      <ErrorText>{error ?? action.error}</ErrorText>
      <button className="primary" disabled={action.busy}>{t('Save')}</button>
      {saved && <p role="status" className="success">{t('Saved')} – {t('Needs review')}</p>}
    </form>
  )
}
