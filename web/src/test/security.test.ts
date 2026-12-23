// @vitest-environment node
import { beforeAll, describe, expect, it } from 'vitest'
import { newDatabase, runMigrations } from './database.ts'

const db = newDatabase()
const JUAN = '00000000-0000-4000-8000-000000000001'
const TASK = '00000000-0000-4000-8000-000000000002'

beforeAll(async () => {
  await runMigrations(db)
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

  it('farm sees no payroll and cannot run one', async () => {
    expect(await as('owner', `select payroll_save('2026-01-01', '2026-01-07')`)).toBe(1)
    await expect(as('farm', `select payroll_save('2026-01-01', '2026-01-07')`)).rejects.toThrow(/row-level security/)
    expect(await as('farm', `select * from payroll_preview('2026-01-01', '2026-01-07')
      where rate_centavos is not null or basic_centavos > 0 or deductions_centavos > 0`)).toBe(0)
  })

  it('farm reads settings and spots but cannot change them', async () => {
    expect(await as('farm', 'select * from settings')).toBe(1)
    expect(await as('farm', 'update settings set grace_minutes = 600')).toBe(0)
    await expect(as('farm', `insert into spots (name, latitude, longitude) values ('Home', 1, 1)`)).rejects.toThrow(/row-level security/)
  })

  it('website time-ins count, fake GPS never does', async () => {
    expect(await as('farm', punch('OK', 'WEBSITE'))).toBe(1)
    await expect(as('farm', punch('OK').replace('flag_reason)', 'flag_reason, is_mock_location)').replace('null)', 'null, true)')))
      .rejects.toThrow(/row-level security/)
  })

  it('photos: farm adds and sees, but cannot replace face photos', async () => {
    const add = (name: string) => `insert into storage.objects (bucket_id, name) values ('photos', '${name}')`
    expect(await as('farm', add('attendance/1.jpg'))).toBe(1)
    await expect(as('farm', add('workers/1.jpg'))).rejects.toThrow(/row-level security/)
    await expect(as('no role', add('attendance/1.jpg'))).rejects.toThrow(/row-level security/)
    expect(await as('owner', add('workers/1.jpg'))).toBe(1)
  })

  it('farm cannot decide approvals', async () => {
    await db.exec(advance('PENDING_REVIEW'))
    const review = `select review('cash_advances', id, true) from cash_advances where status = 'PENDING_REVIEW'`
    await expect(as('farm', review)).rejects.toThrow(/already decided/)
    expect(await as('owner', review)).toBe(1)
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
