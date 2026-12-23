import { useState } from 'react'
import { supabase } from '../../supabase.ts'
import { hours, ok, time, today, useLoad } from '../../lib.ts'
import { t, tFlags } from '../../i18n.ts'
import type { Day, Punch } from '../../types.ts'
import { ErrorText, Field, Photo, Table } from '../ui.tsx'
import { SOURCES, STATES, STATUSES } from '../labels.ts'

export default function Report() {
  const [day, setDay] = useState(today())
  const { data, error, reload } = useLoad(async () => {
    const [days, punches] = await Promise.all([
      ok<Day[]>(supabase.rpc('attendance_days', { from_day: day, to_day: day })),
      ok<Punch[]>(supabase.from('attendance').select('*').eq('work_date', day).order('timestamp', { ascending: false })),
    ])
    return { days, punches }
  }, day)
  const count = (state: Day['state']) => data?.days.filter((d) => d.state === state).length ?? 0
  const name = new Map(data?.days.map((d) => [d.worker_id, d.name]))

  return (
    <>
      <h1>{t('Daily report')}</h1>
      <div className="row no-print">
        <Field label={t('Day')}><input type="date" value={day} max={today()} onChange={(e) => e.target.value && setDay(e.target.value)} /></Field>
        <button onClick={reload}>{t('Refresh')}</button>
        <button onClick={() => print()}>{t('Print')}</button>
      </div>
      <ErrorText>{error}</ErrorText>
      <p><strong>{day}</strong> · {t('Present')} {count('present')} · {t('Late')} {count('late')} · {t('Absent')} {count('absent')}</p>
      <Table head={[t('Name'), '', t('Time in'), t('Time out'), t('Hours'), t('Spot'), t('Notes')]}>
        {data?.days.map((d) => (
          <tr key={d.worker_id}>
            <td>{d.name}<br /><span className="muted small">{d.job}</span></td>
            <td><span className={`badge ${d.state}`}>{t(STATES[d.state])}</span></td>
            <td>{time(d.first_in)}</td>
            <td>{d.clocked_in ? t('Still clocked in') : time(d.last_out)}</td>
            <td>{hours(d.minutes)}</td>
            <td>{d.spots}</td>
            <td>{d.needs_review && <strong>{t('Needs review')} </strong>}{tFlags(d.flags)}</td>
          </tr>
        ))}
      </Table>
      <h2>{t('Time-ins and time-outs')}</h2>
      <Table head={['', t('Name'), t('Time'), t('Made with'), t('Status')]}>
        {data?.punches.map((p) => (
          <tr key={p.id}>
            <td><Photo path={p.photo_path} label={name.get(p.worker_id) ?? '?'} /></td>
            <td>{name.get(p.worker_id)}</td>
            <td>{p.type === 'IN' ? t('IN') : t('OUT')} {time(p.timestamp)}</td>
            <td>
              {t(SOURCES[p.source])}
              {p.latitude !== null && <> · <a href={`https://www.openstreetmap.org/?mlat=${p.latitude}&mlon=${p.longitude}#map=18/${p.latitude}/${p.longitude}`} target="_blank" rel="noreferrer">±{Math.round(p.accuracy_meters ?? 0)} m</a></>}
            </td>
            <td>{t(STATUSES[p.status])} {tFlags(p.flag_reason ?? p.manual_reason)}</td>
          </tr>
        ))}
      </Table>
    </>
  )
}
