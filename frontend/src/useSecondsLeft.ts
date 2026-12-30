import { useEffect, useState } from 'react'

/**
 * Seconds until a server deadline, corrected for a wrong device clock. Null without a deadline.
 * `serverTime` must come from the same response as `deadline`.
 */
export function useSecondsLeft(deadline: string | null, serverTime: string | null): number | null {
  const [left, setLeft] = useState<number | null>(null)

  useEffect(() => {
    if (!deadline || !serverTime) {
      setLeft(null)
      return
    }
    const offset = Date.parse(serverTime) - Date.now()
    const tick = () =>
      setLeft(Math.max(0, Math.ceil((Date.parse(deadline) - (Date.now() + offset)) / 1000)))
    tick()
    const timer = window.setInterval(tick, 500)
    return () => window.clearInterval(timer)
  }, [deadline, serverTime])

  return left
}
