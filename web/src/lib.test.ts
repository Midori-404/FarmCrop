// @vitest-environment node
import { strFromU8, unzipSync } from 'fflate'
import { describe, expect, it } from 'vitest'
import { addDays, checkPin, centavos, fitInside, hashPin, nextPunch, peso, today } from './lib.ts'
import { xlsx } from './xlsx.ts'

const at = (iso: string) => new Date(iso)
describe('IN and OUT take turns', () => {
  const inAt = (timestamp: string, work_date: string) => ({ type: 'IN' as const, timestamp, work_date })
  it('first of the day is IN, then OUT, then IN', () => {
    expect(nextPunch(null, at('2026-01-05T07:00+08:00'))).toEqual({ type: 'IN', work_date: '2026-01-05' })
    expect(nextPunch(inAt('2026-01-05T07:00+08:00', '2026-01-05'), at('2026-01-05T17:00+08:00')).type).toBe('OUT')
    expect(nextPunch({ ...inAt('2026-01-05T12:00+08:00', '2026-01-05'), type: 'OUT' }, at('2026-01-05T13:00+08:00')).type).toBe('IN')
  })
  it('a time-out after midnight belongs to the day before; a forgotten one does not block the next day', () => {
    const last = inAt('2026-01-05T20:00+08:00', '2026-01-05')
    expect(nextPunch(last, at('2026-01-06T04:00+08:00'))).toEqual({ type: 'OUT', work_date: '2026-01-05' })
    expect(nextPunch(last, at('2026-01-06T12:01+08:00'))).toEqual({ type: 'IN', work_date: '2026-01-06' })
  })
})

it('days follow Philippine time', () => {
  expect(today(at('2026-01-05T15:59:00Z'))).toBe('2026-01-05')
  expect(today(at('2026-01-05T16:00:00Z'))).toBe('2026-01-06')
  expect(addDays('2026-03-01', -1)).toBe('2026-02-28')
})
it('money', () => {
  expect(centavos('1234.56')).toBe(123456)
  expect(centavos('1.15')).toBe(115)
  expect(peso(123456)).toBe('₱1,234.56')
})
it('PIN', async () => {
  const saved = await hashPin('4821')
  expect(await checkPin('4821', saved)).toBe(true)
  expect(await checkPin('4822', saved)).toBe(false)
  expect(await checkPin('4821', null)).toBe(false)
  // Same as sha256("salt:4821") on the phone.
  expect(await hashPin('4821', 'salt')).toBe('salt:' + (await import('node:crypto')).createHash('sha256').update('salt:4821').digest('hex'))
})
it('photos shrink but never grow', () => {
  expect(fitInside(4000, 3000, 640)).toEqual({ width: 640, height: 480 })
  expect(fitInside(300, 400, 640)).toEqual({ width: 300, height: 400 })
})
it('Excel file has the rows, with special characters kept safe', () => {
  const files = unzipSync(xlsx([{ name: 'A & B', rows: [['Name', 'Pay'], ['<Ana> & "Ben"', 12.5], [null, '=1+1']] }]))
  const sheet = strFromU8(files['xl/worksheets/sheet1.xml'])
  expect(sheet).toContain('&lt;Ana&gt; &amp; &quot;Ben&quot;')
  expect(sheet).toContain('<v>12.5</v>')
  expect(sheet).toContain('>=1+1</t>')
  expect(strFromU8(files['xl/workbook.xml'])).toContain('name="A &amp; B"')
})
