import { useState } from 'react'
import { supabase } from '../../supabase.ts'
import { addDays, all, hours, ok, peso, time, today, useAction, useLoad } from '../../lib.ts'
import { t, tFlags } from '../../i18n.ts'
import type { Day, Payroll, Payslip } from '../../types.ts'
import { download } from '../../xlsx.ts'
import { historySheets } from '../../history.ts'
import { ErrorText, Field, Table } from '../ui.tsx'
import { STATES } from '../labels.ts'

export default function History() {
  const [from, setFrom] = useState(addDays(today(), -30))
  const [to, setTo] = useState(today())
  const [worker, setWorker] = useState('')
  const { data, error } = useLoad(async () => {
    const [days, payrolls] = await Promise.all([
      all<Day>(() => supabase.rpc('attendance_days', { from_day: from, to_day: to }).order('work_date').order('name').order('worker_id')),
      ok<Payroll[]>(supabase.from('payrolls').select('*').lte('from_day', to).gte('to_day', from).order('from_day')),
    ])
    const slips = payrolls.length
      ? await all<Payslip>(() => supabase.from('payslips').select('*').in('payroll_id', payrolls.map((p) => p.id)).order('worker_name').order('id'))
      : []
    return { days, slips, payrolls: new Map(payrolls.map((p) => [p.id, p])) }
  }, from + to)
  const action = useAction()
  const names = new Map(data?.days.map((d) => [d.worker_id, d.name]))
  const mine = <T extends { worker_id: string }>(rows: T[] = []) => rows.filter((r) => !worker || r.worker_id === worker)
  const days = mine(data?.days)
  const slips = mine(data?.slips)

  return (
    <>
      <h1>{t('History & Excel')}</h1>
      <div className="row">
        <Field label={t('From')}><input type="date" value={from} max={to} onChange={(e) => e.target.value && setFrom(e.target.value)} /></Field>
        <Field label={t('To')}><input type="date" value={to} min={from} max={today()} onChange={(e) => e.target.value && setTo(e.target.value)} /></Field>
        <Field label={t('Worker')}>
          <select value={worker} onChange={(e) => setWorker(e.target.value)}>
            <option value="">{t('Everyone')}</option>
            {[...names].map(([id, name]) => <option key={id} value={id}>{name}</option>)}
          </select>
        </Field>
        <button className="primary" disabled={!data} onClick={() => action.run(async () => download(`FarmCrop ${from} ${to}.xlsx`, historySheets(days, slips, data!.payrolls)))}>
          {t('Download Excel')}
        </button>
      </div>
      <ErrorText>{error ?? action.error}</ErrorText>
      <h2>{t('Pay')}</h2>
      <Table head={[t('From'), t('To'), t('Name'), t('Take-home pay')]}>
        {slips.map((s) => {
          const p = data!.payrolls.get(s.payroll_id)!
          return <tr key={s.id}><td>{p.from_day}</td><td>{p.to_day}</td><td>{s.worker_name}</td><td className="money">{peso(s.net_centavos)}</td></tr>
        })}
      </Table>
      <h2>{t('Attendance')}</h2>
      <Table head={[t('Day'), t('Name'), '', t('Time in'), t('Time out'), t('Hours'), t('Notes')]}>
        {days.map((d) => (
          <tr key={d.work_date + d.worker_id}>
            <td>{d.work_date}</td><td>{d.name}</td><td>{t(STATES[d.state])}</td><td>{time(d.first_in)}</td><td>{time(d.last_out)}</td>
            <td>{hours(d.minutes)}</td><td>{d.needs_review && t('Needs review')} {tFlags(d.flags)}</td>
          </tr>
        ))}
      </Table>
    </>
  )
}
