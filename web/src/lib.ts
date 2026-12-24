import { useCallback, useEffect, useState } from 'react'
import { supabase } from './supabase.ts'
import type { Punch } from './types.ts'

/** Gives the rows, or throws the database's message. */
export async function ok<T>(query: PromiseLike<{ data: unknown; error: { message: string } | null }>): Promise<T> {
  const { data, error } = await query
  if (error) throw new Error(error.message)
  return data as T
}

const PAGE = 1000
/** Supabase gives at most 1000 rows at a time; this reads them all. The query needs a complete order. */
export async function all<T>(query: () => { range(from: number, to: number): Parameters<typeof ok>[0] }): Promise<T[]> {
  const rows: T[] = []
  for (;;) {
    const page = await ok<T[]>(query().range(rows.length, rows.length + PAGE - 1))
    rows.push(...page)
    if (page.length < PAGE) return rows
  }
}

const message = (e: unknown) => (e instanceof Error ? e.message : String(e))

/** Loads when the page opens and when `key` changes. Never shows the data of another key, e.g. of other dates. */
export function useLoad<T>(load: () => Promise<T>, key = '') {
  const [state, setState] = useState<{ key?: string; data?: T; error?: string }>({})
  const [turn, setTurn] = useState(0)
  useEffect(() => {
    let current = true
    load().then(
      (data) => current && setState({ key, data }),
      (e) => current && setState({ key, error: message(e) }),
    )
    return () => { current = false }
    // `load` is new on every render; `key` says when its result would differ.
    // oxlint-disable-next-line react-hooks/exhaustive-deps
  }, [key, turn])
  const { data, error } = state.key === key ? state : {}
  return { data, error, reload: useCallback(() => setTurn((n) => n + 1), []) }
}

/** Runs one save at a time and keeps its error for the page to show. */
export function useAction() {
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState('')
  async function run(action: () => Promise<unknown>) {
    setBusy(true)
    setError('')
    try {
      await action()
      return true
    } catch (e) {
      setError(message(e))
      return false
    } finally {
      setBusy(false)
    }
  }
  return { busy, error, run }
}

const ZONE = 'Asia/Manila'
export const today = (now = new Date()) => now.toLocaleDateString('en-CA', { timeZone: ZONE })
export const addDays = (day: string, n: number) => new Date(Date.parse(day) + n * 86_400_000).toISOString().slice(0, 10)
export const time = (at: string | null) =>
  at ? new Date(at).toLocaleTimeString('en-PH', { timeZone: ZONE, hour: 'numeric', minute: '2-digit' }) : '–'
export const dayOf = (at: string) => today(new Date(at))
export const hours = (minutes: number) => `${Math.floor(minutes / 60)}:${String(minutes % 60).padStart(2, '0')}`
export const peso = (centavos: number) =>
  '₱' + (centavos / 100).toLocaleString('en-PH', { minimumFractionDigits: 2, maximumFractionDigits: 2 })
export const centavos = (pesos: FormDataEntryValue | null) => Math.round(Number(pesos) * 100)

const FORGOTTEN_AFTER_MS = 16 * 3_600_000
/** OUT after an IN of the last 16 hours (it belongs to that day, also past midnight), else a new IN. Same rule as the phone. */
export function nextPunch(last: Pick<Punch, 'type' | 'timestamp' | 'work_date'> | null | undefined, now = new Date()) {
  if (last?.type === 'IN' && now.getTime() - Date.parse(last.timestamp) < FORGOTTEN_AFTER_MS) {
    return { type: 'OUT' as const, work_date: last.work_date }
  }
  return { type: 'IN' as const, work_date: today(now) }
}

async function sha256(text: string) {
  const hash = await crypto.subtle.digest('SHA-256', new TextEncoder().encode(text))
  return [...new Uint8Array(hash)].map((b) => b.toString(16).padStart(2, '0')).join('')
}
export async function hashPin(pin: string, salt: string = crypto.randomUUID()) {
  return `${salt}:${await sha256(`${salt}:${pin}`)}`
}
export const checkPin = async (pin: string, saved: string | null) =>
  !!saved && (await hashPin(pin, saved.split(':')[0])) === saved

/** Size that fits in max × max. Never enlarges. */
export function fitInside(width: number, height: number, max: number) {
  const scale = Math.min(1, max / Math.max(width, height))
  return { width: Math.round(width * scale), height: Math.round(height * scale) }
}

/** Shrinks to at most 640 px, so a year of photos stays small, and uploads. Returns the path to save. */
export async function uploadPhoto(source: Blob | HTMLVideoElement, folder: string) {
  const image = await createImageBitmap(source)
  const size = fitInside(image.width, image.height, 640)
  const canvas = Object.assign(document.createElement('canvas'), size)
  canvas.getContext('2d')!.drawImage(image, 0, 0, size.width, size.height)
  const blob = await new Promise<Blob | null>((done) => canvas.toBlob(done, 'image/jpeg', 0.7))
  if (!blob) throw new Error('This photo cannot be read.')
  const path = `${folder}/${crypto.randomUUID()}.jpg`
  await ok(supabase.storage.from('photos').upload(path, blob, { contentType: 'image/jpeg' }))
  return path
}
