import { useState, type FormEvent } from 'react'
import { supabase } from '../../supabase.ts'
import { addDays, ok, today, useAction, useLoad } from '../../lib.ts'
import { t } from '../../i18n.ts'
import type { Task } from '../../types.ts'
import { ErrorText, Field, loadActiveWorkers, WorkerSelect } from '../ui.tsx'

export default function FarmTasks() {
  const { data, error } = useLoad(async () => {
    const [tasks, workers] = await Promise.all([
      ok<Task[]>(supabase.from('tasks').select('*').gte('work_date', addDays(today(), -1)).lte('work_date', today()).order('work_date', { ascending: false })),
      loadActiveWorkers(),
    ])
    return { tasks, workers }
  })
  const action = useAction()
  const [savedTask, setSavedTask] = useState('')

  async function save(e: FormEvent<HTMLFormElement>, task: Task) {
    e.preventDefault()
    const el = e.currentTarget
    const form = new FormData(el)
    setSavedTask('')
    if (await action.run(() => ok(supabase.from('task_progress').insert({
      task_id: task.id, worker_id: form.get('worker'), amount_done: Number(form.get('amount')), flag_reason: 'Entered on the website, no photos',
    })))) {
      el.reset()
      setSavedTask(task.id)
    }
  }

  return (
    <>
      <ErrorText>{error ?? action.error}</ErrorText>
      {data?.tasks.length === 0 && <p>{t('No tasks today.')}</p>}
      {data?.tasks.map((task) => (
        <form key={task.id} className="panel" onSubmit={(e) => save(e, task)}>
          <h2>{task.title}</h2>
          <p>{task.work_date}{task.target !== null && ` · ${t('Target')}: ${task.target} ${task.unit ?? ''}`}</p>
          <WorkerSelect workers={data.workers.filter((w) => !task.assigned_worker_ids.length || task.assigned_worker_ids.includes(w.id))} />
          <Field label={`${t('Amount done')} ${task.unit ? `(${task.unit})` : ''}`}><input name="amount" type="number" min="0" step="any" required /></Field>
          <button className="primary" disabled={action.busy}>{t('Save')}</button>
          {savedTask === task.id && <p role="status" className="success">{t('Saved')} – {t('Needs review')}</p>}
        </form>
      ))}
    </>
  )
}
