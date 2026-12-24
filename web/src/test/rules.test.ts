// @vitest-environment node
import { beforeAll, beforeEach, describe, expect, it } from 'vitest'
import { newDatabase, runMigrations } from './database.ts'

const db = newDatabase()
beforeAll(() => runMigrations(db), 60_000)

const id = (n: number) => `00000000-0000-4000-8000-00000000000${n}`
const [ANA, BEN, CARL] = [id(1), id(2), id(3)]

beforeEach(async () => {
  await db.exec(`
    truncate workers, spots, tasks, payrolls cascade;
    update settings set overtime_percent = 125, grace_minutes = 15;
    insert into workers (id, name, job, created_at) values
      ('${ANA}', 'Ana', 'Harvester', '2025-12-01'), ('${BEN}', 'Ben', 'Picker', '2025-12-01'),
      ('${CARL}', 'Carl', 'Foreman', '2025-12-01');
    insert into worker_pay values ('${ANA}', 'DAILY', 50000, null), ('${BEN}', 'PIECE', 333, 'kg'), ('${CARL}', 'MONTHLY', 1000000, null);
  `)
})

/** punch(ANA, '2026-01-05', '07:00', '17:00') alternates IN, OUT, IN, OUT… '+04:00' means the next day. */
async function punch(worker: string, day: string, ...times: string[]) {
  for (const [i, t] of times.entries()) {
    await db.query(
      `insert into attendance (worker_id, type, "timestamp", work_date) values ($1, $2,
        ($3::date + $4::int + $5::time) at time zone 'Asia/Manila', $3::date)`,
      [worker, i % 2 ? 'OUT' : 'IN', day, t.startsWith('+') ? 1 : 0, t.replace('+', '')],
    )
  }
}
type Row = Record<string, unknown>
const rows = async (sql: string) => (await db.query<Row>(sql)).rows
const day = async (worker: string, date: string) =>
  (await rows(`select * from attendance_days('${date}', '${date}') where worker_id = '${worker}'`))[0]
const pay = async (worker: string, from: string, to: string) =>
  (await rows(`select * from payroll_preview('${from}', '${to}') where worker_id = '${worker}'`))[0]
const save = async (from: string, to: string) => (await rows(`select payroll_save('${from}', '${to}') as id`))[0].id

describe('daily report', () => {
  it('present, late and absent', async () => {
    await punch(ANA, '2026-01-05', '07:15', '17:00')
    await punch(BEN, '2026-01-05', '07:16', '17:00')
    expect((await day(ANA, '2026-01-05')).state).toBe('present')
    expect((await day(BEN, '2026-01-05')).state).toBe('late')
    expect((await day(CARL, '2026-01-05')).state).toBe('absent')
  })

  it('adds up hours around a lunch break', async () => {
    await punch(ANA, '2026-01-05', '07:00', '12:00', '13:00', '17:00')
    expect(await day(ANA, '2026-01-05')).toMatchObject({ minutes: 540, clocked_in: false })
  })

  it('no time-out: still clocked in, no hours', async () => {
    await punch(ANA, '2026-01-05', '07:00')
    expect(await day(ANA, '2026-01-05')).toMatchObject({ minutes: 0, clocked_in: true, last_out: null })
  })

  it('overnight work belongs to the day it started', async () => {
    await punch(ANA, '2026-01-05', '20:00', '+04:00')
    expect((await day(ANA, '2026-01-05')).minutes).toBe(480)
    expect((await day(ANA, '2026-01-06')).state).toBe('absent')
  })

  it('leaves out rejected records, archived workers, days before hiring and future days', async () => {
    await punch(ANA, '2026-01-05', '07:00', '17:00')
    await db.exec(`update attendance set status = 'REJECTED'; update workers set active = false where name = 'Ben'`)
    expect((await day(ANA, '2026-01-05')).state).toBe('absent')
    expect(await day(BEN, '2026-01-05')).toBeUndefined()
    expect(await day(CARL, '2025-11-30')).toBeUndefined()
    expect(await day(CARL, '2999-01-01')).toBeUndefined()
  })
})

describe('approvals and alerts', () => {
  const manual = `insert into attendance (worker_id, type, "timestamp", work_date, source, manual_reason, status)
    values ('${ANA}', 'IN', '2026-01-05T07:00+08', '2026-01-05', 'MANUAL', 'Forgot', 'PENDING_REVIEW'),
           ('${ANA}', 'OUT', '2026-01-05T17:00+08', '2026-01-05', 'MANUAL', 'Forgot', 'PENDING_REVIEW')`

  it('manual records count for pay only after approval', async () => {
    await db.exec(manual)
    expect(await day(ANA, '2026-01-05')).toMatchObject({ state: 'present', needs_review: true, flags: 'Forgot' })
    expect((await pay(ANA, '2026-01-05', '2026-01-05')).days).toBe('0')
    const list = await rows('select * from approvals()')
    expect(list).toHaveLength(2)
    for (const a of list) await db.query(`select review($1, $2, true)`, [a.kind, a.id])
    expect(await rows('select * from approvals()')).toHaveLength(0)
    expect((await pay(ANA, '2026-01-05', '2026-01-05')).days).toBe('1')
  })

  it('rejected records never count, and nothing is decided twice', async () => {
    await db.exec(manual)
    const [a, b] = await rows('select * from approvals()')
    await db.query('select review($1, $2, false)', [a.kind, a.id])
    await db.query('select review($1, $2, true)', [b.kind, b.id])
    expect((await pay(ANA, '2026-01-05', '2026-01-05')).days).toBe('0')
    await expect(db.query('select review($1, $2, true)', [a.kind, a.id])).rejects.toThrow(/already decided/)
  })

  it('alerts: absent after the set hour, waiting records, missed checks, unmet targets', async () => {
    const kinds = async () => [...new Set((await rows('select kind from alerts()')).map((r) => r.kind))].sort()
    await db.exec(`update settings set absent_alert_at = '00:00', work_start = '00:00', grace_minutes = 0`)
    expect(await kinds()).toEqual(['absent'])
    await db.exec(`${manual};
      insert into photo_checks (worker_id, work_date, scheduled_at, status) values ('${ANA}', farm_today(), now(), 'MISSED');
      insert into tasks (id, work_date, title, unit, target) values ('${id(5)}', farm_today() - 1, 'Weeding', 'rows', 10);
      insert into task_progress (task_id, worker_id, amount_done, status) values ('${id(5)}', '${ANA}', 9, 'APPROVED')`)
    expect(await kinds()).toEqual(['absent', 'missed_check', 'review', 'target'])
    await db.exec(`insert into task_progress (task_id, worker_id, amount_done, status) values ('${id(5)}', '${ANA}', 1, 'APPROVED')`)
    expect(await kinds()).toEqual(['absent', 'missed_check', 'review'])
    await db.exec(`update settings set absent_alert_at = '09:00', work_start = '07:00'`)
  })
})

describe('payroll', () => {
  it('daily: full day, half day and overtime at 125%', async () => {
    await punch(ANA, '2026-01-05', '07:00', '17:00') // full
    await punch(ANA, '2026-01-06', '07:00', '12:00') // half
    await punch(ANA, '2026-01-07', '07:00', '19:00') // full + 2 h overtime
    expect(await pay(ANA, '2026-01-05', '2026-01-07')).toMatchObject({
      days: '2.5', overtime_minutes: 120, basic_centavos: 125000, overtime_centavos: 15625, net_centavos: 140625,
    })
  })

  it('no overtime for coming late, night shifts of 8 hours, or when it is switched off', async () => {
    await punch(ANA, '2026-01-05', '10:00', '18:00')
    await punch(ANA, '2026-01-06', '20:00', '+04:00')
    expect((await pay(ANA, '2026-01-05', '2026-01-06')).overtime_minutes).toBe(0)
    await punch(ANA, '2026-01-07', '07:00', '19:00')
    await db.exec('update settings set overtime_percent = 0')
    expect((await pay(ANA, '2026-01-07', '2026-01-07')).overtime_centavos).toBe(0)
  })

  it('a day without a time-out is not paid, and is pointed out', async () => {
    await punch(ANA, '2026-01-05', '07:00')
    expect(await pay(ANA, '2026-01-05', '2026-01-05')).toMatchObject({ days: '0', no_time_out: 1, net_centavos: 0 })
  })

  it('piece: approved output in the same unit, rounded to the centavo', async () => {
    await db.exec(`
      insert into tasks (id, work_date, title, unit) values ('${id(5)}', '2026-01-05', 'Harvest', 'KG '), ('${id(6)}', '2026-01-05', 'Pack', 'sack');
      insert into task_progress (task_id, worker_id, amount_done, status) values
        ('${id(5)}', '${BEN}', 10.55, 'APPROVED'), ('${id(5)}', '${BEN}', 99, 'REJECTED'), ('${id(6)}', '${BEN}', 3, 'APPROVED')`)
    expect(await pay(BEN, '2026-01-05', '2026-01-05')).toMatchObject({ basic_centavos: 3513, other_output: '3 sack' })
  })

  it('monthly: a share of the month, and the parts add up', async () => {
    const part = async (a: string, b: string) => Number((await pay(CARL, a, b)).basic_centavos)
    expect(await part('2026-01-01', '2026-01-31')).toBe(1000000)
    expect(await part('2026-02-01', '2026-02-14')).toBe(500000)
    expect((await part('2026-01-01', '2026-01-15')) + (await part('2026-01-16', '2026-01-31'))).toBe(1000000)
  })

  it('only approved advances are deducted, each once, and the rest is carried over', async () => {
    await punch(ANA, '2026-01-05', '07:00', '17:00')
    await punch(ANA, '2026-01-06', '07:00', '17:00')
    await db.exec(`
      insert into cash_advances (worker_id, amount_centavos, requested_at, status) values
        ('${ANA}', 60000, '2026-01-04', 'APPROVED'), ('${ANA}', 99900, '2026-01-04', 'PENDING_REVIEW'), ('${ANA}', 88800, '2026-01-04', 'REJECTED');
      insert into deductions (worker_id, work_date, label, amount_centavos) values ('${ANA}', '2026-01-05', 'Meals', 5000)`)
    expect(await pay(ANA, '2026-01-05', '2026-01-05')).toMatchObject({
      advances_centavos: 60000, deductions_centavos: 5000, net_centavos: 0, carried_out_centavos: 15000,
    })
    await save('2026-01-05', '2026-01-05')
    expect(await pay(ANA, '2026-01-06', '2026-01-06')).toMatchObject({
      advances_centavos: 0, deductions_centavos: 0, carried_in_centavos: 15000, net_centavos: 35000, carried_out_centavos: 0,
    })
  })

  it('no day is paid twice, and only the latest payroll can be undone', async () => {
    await db.exec(`insert into cash_advances (worker_id, amount_centavos, requested_at, status) values ('${ANA}', 100, '2026-01-04', 'APPROVED')`)
    const first = await save('2026-01-01', '2026-01-07')
    await expect(save('2026-01-07', '2026-01-10')).rejects.toThrow(/already paid/)
    const second = await save('2026-01-08', '2026-01-10')
    await expect(db.query('select payroll_undo($1)', [first])).rejects.toThrow(/latest/)
    await db.query('select payroll_undo($1)', [second])
    await db.query('select payroll_undo($1)', [first])
    expect((await pay(ANA, '2026-01-01', '2026-01-07')).advances_centavos).toBe(100)
  })

  it('a debt is never carried into two payrolls: no older period after a newer one', async () => {
    await db.exec(`insert into cash_advances (worker_id, amount_centavos, requested_at, status) values ('${ANA}', 100, '2026-01-04', 'APPROVED')`)
    await save('2026-01-08', '2026-01-10')
    await expect(save('2026-01-01', '2026-01-07')).rejects.toThrow(/later period/)
  })

  it('waits for workers who are still clocked in, but not for a forgotten time-out', async () => {
    const clockIn = (hoursAgo: number) => db.exec(`truncate attendance; insert into attendance (worker_id, type, "timestamp", work_date)
      values ('${ANA}', 'IN', now() - interval '${hoursAgo} hours', ((now() - interval '${hoursAgo} hours') at time zone 'Asia/Manila')::date)`)
    const [{ from, to }] = await rows(`select (farm_today() - 2)::text as from, farm_today()::text as to`)
    await clockIn(1)
    await expect(save(String(from), String(to))).rejects.toThrow(/still clocked in/)
    await clockIn(17)
    await save(String(from), String(to))
  })

  it('refuses to save with waiting records, a missing pay rate, or a future day', async () => {
    await punch(ANA, '2026-01-05', '07:00', '17:00')
    await db.exec(`update attendance set status = 'PENDING_REVIEW'`)
    await expect(save('2026-01-05', '2026-01-05')).rejects.toThrow(/2 waiting records/)
    await db.exec(`update attendance set status = 'APPROVED'; delete from worker_pay where worker_id = '${ANA}'`)
    await expect(save('2026-01-05', '2026-01-05')).rejects.toThrow(/pay rate first: Ana/)
    await expect(save('2026-01-05', '2999-01-01')).rejects.toThrow(/future/)
  })
})
