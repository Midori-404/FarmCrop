import type { ReactNode } from 'react'
import { supabase } from '../supabase.ts'
import { ok, useLoad } from '../lib.ts'
import { t } from '../i18n.ts'
import type { Worker } from '../types.ts'

export function ErrorText({ children }: { children?: string }) {
  return children ? <p role="alert" className="error">{t(children)}</p> : null
}

/** A private photo. Click to see it full size. */
export function Photo({ path, label }: { path: string | null; label: string }) {
  const { data } = useLoad(
    async () => path && (await ok<{ signedUrl: string }>(supabase.storage.from('photos').createSignedUrl(path, 3600))).signedUrl,
    path ?? '',
  )
  if (!data) return <span className="photo" aria-label={label}>{path ? '…' : label.slice(0, 1)}</span>
  return <a href={data} target="_blank" rel="noreferrer"><img className="photo" src={data} alt={label} loading="lazy" /></a>
}

export function Table({ head, children }: { head: string[]; children: ReactNode }) {
  return (
    <div className="table-wrap">
      <table>
        <thead><tr>{head.map((h, i) => <th key={i}>{h}</th>)}</tr></thead>
        <tbody>{children}</tbody>
      </table>
    </div>
  )
}

export function Field({ label, children }: { label: string; children: ReactNode }) {
  return <label className="field"><span>{label}</span>{children}</label>
}

export function WorkerSelect({ workers }: { workers: Worker[] }) {
  return (
    <Field label={t('Worker')}>
      <select name="worker" required defaultValue="">
        <option value="" disabled>{t('Choose…')}</option>
        {workers.map((w) => <option key={w.id} value={w.id}>{w.name}</option>)}
      </select>
    </Field>
  )
}

export const loadWorkers = () => ok<Worker[]>(supabase.from('workers').select('*').order('name'))
export const loadActiveWorkers = async () => (await loadWorkers()).filter((w) => w.active)
