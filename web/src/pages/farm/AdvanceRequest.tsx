import { useState, type FormEvent } from 'react'
import { supabase } from '../../supabase.ts'
import { centavos, ok, useAction, useLoad } from '../../lib.ts'
import { t } from '../../i18n.ts'
import { ErrorText, Field, loadActiveWorkers, WorkerSelect } from '../ui.tsx'

export default function AdvanceRequest() {
  const { data: workers, error } = useLoad(loadActiveWorkers)
  const action = useAction()
  const [saved, setSaved] = useState(false)

  async function save(e: FormEvent<HTMLFormElement>) {
    e.preventDefault()
    const el = e.currentTarget
    const form = new FormData(el)
    setSaved(false)
    const done = await action.run(() => ok(supabase.from('cash_advances').insert({
      worker_id: form.get('worker'), amount_centavos: centavos(form.get('amount')), reason: String(form.get('reason')).trim() || null,
    })))
    if (done) el.reset()
    setSaved(done)
  }

  return (
    <form onSubmit={save} className="panel">
      <h2>{t('Cash advance')}</h2>
      <WorkerSelect workers={workers ?? []} />
      <Field label={t('Amount in pesos')}><input name="amount" type="number" min="1" step="0.01" required /></Field>
      <Field label={t('Reason')}><input name="reason" /></Field>
      <ErrorText>{error ?? action.error}</ErrorText>
      <button className="primary" disabled={action.busy}>{t('Send to the owner')}</button>
      {saved && <p role="status" className="success">{t('Sent. The owner will decide.')}</p>}
    </form>
  )
}
