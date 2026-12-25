import { Client } from '@stomp/stompjs'
import { useEffect, useRef, useState } from 'react'
import { wsUrl } from './api'

interface LiveHint {
  queueId: string
  revision: number
  status?: string
}

interface UseLiveQueueOptions {
  queueId: string | null
  token?: string | null
  subscribePrivate?: boolean
  onRefreshNeeded: () => void
  currentRevision: number
}

export function useLiveQueue({
  queueId,
  token,
  subscribePrivate = false,
  onRefreshNeeded,
  currentRevision,
}: UseLiveQueueOptions) {
  const [connected, setConnected] = useState(false)
  const [lastUpdated, setLastUpdated] = useState<string>(() => formatTime(new Date()))
  const revRef = useRef(currentRevision)
  const refreshRef = useRef(onRefreshNeeded)

  revRef.current = currentRevision
  refreshRef.current = onRefreshNeeded

  const markUpdated = () => setLastUpdated(formatTime(new Date()))

  useEffect(() => {
    if (!queueId) {
      setConnected(false)
      return
    }

    let active = true
    let pollTimer: number | null = null

    const startPolling = () => {
      if (pollTimer !== null) return
      pollTimer = window.setInterval(() => {
        if (!active) return
        refreshRef.current()
        markUpdated()
      }, 15_000)
    }

    const stopPolling = () => {
      if (pollTimer !== null) {
        window.clearInterval(pollTimer)
        pollTimer = null
      }
    }

    const handleHint = (body: string) => {
      try {
        const hint = JSON.parse(body) as LiveHint
        // Ignore events older than or equal to current snapshot
        if (typeof hint.revision === 'number' && hint.revision <= revRef.current) {
          return
        }
        refreshRef.current()
        markUpdated()
      } catch {
        refreshRef.current()
        markUpdated()
      }
    }

    const client = new Client({
      brokerURL: wsUrl(),
      reconnectDelay: 3000,
      connectHeaders: token ? { Authorization: `Bearer ${token}` } : {},
      onConnect: () => {
        if (!active) return
        setConnected(true)
        stopPolling()
        // Always fetch a fresh snapshot on connect / reconnect
        refreshRef.current()
        markUpdated()

        client.subscribe(`/topic/queues/${queueId}/board`, (msg) => handleHint(msg.body))
        if (subscribePrivate && token) {
          client.subscribe('/user/queue/tickets', (msg) => handleHint(msg.body))
        }
      },
      onDisconnect: () => {
        if (!active) return
        setConnected(false)
        startPolling()
      },
      onWebSocketClose: () => {
        if (!active) return
        setConnected(false)
        startPolling()
      },
      onStompError: () => {
        if (!active) return
        setConnected(false)
        startPolling()
      },
    })

    // Start fallback polling immediately if socket takes a while or fails
    client.activate()
    const fallbackStart = window.setTimeout(() => {
      if (active && !client.connected) {
        startPolling()
      }
    }, 2500)

    return () => {
      active = false
      window.clearTimeout(fallbackStart)
      stopPolling()
      client.deactivate()
    }
  }, [queueId, token, subscribePrivate])

  return { connected, lastUpdated, markUpdated }
}

function formatTime(d: Date): string {
  return d.toLocaleTimeString('en-GB', { hour12: false })
}
