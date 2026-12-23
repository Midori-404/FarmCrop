import { useState, type FormEvent } from 'react'
import { supabase } from '../../supabase.ts'
import { ok, useAction, useLoad } from '../../lib.ts'
import { t } from '../../i18n.ts'
import type { Spot } from '../../types.ts'
import { ErrorText, Field, Table } from '../ui.tsx'

export default function Spots() {
  const list = useLoad(() => ok<Spot[]>(supabase.from('spots').select('*').eq('active', true).order('name')))
  const [editing, setEditing] = useState<Spot>()
  const action = useAction()

  async function save(e: FormEvent<HTMLFormElement>) {
    e.preventDefault()
    const el = e.currentTarget
    const form = new FormData(el)
    const saved = await action.run(() => ok(supabase.from('spots').upsert({
      id: editing?.id ?? crypto.randomUUID(), name: String(form.get('name')).trim(), latitude: Number(form.get('latitude')),
      longitude: Number(form.get('longitude')), radius_meters: Number(form.get('radius')), active: true,
    })))
    if (saved) {
      setEditing(undefined)
      el.reset()
    }
    list.reload()
  }

  async function remove(s: Spot) {
    await action.run(() => ok(supabase.from('spots').update({ active: false }).eq('id', s.id)))
    list.reload()
  }

  return (
    <>
      <h1>{t('Farm spots')}</h1>
      <p className="muted">{t('Most exact: stand at the spot and save it with the phone.')}</p>
      <ErrorText>{list.error ?? action.error}</ErrorText>
      <form onSubmit={save} className="panel" key={editing?.id ?? 'new'}>
        <h2>{editing ? t('Edit spot') : t('Add spot')}</h2>
        <Field label={t('Name')}><input name="name" required defaultValue={editing?.name} /></Field>
        <Field label={t('Latitude')}><input name="latitude" type="number" step="any" min="-90" max="90" required defaultValue={editing?.latitude} /></Field>
        <Field label={t('Longitude')}><input name="longitude" type="number" step="any" min="-180" max="180" required defaultValue={editing?.longitude} /></Field>
        <Field label={t('Size: meters from the center')}><input name="radius" type="number" min="5" max="5000" required defaultValue={editing?.radius_meters ?? 30} /></Field>
        <div className="row">
          <button className="primary" disabled={action.busy}>{t('Save')}</button>
          {editing && <button type="button" onClick={() => setEditing(undefined)}>{t('Cancel')}</button>}
        </div>
      </form>
      <Table head={[t('Name'), t('Position'), t('Size'), '']}>
        {list.data?.map((s) => (
          <tr key={s.id}>
            <td>{s.name}</td><td>{s.latitude.toFixed(6)}, {s.longitude.toFixed(6)}</td><td>{s.radius_meters} m</td>
            <td className="row">
              <button onClick={() => setEditing(s)}>{t('Edit')}</button>
              <button onClick={() => remove(s)} disabled={action.busy}>{t('Remove')}</button>
            </td>
          </tr>
        ))}
      </Table>
    </>
  )
}
