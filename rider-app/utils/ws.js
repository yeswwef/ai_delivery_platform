export function createRiderSocket(riderId, onMessage) {
  if (!riderId) return null
  const proto = location.protocol === 'https:' ? 'wss' : 'ws'
  const url = `${proto}://${location.host}/ws/rider/${riderId}`
  let ws = null
  let timer = null
  let closed = false

  const connect = () => {
    if (closed) return
    try {
      ws = new WebSocket(url)
      ws.onmessage = (evt) => {
        try {
          const data = JSON.parse(evt.data || '{}')
          onMessage && onMessage(data)
        } catch (e) {}
      }
      ws.onclose = () => { if (!closed) timer = setTimeout(connect, 5000) }
      ws.onerror = () => { try { ws.close() } catch (e) {} }
    } catch (e) {
      if (!closed) timer = setTimeout(connect, 5000)
    }
  }
  connect()

  return {
    close() {
      closed = true
      if (timer) clearTimeout(timer)
      try { ws && ws.close() } catch (e) {}
    }
  }
}
