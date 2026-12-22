import type { Point } from './types'

/** A region to keep routes out of. It lives in this browser; the server only receives the corners. */
export interface Zone {
  id: number
  corners: Point[]
  enabled: boolean
}

export const MAX_ZONES = 10
export const MAX_CORNERS = 50
const KEY = 'route.zones'

export function loadZones(): Zone[] {
  try {
    const stored = JSON.parse(localStorage.getItem(KEY) ?? '[]')
    return Array.isArray(stored) ? stored.filter((z) => z?.corners?.length >= 3) : []
  } catch {
    return []
  }
}

export const saveZones = (zones: Zone[]) => localStorage.setItem(KEY, JSON.stringify(zones))

export const activeAreas = (zones: Zone[]): Point[][] => zones.filter((z) => z.enabled).map((z) => z.corners)

export function addZone(zones: Zone[], corners: Point[]): Zone[] {
  const id = Math.max(0, ...zones.map((z) => z.id)) + 1
  return [...zones, { id, corners, enabled: true }]
}

/** Turns on exactly the areas a stored route was computed with, keeping the other zones, switched off. */
export function showAreas(zones: Zone[], areas: Point[][]): Zone[] {
  const wanted = new Set(areas.map((a) => JSON.stringify(a)))
  let result = zones.map((z) => ({ ...z, enabled: wanted.delete(JSON.stringify(z.corners)) }))
  for (const area of wanted) result = addZone(result, JSON.parse(area))
  return result
}
