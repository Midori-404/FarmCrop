import { useState } from 'react'
import { supabase } from '../../supabase.ts'
import { addDays, hours, ok, peso, today, useAction, useLoad } from '../../lib.ts'
import { t } from '../../i18n.ts'
import type { PayLine, Payroll, Payslip, Preview } from '../../types.ts'
import { ErrorText, Field, Table } from '../ui.tsx'
import { PAY_TYPES } from '../labels.ts'

const lines = (p: PayLine): [string, number][] => [
  [t('Basic pay'), p.basic_centavos],
  [t('Overtime'), p.overtime_centavos],
  [t('Cash advances'), -p.advances_centavos],
  [t('Other deductions'), -p.deductions_centavos],
  [t('Carried over from last payslip'), -p.carried_in_centavos],
]
const work = (p: PayLine) =>
  p.pay_type === 'PIECE' ? `${p.output} ${p.piece_unit ?? ''}` : p.pay_type === 'DAILY' ? t('{0} days', p.days) : t('Monthly share')

function PayslipSheet({ slip, payroll }: { slip: Payslip; payroll: Payroll }) {
  return (
    <section className="payslip">
      <h2>FarmCrop – {t('Payslip')}</h2>
      <p><strong>{slip.worker_name}</strong> – {slip.job}<br />{payroll.from_day} – {payroll.to_day}
        <br />{peso(slip.rate_centavos)} {slip.pay_type && t(PAY_TYPES[slip.pay_type])} · {work(slip)}
        {slip.overtime_minutes > 0 && ` · ${t('Overtime')} ${hours(slip.overtime_minutes)}`}</p>
      <table><tbody>
        {lines(slip).filter(([, n], i) => i === 0 || n !== 0).map(([label, n]) => <tr key={label}><td>{label}</td><td className="money">{peso(n)}</td></tr>)}
        <tr><th>{t('Take-home pay')}</th><th className="money">{peso(slip.net_centavos)}</th></tr>
        {slip.carried_out_centavos > 0 && <tr><td>{t('Still owed, carried to the next payslip')}</td><td className="money">{peso(slip.carried_out_centavos)}</td></tr>}
      </tbody></table>
      <div className="signatures"><span>{t('Received by')}</span><span>{t('Paid by')}</span></div>
    </section>
  )
}

export default function PayrollPage() {
  const [from, setFrom] = useState(addDays(today(), -6))
  const [to, setTo] = useState(today())
  const [open, setOpen] = useState<Payroll>()
  const saved = useLoad(() => ok<Payroll[]>(supabase.from('payrolls').select('*').order('to_day', { ascending: false }).limit(100)))
  const preview = useLoad(() => ok<Preview[]>(supabase.rpc('payroll_preview', { from_day: from, to_day: to })), from + to)
  const slips = useLoad(async () => (open ? ok<Payslip[]>(supabase.from('payslips').select('*').eq('payroll_id', open.id).order('worker_name')) : []), open?.id)
  const action = useAction()

  function lastDays(n: number) {
    setFrom(addDays(today(), 1 - n))
    setTo(today())
  }
  async function save() {
    await action.run(async () => {
      const id = await ok<string>(supabase.rpc('payroll_save', { from_day: from, to_day: to }))
      setOpen({ id, from_day: from, to_day: to })
    })
    saved.reload()
    preview.reload()
  }
  async function undo(p: Payroll) {
    if (await action.run(() => ok(supabase.rpc('payroll_undo', { payroll_id: p.id })))) setOpen(undefined)
    saved.reload()
    preview.reload()
  }

  if (open) {
    return (
      <>
        <div className="row no-print">
          <button onClick={() => setOpen(undefined)}>← {t('Back')}</button>
          <button className="primary" onClick={() => print()}>{t('Print or save as PDF')}</button>
          <button disabled={action.busy} onClick={() => undo(open)}>{t('Undo this payroll')}</button>
        </div>
        <ErrorText>{slips.error ?? action.error}</ErrorText>
        {slips.data?.map((s) => <PayslipSheet key={s.id} slip={s} payroll={open} />)}
      </>
    )
  }
  return (
    <>
      <h1>{t('Payroll & payslips')}</h1>
      <div className="row">
        <button onClick={() => lastDays(7)}>{t('Last 7 days')}</button>
        <button onClick={() => lastDays(15)}>{t('Last 15 days')}</button>
        <Field label={t('From')}><input type="date" value={from} max={to} onChange={(e) => e.target.value && setFrom(e.target.value)} /></Field>
        <Field label={t('To')}><input type="date" value={to} min={from} max={today()} onChange={(e) => e.target.value && setTo(e.target.value)} /></Field>
      </div>
      <ErrorText>{preview.error ?? action.error}</ErrorText>
      <Table head={[t('Name'), t('Work'), t('Basic pay'), t('Overtime'), t('Deductions'), t('Take-home pay'), t('Notes')]}>
        {preview.data?.map((p) => (
          <tr key={p.worker_id}>
            <td>{p.worker_name}</td>
            <td>{p.pay_type && work(p)}</td>
            <td className="money">{peso(p.basic_centavos)}</td>
            <td className="money">{peso(p.overtime_centavos)}</td>
            <td className="money">{peso(p.advances_centavos + p.deductions_centavos + p.carried_in_centavos)}</td>
            <td className="money"><strong>{peso(p.net_centavos)}</strong></td>
            <td>
              {!p.pay_type && <div>{t('No pay rate set')}</div>}
              {p.no_time_out > 0 && <div>{t('{0} days without time-out, not paid', p.no_time_out)}</div>}
              {p.other_output && <div>{t('Not paid, different unit: {0}', p.other_output)}</div>}
              {p.carried_out_centavos > 0 && <div>{t('Still owed, carried to the next payslip')}: {peso(p.carried_out_centavos)}</div>}
            </td>
          </tr>
        ))}
      </Table>
      <p className="muted">{t('Saving makes the payslips and marks the advances as deducted.')}</p>
      <button className="primary" disabled={action.busy || !preview.data?.length} onClick={save}>{t('Save payroll')}</button>
      <h2>{t('Saved payrolls')}</h2>
      <ErrorText>{saved.error}</ErrorText>
      <ul>
        {saved.data?.map((p) => <li key={p.id}><button onClick={() => setOpen(p)}>{p.from_day} – {p.to_day}</button></li>)}
      </ul>
    </>
  )
}
