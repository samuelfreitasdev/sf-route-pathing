import { describe, expect, it } from 'vitest'
import { activeAreas, addZone, showAreas } from './zones'

const triangle = (latitude: number) => [
  { latitude, longitude: -38.5 },
  { latitude, longitude: -38.4 },
  { latitude: latitude + 0.1, longitude: -38.4 },
]

describe('zones', () => {
  it('sends only the areas that are switched on', () => {
    const zones = addZone(addZone([], triangle(1)), triangle(2))
    zones[0].enabled = false

    expect(activeAreas(zones)).toEqual([triangle(2)])
    expect(zones.map((z) => z.id)).toEqual([1, 2])
  })

  it('switches on the areas of a stored route, adding the ones it does not know', () => {
    const zones = showAreas(addZone([], triangle(1)), [triangle(3)])

    expect(activeAreas(zones)).toEqual([triangle(3)])
    expect(zones).toHaveLength(2)
  })
})
