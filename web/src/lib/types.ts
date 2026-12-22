export interface Point {
  latitude: number
  longitude: number
}

export type Vehicle = 'car' | 'motorcycle' | 'truck'

export interface VehicleSize {
  heightMeters?: number | null
  widthMeters?: number | null
  weightTons?: number | null
}

export interface Leg {
  distanceMeters: number
  durationSeconds: number
}

export interface SolvedRoute {
  id: string
  solver: string
  distanceMeters: number
  durationSeconds: number
  path: { type: 'LineString'; coordinates: [number, number][] }
  legs: Leg[]
  vehicle: Vehicle
  points: Point[]
  avoid: Point[][]
  size: VehicleSize
  createdAt: string
}

export type JobStatus = 'QUEUED' | 'RUNNING' | 'DONE' | 'FAILED' | 'CANCELLED'

export interface RouteJob {
  id: string
  status: JobStatus
  attempts: number
  error: string | null
  routes: SolvedRoute[]
}

export interface SolverInfo {
  name: string
  vehicles: Vehicle[]
  avoidsAreas: boolean
}

export type TrackStatus = 'OPEN' | 'COMPLETED' | 'MATCHING' | 'MATCHED' | 'FAILED'

export interface Track {
  id: string
  name: string
  vehicle: Vehicle
  size: VehicleSize
  status: TrackStatus
  createdAt: string
  points: number
  rejected: Record<string, number>
  error: string | null
  match: { distanceMeters: number; onRoadShare: number; path: { coordinates: [number, number][] } } | null
  /** Only when one recording is asked for. */
  positions: Point[] | null
}

export interface Calibration {
  version: number
  createdAt: string
  segments: number
  observations: number
}
