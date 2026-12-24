import { expect, it } from 'vitest'
import { act, renderHook, waitFor } from '@testing-library/react'
import { all, useLoad } from './lib.ts'
import { t } from './i18n.ts'

it('never shows the data of the previous dates', async () => {
  const finish: Record<string, (s: string) => void> = {}
  const { result, rerender } = renderHook(({ key }) => useLoad(() => new Promise<string>((done) => { finish[key] = done }), key), { initialProps: { key: 'a' } })
  act(() => finish.a('data of a'))
  await waitFor(() => expect(result.current.data).toBe('data of a'))
  rerender({ key: 'b' })
  expect(result.current.data).toBeUndefined()
  act(() => finish.b('data of b'))
  await waitFor(() => expect(result.current.data).toBe('data of b'))
})

it('reads more than the 1000 rows that Supabase gives at once', async () => {
  const rows = Array.from({ length: 2500 }, (_, i) => i)
  expect(await all(() => ({ range: async (from: number, to: number) => ({ data: rows.slice(from, Math.min(to + 1, from + 1000)), error: null }) }))).toEqual(rows)
})

it('leaves a typed {0} alone', () => expect(t('Weeding {0}')).toBe('Weeding {0}'))
