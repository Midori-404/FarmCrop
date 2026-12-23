import { time } from './lib.ts'
import { t, tFlags } from './i18n.ts'
import type { Day, Payroll, Payslip } from './types.ts'
import type { Sheet } from './xlsx.ts'
import { STATES } from './pages/labels.ts'

const total = (rows: Sheet['rows'], column: number) => rows.reduce((sum, r) => sum + Math.round(Number(r[column]) * 100), 0) / 100

/** The Excel file: attendance per day, and pay in pesos, each ending in a total. */
export function historySheets(days: Day[], slips: Payslip[], payrolls: Map<string, Payroll>): Sheet[] {
  const attendance = days.map((d) => [
    d.work_date, d.name, d.job, t(STATES[d.state]), d.first_in && time(d.first_in), d.last_out && time(d.last_out),
    Math.round((d.minutes / 60) * 100) / 100, d.spots, d.needs_review ? t('Needs review') : null, tFlags(d.flags) || null,
  ])
  const pay = slips.map((s) => {
    const p = payrolls.get(s.payroll_id)
    return [p?.from_day ?? null, p?.to_day ?? null, s.worker_name, ...[
      s.basic_centavos, s.overtime_centavos, s.advances_centavos, s.deductions_centavos, s.carried_in_centavos, s.net_centavos, s.carried_out_centavos,
    ].map((c) => c / 100)]
  })
  return [
    { name: t('Attendance'), rows: [
      [t('Day'), t('Name'), t('Job'), t('Status'), t('Time in'), t('Time out'), t('Hours'), t('Spot'), t('Needs review'), t('Notes')],
      ...attendance, [t('Total'), null, null, null, null, null, total(attendance, 6)],
    ] },
    { name: t('Pay'), rows: [
      [t('From'), t('To'), t('Name'), t('Basic pay'), t('Overtime'), t('Cash advances'), t('Other deductions'), t('Carried over from last payslip'), t('Take-home pay'), t('Still owed, carried to the next payslip')],
      ...pay, [t('Total'), null, null, ...[3, 4, 5, 6, 7, 8, 9].map((c) => total(pay, c))],
    ] },
  ]
}
