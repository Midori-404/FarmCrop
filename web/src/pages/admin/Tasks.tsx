import type { FormEvent } from 'react'
import { supabase } from '../../supabase.ts'
import { addDays, ok, today, useAction, useLoad } from '../../lib.ts'
import { t, tFlags } from '../../i18n.ts'
import type { Progress, Spot, Task } from '../../types.ts'
import { ErrorText, Field, loadWorkers, Photo } from '../ui.tsx'
import { STATUSES } from '../labels.ts'

export default function Tasks() {
  const { data, error, reload } = useLoad(async () => {
    const [tasks, progress, spots, workers] = await Promise.all([
      ok<Task[]>(supabase.from('tasks').select('*').gte('work_date', addDays(today(), -14)).order('work_date', { ascending: false })),
      ok<Progress[]>(supabase.from('task_progress').select('*').gte('created_at', addDays(today(), -15)).order('created_at')),
      ok<Spot[]>(supabase.from('spots').select('*').order('name')),
      loadWorkers(),
    ])
    return { tasks, progress, spots, workers, names: new Map(workers.map((w) => [w.id, w.name])) }
  })
  const action = useAction()

  async function add(e: FormEvent<HTMLFormElement>) {
    e.preventDefault()
    const el = e.currentTarget
    const form = new FormData(el)
    const saved = await action.run(() => ok(supabase.from('tasks').insert({
      work_date: form.get('day'), title: String(form.get('title')).trim(), unit: String(form.get('unit')).trim() || null,
      target: form.get('target') ? Number(form.get('target')) : null, spot_id: form.get('spot') || null,
      assigned_worker_ids: form.getAll('workers'),
    })))
    if (saved) el.reset()
    reload()
  }

  return (
    <>
      <h1>{t('Tasks')}</h1>
      <ErrorText>{error ?? action.error}</ErrorText>
      <form onSubmit={add} className="panel">
        <h2>{t('Add task')}</h2>
        <Field label={t('Task')}><input name="title" required /></Field>
        <Field label={t('Day')}><input name="day" type="date" required defaultValue={today()} /></Field>
        <Field label={t('Spot')}>
          <select name="spot"><option value="">{t('Anywhere')}</option>
            {data?.spots.filter((s) => s.active).map((s) => <option key={s.id} value={s.id}>{s.name}</option>)}</select>
        </Field>
        <Field label={t('Target')}><input name="target" type="number" min="0" step="any" /></Field>
        <Field label={t('Unit (kg, rows, trees)')}><input name="unit" /></Field>
        <fieldset>
          <legend>{t('Workers')} ({t('none chosen = everyone')})</legend>
          {data?.workers.filter((w) => w.active).map((w) => <label key={w.id}><input type="checkbox" name="workers" value={w.id} /> {w.name}</label>)}
        </fieldset>
        <button className="primary" disabled={action.busy}>{t('Save')}</button>
      </form>
      {data?.tasks.map((task) => {
        const work = data.progress.filter((p) => p.task_id === task.id)
        const done = work.filter((p) => p.status !== 'REJECTED').reduce((n, p) => n + (p.amount_done ?? 0), 0)
        return (
          <section key={task.id} className="panel">
            <h2>{task.title}</h2>
            <p>
              {task.work_date} · {data.spots.find((s) => s.id === task.spot_id)?.name ?? t('Anywhere')} ·{' '}
              {task.assigned_worker_ids.map((id) => data.names.get(id)).join(', ') || t('Everyone')}
              <br /><strong>{done}{task.target !== null && ` / ${task.target}`} {task.unit}</strong>
            </p>
            {work.map((p) => (
              <div key={p.id} className="row">
                <Photo path={p.before_photo_path} label={t('Before')} /><Photo path={p.after_photo_path} label={t('After')} />
                <span>{data.names.get(p.worker_id)}: {p.amount_done} {task.unit} – {t(STATUSES[p.status])} {tFlags(p.flag_reason)}</span>
              </div>
            ))}
          </section>
        )
      })}
    </>
  )
}
