import { useState, type FormEvent } from 'react'
import { supabase } from '../../supabase.ts'
import { centavos, ok, peso, uploadPhoto, useAction, useLoad } from '../../lib.ts'
import { t } from '../../i18n.ts'
import type { Worker, WorkerPay } from '../../types.ts'
import { ErrorText, Field, loadWorkers, Photo, Table } from '../ui.tsx'
import { PAY_TYPES } from '../labels.ts'

export default function Workers() {
  const list = useLoad(async () => {
    const [workers, pay] = await Promise.all([loadWorkers(), ok<WorkerPay[]>(supabase.from('worker_pay').select('*'))])
    return { workers: workers.sort((a, b) => Number(b.active) - Number(a.active)), pay: new Map(pay.map((p) => [p.worker_id, p])) }
  })
  const [editing, setEditing] = useState<Worker | 'new'>()
  const action = useAction()

  async function save(e: FormEvent<HTMLFormElement>) {
    e.preventDefault()
    const form = new FormData(e.currentTarget)
    const old = editing === 'new' ? undefined : editing
    const saved = await action.run(async () => {
      const file = form.get('photo') as File
      const id = old?.id ?? crypto.randomUUID()
      const photo_path = file.size ? await uploadPhoto(file, 'workers') : (old?.photo_path ?? null)
      await ok(supabase.from('workers').upsert({
        id, name: String(form.get('name')).trim(), job: String(form.get('job')).trim(), photo_path, active: old?.active ?? true,
        updated_at: new Date().toISOString(),
      }))
      const pay_type = String(form.get('pay_type'))
      await ok(supabase.from('worker_pay').upsert({
        worker_id: id, pay_type, rate_centavos: centavos(form.get('rate')),
        piece_unit: pay_type === 'PIECE' ? String(form.get('unit')).trim() || null : null,
      }))
    })
    if (saved) setEditing(undefined)
    list.reload()
  }

  async function archive(w: Worker) {
    await action.run(() => ok(supabase.from('workers').update({ active: !w.active }).eq('id', w.id)))
    list.reload()
  }

  const old = editing === 'new' ? undefined : editing
  const pay = old && list.data?.pay.get(old.id)
  return (
    <>
      <h1>{t('Workers')}</h1>
      <ErrorText>{list.error ?? action.error}</ErrorText>
      {editing ? (
        <form onSubmit={save} className="panel" key={old?.id ?? 'new'}>
          <h2>{old ? t('Edit worker') : t('Add worker')}</h2>
          <Field label={t('Name')}><input name="name" required defaultValue={old?.name} /></Field>
          <Field label={t('Job')}><input name="job" required defaultValue={old?.job} /></Field>
          <Field label={t('Pay type')}>
            <select name="pay_type" defaultValue={pay?.pay_type ?? 'DAILY'}>
              {Object.entries(PAY_TYPES).map(([k, v]) => <option key={k} value={k}>{t(v)}</option>)}
            </select>
          </Field>
          <Field label={t('Rate in pesos')}>
            <input name="rate" type="number" min="0" step="0.01" required defaultValue={pay && pay.rate_centavos / 100} />
          </Field>
          <Field label={t('Piece unit (kg, sack, row)')}><input name="unit" defaultValue={pay?.piece_unit ?? ''} /></Field>
          <Field label={t('Face photo')}><input name="photo" type="file" accept="image/*" /></Field>
          <div className="row">
            <button className="primary" disabled={action.busy}>{t('Save')}</button>
            <button type="button" onClick={() => setEditing(undefined)}>{t('Cancel')}</button>
          </div>
        </form>
      ) : (
        <button className="primary" onClick={() => setEditing('new')}>{t('Add worker')}</button>
      )}
      <Table head={['', t('Name'), t('Job'), t('Pay'), '']}>
        {list.data?.workers.map((w) => {
          const p = list.data?.pay.get(w.id)
          return (
            <tr key={w.id} className={w.active ? '' : 'muted'}>
              <td><Photo path={w.photo_path} label={w.name} /></td>
              <td>{w.name}{!w.active && ` (${t('archived')})`}</td>
              <td>{w.job}</td>
              <td>{p ? `${peso(p.rate_centavos)} ${t(PAY_TYPES[p.pay_type])}${p.piece_unit ? ` / ${p.piece_unit}` : ''}` : t('No pay rate set')}</td>
              <td className="row">
                <button onClick={() => setEditing(w)}>{t('Edit')}</button>
                <button onClick={() => archive(w)} disabled={action.busy}>{w.active ? t('Archive') : t('Bring back')}</button>
              </td>
            </tr>
          )
        })}
      </Table>
    </>
  )
}
