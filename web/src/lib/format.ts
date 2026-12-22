export function distance(meters: number, locale: string): string {
  if (meters < 1000) return `${Math.round(meters)} m`
  const km = meters / 1000
  return `${km.toLocaleString(locale, { maximumFractionDigits: km < 100 ? 1 : 0 })} km`
}

export function duration(seconds: number): string {
  if (seconds < 60) return `${Math.round(seconds)} s`
  const minutes = Math.round(seconds / 60)
  if (minutes < 60) return `${minutes} min`
  return `${Math.floor(minutes / 60)} h ${String(minutes % 60).padStart(2, '0')} min`
}

export function speed(meters: number, seconds: number): string {
  return seconds > 0 ? `${Math.round((meters / seconds) * 3.6)} km/h` : '–'
}

/** The route as a GeoJSON document that other map tools open. */
export function toGeoJson(route: { solver: string; vehicle: string; distanceMeters: number; durationSeconds: number; path: unknown }) {
  const { path, ...properties } = route
  return { type: 'Feature', properties, geometry: path }
}

export interface Stop {
  /** When the vehicle gets there, leaving at the moment the route was computed. */
  arrival: Date
  /** Distance and time from the previous stop; absent on the first one. */
  leg?: { distanceMeters: number; durationSeconds: number }
}

export function itinerary(departure: string, legs: { distanceMeters: number; durationSeconds: number }[]): Stop[] {
  let time = new Date(departure).getTime()
  const stops: Stop[] = [{ arrival: new Date(time) }]
  for (const leg of legs) {
    time += leg.durationSeconds * 1000
    stops.push({ arrival: new Date(time), leg })
  }
  return stops
}

export function downloadGeoJson(route: Parameters<typeof toGeoJson>[0] & { id: string }) {
  const blob = new Blob([JSON.stringify(toGeoJson(route))], { type: 'application/geo+json' })
  const link = Object.assign(document.createElement('a'), { href: URL.createObjectURL(blob), download: `route-${route.id}.geojson` })
  link.click()
  URL.revokeObjectURL(link.href)
}
