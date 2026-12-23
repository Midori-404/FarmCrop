// @vitest-environment node
/// <reference types="node" />
import { readdirSync, readFileSync } from 'node:fs'
import { expect, it } from 'vitest'
import fil from '../../i18n/fil.json'
import { ALERTS, PAY_TYPES, SOURCES, STATES, STATUSES } from './pages/labels.ts'
import { ADMIN_SECTIONS } from './pages/AdminPage.tsx'
import { FARM_ACTIONS } from './pages/FarmPage.tsx'

const read = (folder: string) => readdirSync(folder, { recursive: true, encoding: 'utf8' })
  .filter((f) => /\.(tsx?|kt)$/.test(f) && !f.includes('test')).map((f) => readFileSync(`${folder}/${f}`, 'utf8')).join('\n')
const texts = [...(read('src') + read('../app/src/main/java')).matchAll(/\bt\(\s*(?:'((?:[^'\\]|\\.)*)'|"((?:[^"\\]|\\.)*)")/g)]
  .map((m) => (m[1] ?? m[2]).replace(/\\(['"])/g, '$1'))
const labels = [ALERTS, PAY_TYPES, SOURCES, STATES, STATUSES].flatMap((l) => Object.values(l))
const names = [...ADMIN_SECTIONS, ...FARM_ACTIONS].map((s) => s.name)

it('every text of the website and the phone has a Filipino version', () => {
  expect(texts.length).toBeGreaterThan(250)
  // "Time In / Out" is said the same way.
  expect([...new Set([...texts, ...labels, ...names])].filter((text) => !(text in fil) && text !== 'Time In / Out')).toEqual([])
})
it('the Filipino version keeps every {0}', () => {
  const marks = (s: string) => (s.match(/\{\d\}/g) ?? []).sort().join()
  expect(Object.entries(fil).filter(([en, f]) => marks(en) !== marks(f))).toEqual([])
})
