import { describe, expect, it } from 'vitest'
import { distance, duration, itinerary, speed, toGeoJson } from './format'

describe('format', () => {
  it('shows meters below a kilometer and kilometers above', () => {
    expect(distance(850.4, 'en-US')).toBe('850 m')
    expect(distance(12345, 'en-US')).toBe('12.3 km')
    expect(distance(12345, 'pt-BR')).toBe('12,3 km')
  })

  it('shows durations in the largest sensible unit', () => {
    expect(duration(42)).toBe('42 s')
    expect(duration(600)).toBe('10 min')
    expect(duration(3900)).toBe('1 h 05 min')
  })

  it('has no average speed without a duration', () => {
    expect(speed(1000, 0)).toBe('–')
    expect(speed(1000, 60)).toBe('60 km/h')
  })

  it('exports a GeoJSON feature', () => {
    const feature = toGeoJson({ solver: 's', vehicle: 'car', distanceMeters: 1, durationSeconds: 2, path: { type: 'LineString' } })
    expect(feature.geometry).toEqual({ type: 'LineString' })
    expect(feature.properties).toEqual({ solver: 's', vehicle: 'car', distanceMeters: 1, durationSeconds: 2 })
  })
})

describe('itinerary', () => {
  it('adds each leg to the departure time to say when each stop is reached', () => {
    const leg = { distanceMeters: 1000, durationSeconds: 600 }
    const stops = itinerary('2026-01-01T12:00:00Z', [leg, leg])

    expect(stops.map((s) => s.arrival.toISOString())).toEqual(['2026-01-01T12:00:00.000Z', '2026-01-01T12:10:00.000Z', '2026-01-01T12:20:00.000Z'])
    expect(stops[0].leg).toBeUndefined()
  })
})
