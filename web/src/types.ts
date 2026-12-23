// Rows of the online database (see supabase/migrations).
export type Worker = { id: string; name: string; job: string; photo_path: string | null; active: boolean }
export type PayType = 'DAILY' | 'PIECE' | 'MONTHLY'
export type WorkerPay = { worker_id: string; pay_type: PayType; rate_centavos: number; piece_unit: string | null }
export type Spot = { id: string; name: string; latitude: number; longitude: number; radius_meters: number; active: boolean }
export type Punch = {
  id: string; worker_id: string; type: 'IN' | 'OUT'; timestamp: string; work_date: string; photo_path: string | null
  latitude: number | null; longitude: number | null; accuracy_meters: number | null
  source: 'CAMERA' | 'MANUAL' | 'WEBSITE'; manual_reason: string | null; flag_reason: string | null
  spot_id: string | null; status: 'OK' | 'PENDING_REVIEW' | 'APPROVED' | 'REJECTED'
}
export type Day = {
  work_date: string; worker_id: string; name: string; job: string; photo_path: string | null
  state: 'present' | 'late' | 'absent' | 'not_yet'; first_in: string | null; last_out: string | null; minutes: number
  clocked_in: boolean; needs_review: boolean; spots: string | null; flags: string | null
}
export type Approval = {
  kind: string; id: string; worker_name: string; at: string; title: string; detail: string | null
  photo_path: string | null; before_photo_path: string | null; amount_centavos: number | null
}
export type Alert = { kind: 'absent' | 'review' | 'missed_check' | 'target'; alert_key: string; who: string; detail: string | null }
export type PhotoCheck = { id: string; worker_id: string; scheduled_at: string; responded_at: string | null; photo_path: string | null; status: string; flag_reason: string | null }
export type Task = {
  id: string; work_date: string; title: string; unit: string | null; target: number | null
  spot_id: string | null; assigned_worker_ids: string[]
}
export type Progress = {
  id: string; task_id: string; worker_id: string; amount_done: number | null; status: string
  before_photo_path: string | null; after_photo_path: string | null; flag_reason: string | null
}
export type Advance = { id: string; worker_id: string; amount_centavos: number; reason: string | null; requested_at: string; status: string; deducted_in_payslip_id: string | null }
export type Deduction = { id: string; worker_id: string; work_date: string; label: string; amount_centavos: number; deducted_in_payslip_id: string | null }
export type Payroll = { id: string; from_day: string; to_day: string }
export type PayLine = {
  worker_id: string; worker_name: string; job: string; pay_type: PayType | null; rate_centavos: number; piece_unit: string | null
  days: number; output: number; overtime_minutes: number; basic_centavos: number; overtime_centavos: number
  advances_centavos: number; deductions_centavos: number; carried_in_centavos: number
  net_centavos: number; carried_out_centavos: number
}
export type Preview = PayLine & { no_time_out: number; other_output: string | null }
export type Payslip = PayLine & { id: string; payroll_id: string }
export type Settings = {
  work_start: string; work_end: string; grace_minutes: number; absent_alert_at: string; checks_per_day: number
  check_limit_minutes: number; half_day_max_minutes: number; overtime_percent: number; caretaker_pin: string | null
}
