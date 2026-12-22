import type { Calibration, Point, RouteJob, SolvedRoute, SolverInfo, Track, Vehicle, VehicleSize } from './types'

export class ApiError extends Error {
  constructor(
    readonly status: number,
    message: string,
  ) {
    super(message)
  }
}

const KEY = 'route.apiKey'
export const apiKey = {
  get: () => localStorage.getItem(KEY) ?? '',
  set: (value: string) => localStorage.setItem(KEY, value.trim()),
}

async function call(path: string, init: RequestInit = {}): Promise<Response> {
  const response = await fetch(`/api/v1${path}`, {
    ...init,
    headers: { 'Content-Type': 'application/json', 'X-API-Key': apiKey.get(), ...init.headers },
  })
  if (!response.ok) {
    const problem = await response.json().catch(() => null)
    throw new ApiError(response.status, problem?.detail ?? response.statusText)
  }
  return response
}

export interface RouteBody {
  points: Point[]
  vehicle: Vehicle
  solvers: string[]
  avoid: Point[][]
  departureTime?: string
  size: VehicleSize
}

export const api = {
  tracks: async (): Promise<Track[]> => (await (await call('/tracks')).json()).tracks,
  track: async (id: string): Promise<Track> => (await call(`/tracks/${id}`)).json(),
  importTrack: async (file: File, vehicle: Vehicle): Promise<Track> => {
    const query = new URLSearchParams({ vehicle, name: file.name })
    const headers = { 'Content-Type': 'application/octet-stream' }
    return (await call(`/tracks/imports?${query}`, { method: 'POST', body: file, headers })).json()
  },
  deleteTrack: async (id: string): Promise<void> => {
    await call(`/tracks/${id}`, { method: 'DELETE' })
  },
  calibrations: async (): Promise<Calibration[]> => (await (await call('/calibrations')).json()).calibrations,
  calibrate: async (): Promise<Calibration> => (await call('/calibrations', { method: 'POST' })).json(),
  removeCalibration: async (version: number): Promise<void> => {
    await call(`/calibrations/${version}`, { method: 'DELETE' })
  },
  solvers: async (): Promise<SolverInfo[]> => (await call('/solvers')).json(),
  calculate: async (body: RouteBody): Promise<SolvedRoute[]> =>
    (await (await call('/routes', { method: 'POST', body: JSON.stringify(body) })).json()).routes,
  history: async (): Promise<SolvedRoute[]> => (await (await call('/routes?limit=30')).json()).routes,
  submit: async (body: RouteBody): Promise<RouteJob> =>
    (await call('/route-jobs', { method: 'POST', body: JSON.stringify(body) })).json(),
  cancel: async (id: string): Promise<void> => {
    await call(`/route-jobs/${id}`, { method: 'DELETE' })
  },
  /** Follows the job's server-sent events. fetch is used because EventSource cannot send the key. */
  follow: async (id: string, onChange: (job: RouteJob) => void, signal?: AbortSignal): Promise<void> => {
    const response = await call(`/route-jobs/${id}/events`, { signal, headers: { Accept: 'text/event-stream' } })
    const reader = response.body!.pipeThrough(new TextDecoderStream()).getReader()
    let buffer = ''
    for (;;) {
      const { value, done } = await reader.read()
      if (done) return
      buffer += value
      const events = buffer.split('\n\n')
      buffer = events.pop()!
      for (const event of events) {
        const data = event
          .split('\n')
          .filter((line) => line.startsWith('data:'))
          .map((line) => line.slice(5))
          .join('\n')
        if (data) onChange(JSON.parse(data))
      }
    }
  },
}
