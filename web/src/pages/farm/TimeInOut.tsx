import { useEffect, useRef, useState } from 'react'
import { supabase } from '../../supabase.ts'
import { nextPunch, ok, time, uploadPhoto, useAction, useLoad } from '../../lib.ts'
import { t } from '../../i18n.ts'
import type { Punch, Worker } from '../../types.ts'
import { ErrorText, loadActiveWorkers, Photo } from '../ui.tsx'

/** The worker's last punch in the day before `at`, to know if IN or OUT comes next. */
export async function lastPunch(worker: Worker, at = new Date()) {
  const since = new Date(at.getTime() - 86_400_000).toISOString()
  const found = await ok<Punch[]>(supabase.from('attendance').select('*').eq('worker_id', worker.id).neq('status', 'REJECTED')
    .gte('timestamp', since).lte('timestamp', at.toISOString()).order('timestamp', { ascending: false }).limit(1))
  return found[0] ?? null
}

/** On a PC this is only approximate, so no position is not an error here. */
const position = () => new Promise<GeolocationCoordinates | undefined>((done) =>
  navigator.geolocation.getCurrentPosition((p) => done(p.coords), () => done(undefined), { timeout: 10_000, maximumAge: 60_000 }))

function Camera({ worker, onDone }: { worker: Worker; onDone: (message?: string) => void }) {
  const video = useRef<HTMLVideoElement>(null)
  const [ready, setReady] = useState(false)
  const [cameraError, setCameraError] = useState('')
  const last = useLoad(() => lastPunch(worker))
  const action = useAction()

  useEffect(() => {
    let stream: MediaStream | undefined
    let closed = false
    navigator.mediaDevices.getUserMedia({ video: { facingMode: 'user' } }).then((s) => {
      stream = s
      if (closed) return s.getTracks().forEach((track) => track.stop())
      video.current!.srcObject = s
    }).catch(() => setCameraError('The camera cannot be opened. Allow it in the browser, or use the manual log.'))
    return () => {
      closed = true
      stream?.getTracks().forEach((track) => track.stop())
    }
  }, [])

  const next = nextPunch(last.data)
  async function save() {
    const now = new Date()
    if (await action.run(async () => {
      const [photo_path, at] = await Promise.all([uploadPhoto(video.current!, 'attendance'), position()])
      await ok(supabase.from('attendance').insert({
        worker_id: worker.id, ...nextPunch(last.data, now), timestamp: now.toISOString(), photo_path, source: 'WEBSITE',
        latitude: at?.latitude ?? null, longitude: at?.longitude ?? null, accuracy_meters: at?.accuracy ?? null,
      }))
    })) onDone(`${worker.name} – ${next.type === 'IN' ? t('TIME IN') : t('TIME OUT')} – ${time(now.toISOString())} ✅`)
  }

  return (
    <div className="panel">
      <h2>{worker.name}</h2>
      <video ref={video} autoPlay playsInline muted onPlaying={() => setReady(true)} className="camera" />
      <ErrorText>{cameraError || last.error || action.error}</ErrorText>
      <button className="big-button" disabled={!ready || action.busy || last.data === undefined} onClick={save}>
        {action.busy ? t('Saving…') : next.type === 'IN' ? t('TIME IN') : t('TIME OUT')}
      </button>
      <button onClick={() => onDone()}>{t('Cancel')}</button>
    </div>
  )
}

export default function TimeInOut() {
  const { data: workers, error } = useLoad(loadActiveWorkers)
  const [chosen, setChosen] = useState<Worker>()
  const [message, setMessage] = useState<string>()
  if (chosen) return <Camera worker={chosen} onDone={(m) => { setMessage(m); setChosen(undefined) }} />
  return (
    <>
      <ErrorText>{error}</ErrorText>
      {message && <p role="status" className="success">{message}</p>}
      <p className="muted">{t('Tap your photo.')} {t('Website – location approximate')}</p>
      <div className="tiles">
        {workers?.map((w) => (
          <div key={w.id} className="tile">
            <Photo path={w.photo_path} label={w.name} />
            <button onClick={() => { setMessage(undefined); setChosen(w) }}>{w.name}</button>
          </div>
        ))}
      </div>
    </>
  )
}
