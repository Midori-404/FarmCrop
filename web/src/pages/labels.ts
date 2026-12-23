// English labels for the codes in the database. Show them with t().
export const PAY_TYPES = { DAILY: 'per day', PIECE: 'per piece', MONTHLY: 'per month' } as const
export const STATES = { present: 'Present', late: 'Late', absent: 'Absent', not_yet: 'Not in yet' } as const
export const STATUSES: Record<string, string> = {
  OK: 'OK', PENDING_REVIEW: 'Needs review', APPROVED: 'Approved', REJECTED: 'Rejected', DONE: 'Done', MISSED: 'Missed',
}
export const SOURCES: Record<string, string> = { CAMERA: 'Phone', MANUAL: 'MANUAL', WEBSITE: 'Website – location approximate' }
export const ALERTS = {
  absent: 'Absent', review: 'Waiting for your approval', missed_check: 'Missed photo check', target: 'Target not reached',
} as const
