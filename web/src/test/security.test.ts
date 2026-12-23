// @vitest-environment node
/// <reference types="node" />
import { readdirSync, readFileSync } from 'node:fs'
import { PGlite } from '@electric-sql/pglite'
import { beforeAll, describe, expect, it } from 'vitest'

// Runs the real SQL files in a real Postgres (PGlite), with Supabase's roles and auth.jwt() stood in.
const MIGRATIONS = new URL('../../../supabase/migrations/', import.meta.url)
const db = new PGlite()
const JUAN = '00000000-0000-4000-8000-000000000001'
const TASK = '00000000-0000-4000-8000-000000000002'

beforeAll(async () => {
  await db.exec(`
    create role anon; create role authenticated;
    create schema auth; grant usage on schema auth to anon, authenticated;
    create function auth.jwt() returns jsonb language sql stable
      as $$ select nullif(current_setting('request.jwt.claims', true), '')::jsonb $$;
    -- Supabase opens new tables to both roles by default; the migration must close them.
    alter default privileges in schema public grant all on tables to anon, authenticated;
  `)
  for (const f of readdirSync(MIGRATIONS).sort()) await db.exec(readFileSync(new URL(f, MIGRATIONS), 'utf8'))
  await db.exec(`
    insert into workers (id, name, job) values ('${JUAN}', 'Juan', 'Harvester');
    insert into worker_pay values ('${JUAN}', 'DAILY', 50000, null);
    insert into tasks (id, work_date, title) values ('${TASK}', '2026-01-05', 'Weeding');
    insert into deductions (worker_id, work_date, label, amount_centavos) values ('${JUAN}', '2026-01-05', 'Meals', 5000);
  `)
}, 60_000)

type Who = 'owner' | 'farm' | 'no role' | 'logged out'

/** Runs one statement as that login, then undoes it. */
async function as(who: Who, sql: string) {
  const claims = who === 'owner' || who === 'farm' ? { app_metadata: { role: who } } : { user_metadata: { role: 'owner' } }
  await db.exec(`begin; set local role ${who === 'logged out' ? 'anon' : 'authenticated'};
    set local request.jwt.claims = '${who === 'logged out' ? '' : JSON.stringify(claims)}'`)
  try {
    const r = await db.query(sql)
    return r.affectedRows || r.rows.length
  } finally {
    await db.exec('rollback')
  }
}

const punch = (status: string, source = 'CAMERA', flag = 'null') =>
  `insert into attendance (worker_id, type, "timestamp", work_date, status, source, flag_reason)
   values ('${JUAN}', 'IN', now(), '2026-01-05', '${status}', '${source}', ${flag})`
const advance = (status: string) =>
  `insert into cash_advances (worker_id, amount_centavos, status) values ('${JUAN}', 10000, '${status}')`
const progress = (status: string) =>
  `insert into task_progress (task_id, worker_id, status) values ('${TASK}', '${JUAN}', '${status}')`

describe('database security rules', () => {
  it('every table has row level security', async () => {
    const r = await db.query(`select relname from pg_class
      where relnamespace = 'public'::regnamespace and relkind = 'r' and not relrowsecurity`)
    expect(r.rows).toEqual([])
  })

  it('logged-out visitors cannot read or write any table', async () => {
    const tables = await db.query<{ t: string }>(`select tablename as t from pg_tables where schemaname = 'public'`)
    expect(tables.rows.length).toBeGreaterThan(0)
    for (const { t } of tables.rows) {
      await expect(as('logged out', `select * from ${t}`)).rejects.toThrow(/permission denied/)
      await expect(as('logged out', `delete from ${t}`)).rejects.toThrow(/permission denied/)
    }
  })

  it('a login without a role sees nothing, even if it calls itself owner', async () => {
    expect(await as('no role', 'select * from workers')).toBe(0)
    expect(await as('no role', 'select * from worker_pay')).toBe(0)
    await expect(as('no role', punch('PENDING_REVIEW'))).rejects.toThrow(/row-level security/)
  })

  it('farm sees workers but not pay or deductions', async () => {
    expect(await as('farm', 'select * from workers')).toBe(1)
    expect(await as('farm', 'select * from worker_pay')).toBe(0)
    expect(await as('farm', 'select * from deductions')).toBe(0)
  })

  it('farm records attendance, task progress and advance requests', async () => {
    expect(await as('farm', punch('OK'))).toBe(1)
    expect(await as('farm', punch('PENDING_REVIEW', 'MANUAL'))).toBe(1)
    expect(await as('farm', progress('PENDING_REVIEW'))).toBe(1)
    expect(await as('farm', advance('PENDING_REVIEW'))).toBe(1)
  })

  it('farm cannot approve, or skip the review of manual and flagged records', async () => {
    for (const sql of [
      punch('APPROVED'),
      punch('OK', 'MANUAL'),
      punch('OK', 'CAMERA', `'No GPS signal'`),
      progress('APPROVED'),
      advance('APPROVED'),
    ]) {
      await expect(as('farm', sql)).rejects.toThrow(/row-level security/)
    }
  })

  it('farm cannot change workers, pay or tasks', async () => {
    expect(await as('farm', `update workers set name = 'X'`)).toBe(0)
    expect(await as('farm', `update worker_pay set rate_centavos = 1`)).toBe(0)
    expect(await as('farm', 'delete from tasks')).toBe(0)
    await expect(as('farm', `insert into workers (name, job) values ('X', 'Y')`)).rejects.toThrow(/row-level security/)
  })

  it('owner sees and changes everything', async () => {
    expect(await as('owner', 'select * from worker_pay')).toBe(1)
    expect(await as('owner', 'update worker_pay set rate_centavos = 60000')).toBe(1)
    expect(await as('owner', punch('APPROVED', 'MANUAL'))).toBe(1)
    expect(await as('owner', 'delete from deductions')).toBe(1)
  })

  it('sending the same record twice keeps one copy', async () => {
    const note = `insert into test_notes (id, note) values ('${JUAN}', 'hi') on conflict (id) do nothing`
    await db.exec(`begin; set local role authenticated;
      set local request.jwt.claims = '{"app_metadata":{"role":"farm"}}'; ${note}; ${note}`)
    const r = await db.query('select * from test_notes')
    await db.exec('rollback')
    expect(r.rows).toHaveLength(1)
  })
})
