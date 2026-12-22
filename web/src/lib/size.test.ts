import { describe, expect, it } from 'vitest'
import { sizeLabel, validSize } from './size'

describe('vehicle measures', () => {
  it('keeps only what the server accepts', () => {
    expect(validSize('truck', { heightMeters: 3.2, widthMeters: '', weightTons: 500 })).toEqual({ heightMeters: 3.2 })
    expect(validSize('motorcycle', { heightMeters: 2 })).toEqual({})
  })

  it('writes the informed measures', () => {
    expect(sizeLabel({ heightMeters: 3.2, weightTons: 8 }, 'pt-BR')).toBe('↕ 3,2 m · 8 t')
    expect(sizeLabel({}, 'en')).toBe('')
  })
})
