import { beforeAll, beforeEach, describe, expect, it, vi } from 'vitest'
import { fireEvent, render, screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter } from 'react-router-dom'
import App from '../App.tsx'
import { ADMIN_SECTIONS } from '../pages/AdminPage.tsx'
import { addDays, hashPin, today } from '../lib.ts'
import { newDatabase, runMigrations } from './database.ts'
import { fakeSupabase } from './fakeSupabase.ts'

// Every page, clicked through against the real SQL files and security rules.
const mock = vi.hoisted(() => ({ supabase: {} as Record<string, unknown> }))
vi.mock('../supabase.ts', () => mock)
const db = newDatabase()
const login = { role: 'owner' as 'owner' | 'farm' }
Object.assign(mock.supabase, fakeSupabase(db, login), {
  auth: {
    onAuthStateChange(cb: (e: string, s: unknown) => void) {
      cb('INITIAL_SESSION', { user: { app_metadata: { role: login.role } } })
      return { data: { subscription: { unsubscribe() {} } } }
    },
  },
})

const ANA = '00000000-0000-4000-8000-000000000001'
const yesterday = addDays(today(), -1)
beforeAll(() => runMigrations(db), 60_000)
beforeEach(async () => {
  await db.exec(`truncate workers, spots, tasks, payrolls cascade; update settings set caretaker_pin = null, grace_minutes = 15;
    insert into workers (id, name, job, created_at) values ('${ANA}', 'Ana', 'Harvester', '2025-01-01');
    insert into worker_pay values ('${ANA}', 'DAILY', 50000, null)`)
})

function open(role: typeof login.role, path: string) {
  login.role = role
  render(<MemoryRouter initialEntries={[path]}><App /></MemoryRouter>)
}
const rows = async (sql: string) => (await db.query<Record<string, unknown>>(sql)).rows
const user = userEvent.setup()
const fill = async (label: string | RegExp, text: string) => {
  const input = await screen.findByLabelText(label)
  await user.clear(input)
  await user.type(input, text)
}
const click = async (name: string | RegExp) => user.click(await screen.findByRole('button', { name }))
const choose = async (label: string, option: string) => {
  await screen.findByRole('option', { name: option })
  await user.selectOptions(screen.getByLabelText(label), option)
}
const workedYesterday = () => db.exec(`insert into attendance (worker_id, type, "timestamp", work_date) values
  ('${ANA}', 'IN', '${yesterday}T07:00+08', '${yesterday}'), ('${ANA}', 'OUT', '${yesterday}T17:00+08', '${yesterday}')`)

describe('Admin pages', () => {
  it.each(ADMIN_SECTIONS.map((s) => [s.slug, s.name]))('%s opens without an error', async (slug, name) => {
    open('owner', `/admin/${slug}`)
    expect(await screen.findByRole('heading', { level: 1, name })).toBeInTheDocument()
    await new Promise((r) => setTimeout(r, 100))
    expect(screen.queryByRole('alert')).toBeNull()
  })

  it('adds, edits and archives a worker', async () => {
    open('owner', '/admin/workers')
    await click('Add worker')
    await fill('Name', 'Ben')
    await fill('Job', 'Picker')
    await user.selectOptions(screen.getByLabelText('Pay type'), 'PIECE')
    await fill('Rate in pesos', '3.35')
    await fill(/Piece unit/, 'kg')
    await click('Save')
    const row = (await screen.findByText('Ben')).closest('tr')!
    await waitFor(() => expect(row).toHaveTextContent('₱3.35 per piece / kg'))
    await user.click(within(row).getByRole('button', { name: 'Edit' }))
    await fill('Name', 'Benjie')
    await click('Save')
    await user.click(within((await screen.findByText('Benjie')).closest('tr')!).getByRole('button', { name: 'Archive' }))
    await screen.findByText(/archived/)
    expect(await rows(`select name, active, rate_centavos, pay_type from workers join worker_pay on worker_id = id where name like 'Ben%'`))
      .toEqual([{ name: 'Benjie', active: false, rate_centavos: 335, pay_type: 'PIECE' }])
  })

  it('adds and removes a spot', async () => {
    open('owner', '/admin/spots')
    await fill('Name', 'Farmhouse')
    await fill('Latitude', '14.123456')
    await fill('Longitude', '121.5')
    await click('Save')
    expect(await screen.findByText('14.123456, 121.500000')).toBeInTheDocument()
    await click('Remove')
    await waitFor(async () => expect(await rows('select active from spots')).toEqual([{ active: false }]))
  })

  it('approves a manual log', async () => {
    await db.exec(`insert into attendance (worker_id, type, "timestamp", work_date, source, manual_reason, status)
      values ('${ANA}', 'IN', now(), '${today()}', 'MANUAL', 'Forgot', 'PENDING_REVIEW')`)
    open('owner', '/admin/approvals')
    expect(await screen.findByText('Forgot')).toBeInTheDocument()
    await click('Approve')
    expect(await screen.findByText('Nothing is waiting.')).toBeInTheDocument()
    expect(await rows('select status from attendance')).toEqual([{ status: 'APPROVED' }])
  })

  it('creates a task for one worker', async () => {
    open('owner', '/admin/tasks')
    await fill('Task', 'Weeding')
    await fill('Target', '10')
    await fill(/Unit/, 'rows')
    await user.click(await screen.findByRole('checkbox', { name: 'Ana' }))
    await click('Save')
    expect(await screen.findByRole('heading', { name: 'Weeding' })).toBeInTheDocument()
    expect(await rows('select target, unit, assigned_worker_ids from tasks')).toEqual([{ target: 10, unit: 'rows', assigned_worker_ids: [ANA] }])
  })

  it('adds a deduction, saves the payroll, shows the payslip and undoes it', async () => {
    await workedYesterday()
    open('owner', '/admin/advances')
    await choose('Worker', 'Ana')
    await fill(/What for/, 'Meals')
    await fill('Amount in pesos', '50.25')
    await click('Add deduction')
    await screen.findByText('₱50.25')
    await user.click(screen.getByRole('link', { name: 'Payroll & payslips' }))
    expect(await screen.findByText('₱449.75')).toBeInTheDocument()
    await click('Save payroll')
    expect(await screen.findByText('Received by')).toBeInTheDocument()
    expect(screen.getByText('₱449.75')).toBeInTheDocument()
    await click('Undo this payroll')
    await screen.findByRole('button', { name: 'Save payroll' })
    expect(await rows('select * from payslips')).toEqual([])
  })

  it('shows why a payroll cannot be saved', async () => {
    await workedYesterday()
    await db.exec(`update attendance set status = 'PENDING_REVIEW'`)
    open('owner', '/admin/payroll')
    await screen.findByText('Ana')
    await click('Save payroll')
    expect(await screen.findByRole('alert')).toHaveTextContent('Approve or reject the 2 waiting records')
  })

  it('report and history show the day worked', async () => {
    await workedYesterday()
    open('owner', '/admin/history')
    const row = (await screen.findByText(yesterday)).closest('tr')!
    expect(row).toHaveTextContent(/Ana.*Present.*7:00.*5:00.*10:00/i)
  })
})

describe('Farm pages', () => {
  it('manual log needs the PIN set by the owner, and waits for review', async () => {
    open('owner', '/admin/settings')
    await fill(/caretaker PIN/, '4821')
    await click('Save')
    await screen.findByText('Saved')
    document.body.innerHTML = ''
    open('farm', '/farm/manual')
    await choose('Worker', 'Ana')
    await fill('Time', '00:00')
    await fill('Caretaker PIN', '1111')
    await click('Save')
    expect(await screen.findByRole('alert')).toHaveTextContent('Wrong PIN.')
    await fill('Caretaker PIN', '4821')
    await click('Save')
    await screen.findByRole('status')
    expect(await rows('select type, source, status from attendance')).toEqual([{ type: 'IN', source: 'MANUAL', status: 'PENDING_REVIEW' }])
  })

  it('a time-out forgotten yesterday can still be logged, and is then paid', async () => {
    await db.exec(`update settings set caretaker_pin = null;
      insert into attendance (worker_id, type, "timestamp", work_date) values ('${ANA}', 'IN', '${yesterday}T07:00+08', '${yesterday}')`)
    await db.query(`update settings set caretaker_pin = $1`, [await hashPin('4821')])
    open('farm', '/farm/manual')
    await choose('Worker', 'Ana')
    await user.selectOptions(screen.getByLabelText('Time in or out'), 'OUT')
    fireEvent.change(screen.getByLabelText('Day'), { target: { value: yesterday } })
    fireEvent.change(screen.getByLabelText('Time'), { target: { value: '17:00' } })
    await fill('Caretaker PIN', '4821')
    await click('Save')
    await screen.findByRole('status')
    await db.exec(`update attendance set status = 'APPROVED' where status = 'PENDING_REVIEW'`)
    expect(await rows(`select days, no_time_out from payroll_preview('${yesterday}', '${yesterday}')`)).toEqual([{ days: '1', no_time_out: 0 }])
  })

  it('task progress and advance requests wait for the owner', async () => {
    await db.exec(`insert into tasks (work_date, title, unit, target) values ('${today()}', 'Weeding', 'rows', 5)`)
    open('farm', '/farm/tasks')
    await choose('Worker', 'Ana')
    await fill(/Amount done/, '4.5')
    await click('Save')
    await screen.findByRole('status')
    await user.click(screen.getByRole('link', { name: /Farm/ }))
    await user.click(screen.getByRole('link', { name: /Cash advance/ }))
    await choose('Worker', 'Ana')
    await fill('Amount in pesos', '200')
    await click('Send to the owner')
    await screen.findByRole('status')
    expect(await rows('select kind, amount_centavos from approvals() order by kind')).toEqual([
      { kind: 'cash_advances', amount_centavos: 20000 }, { kind: 'task_progress', amount_centavos: null },
    ])
  })

  it('time in lists the active workers', async () => {
    open('farm', '/farm/time')
    expect(await screen.findByRole('button', { name: 'Ana' })).toBeInTheDocument()
  })
})
