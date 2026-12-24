import { useState, type FormEvent } from 'react'
import { supabase } from '../../supabase.ts'
import { hashPin, ok, useAction, useLoad } from '../../lib.ts'
import { t } from '../../i18n.ts'
import type { Settings } from '../../types.ts'
import { ErrorText, Field } from '../ui.tsx'

export default function SettingsPage() {
  const { data: s, error } = useLoad(async () => (await ok<Settings[]>(supabase.from('settings').select('*')))[0])
  const action = useAction()
  const [saved, setSaved] = useState(false)

  async function save(e: FormEvent<HTMLFormElement>) {
    e.preventDefault()
    const form = new FormData(e.currentTarget)
    const numbers = ['grace_minutes', 'checks_per_day', 'check_limit_minutes', 'half_day_max_minutes', 'overtime_percent']
    const times = ['work_start', 'work_end', 'absent_alert_at']
    setSaved(false)
    setSaved(await action.run(async () => ok(supabase.from('settings').update({
      ...Object.fromEntries(numbers.map((k) => [k, Number(form.get(k))])),
      ...Object.fromEntries(times.map((k) => [k, form.get(k)])),
      ...(form.get('pin') ? { caretaker_pin: await hashPin(String(form.get('pin'))) } : {}),
    }).eq('id', 1))))
  }

  const number = (label: string, name: keyof Settings, max: number, min = 0) =>
    <Field label={label}><input name={name} type="number" min={min} max={max} required defaultValue={s?.[name] ?? ''} /></Field>
  const clock = (label: string, name: keyof Settings) =>
    <Field label={label}><input name={name} type="time" required defaultValue={String(s?.[name]).slice(0, 5)} /></Field>
  return (
    <>
      <h1>{t('Settings')}</h1>
      <ErrorText>{error ?? action.error}</ErrorText>
      {s && (
        <form onSubmit={save} className="panel">
          {clock(t('Work starts'), 'work_start')}
          {number(t('Minutes allowed before "late"'), 'grace_minutes', 240)}
          {clock(t('Work ends (overtime after this)'), 'work_end')}
          {number(t('Overtime rate in % (125 = 1.25×, 0 = none)'), 'overtime_percent', 500)}
          {number(t('Half day: up to this many minutes'), 'half_day_max_minutes', 720)}
          {clock(t('Alert me about absences at'), 'absent_alert_at')}
          {number(t('Random photo checks per day'), 'checks_per_day', 4)}
          {number(t('Minutes to answer a photo check'), 'check_limit_minutes', 120, 1)}
          <Field label={t('New caretaker PIN (4 to 8 numbers)')}>
            <input name="pin" type="password" inputMode="numeric" pattern="[0-9]{4,8}" autoComplete="new-password" placeholder={s.caretaker_pin ? '••••' : t('Not set')} />
          </Field>
          <button className="primary" disabled={action.busy}>{t('Save')}</button>
          {saved && <p role="status">{t('Saved')}</p>}
        </form>
      )}
    </>
  )
}
