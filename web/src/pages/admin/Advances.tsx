import type { FormEvent } from 'react'
import { supabase } from '../../supabase.ts'
import { centavos, dayOf, ok, peso, today, useAction, useLoad } from '../../lib.ts'
import { t } from '../../i18n.ts'
import type { Advance, Deduction } from '../../types.ts'
import { ErrorText, Field, loadWorkers, Table, WorkerSelect } from '../ui.tsx'
import { STATUSES } from '../labels.ts'

export default function Advances() {
  const { data, error, reload } = useLoad(async () => {
    const [advances, deductions, workers] = await Promise.all([
      ok<Advance[]>(supabase.from('cash_advances').select('*').order('requested_at', { ascending: false }).limit(200)),
      ok<Deduction[]>(supabase.from('deductions').select('*').order('work_date', { ascending: false }).limit(200)),
      loadWorkers(),
    ])
    return { advances, deductions, workers, names: new Map(workers.map((w) => [w.id, w.name])) }
  })
  const action = useAction()

  async function decide(a: Advance, approve: boolean) {
    await action.run(() => ok(supabase.rpc('review', { kind: 'cash_advances', record_id: a.id, approve })))
    reload()
  }
  async function add(e: FormEvent<HTMLFormElement>) {
    e.preventDefault()
    const el = e.currentTarget
    const form = new FormData(el)
    const saved = await action.run(() => ok(supabase.from('deductions').insert({
      worker_id: form.get('worker'), work_date: form.get('day'), label: String(form.get('label')).trim(), amount_centavos: centavos(form.get('amount')),
    })))
    if (saved) el.reset()
    reload()
  }
  async function remove(d: Deduction) {
    await action.run(() => ok(supabase.from('deductions').delete().eq('id', d.id)))
    reload()
  }
  const paid = (id: string | null) => (id ? t('Deducted') : t('Waiting for the next payroll'))

  return (
    <>
      <h1>{t('Cash advances')}</h1>
      <ErrorText>{error ?? action.error}</ErrorText>
      <Table head={[t('Day'), t('Name'), t('Amount'), t('Reason'), t('Status')]}>
        {data?.advances.map((a) => (
          <tr key={a.id}>
            <td>{dayOf(a.requested_at)}</td><td>{data.names.get(a.worker_id)}</td><td>{peso(a.amount_centavos)}</td><td>{a.reason}</td>
            <td className="row">
              {a.status !== 'PENDING_REVIEW' ? `${t(STATUSES[a.status])}${a.status === 'APPROVED' ? ` – ${paid(a.deducted_in_payslip_id)}` : ''}` : <>
                <button className="primary" disabled={action.busy} onClick={() => decide(a, true)}>{t('Approve')}</button>
                <button disabled={action.busy} onClick={() => decide(a, false)}>{t('Reject')}</button>
              </>}
            </td>
          </tr>
        ))}
      </Table>
      <h2>{t('Other deductions')}</h2>
      <form onSubmit={add} className="panel">
        <WorkerSelect workers={data?.workers.filter((w) => w.active) ?? []} />
        <Field label={t('Day')}><input name="day" type="date" required defaultValue={today()} /></Field>
        <Field label={t('What for (loan, meals…)')}><input name="label" required /></Field>
        <Field label={t('Amount in pesos')}><input name="amount" type="number" min="0.01" step="0.01" required /></Field>
        <button className="primary" disabled={action.busy}>{t('Add deduction')}</button>
      </form>
      <Table head={[t('Day'), t('Name'), t('Amount'), t('What for (loan, meals…)'), t('Status')]}>
        {data?.deductions.map((d) => (
          <tr key={d.id}>
            <td>{d.work_date}</td><td>{data.names.get(d.worker_id)}</td><td>{peso(d.amount_centavos)}</td><td>{d.label}</td>
            <td className="row">{paid(d.deducted_in_payslip_id)}
              {!d.deducted_in_payslip_id && <button disabled={action.busy} onClick={() => remove(d)}>{t('Remove')}</button>}</td>
          </tr>
        ))}
      </Table>
    </>
  )
}
