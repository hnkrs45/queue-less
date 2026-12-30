const IST = 'Asia/Kolkata'

/** Date and time at the campus, whatever the device's own time zone. */
export function formatCampusTime(iso: string): string {
  return new Date(iso).toLocaleString('en-IN', { timeZone: IST, dateStyle: 'medium', timeStyle: 'medium' })
}

/** Today's date at the campus, as YYYY-MM-DD. */
export function campusToday(): string {
  return new Date().toLocaleDateString('en-CA', { timeZone: IST })
}

export function minutesAndSeconds(totalSeconds: number): string {
  return `${Math.floor(totalSeconds / 60)}:${String(totalSeconds % 60).padStart(2, '0')}`
}
