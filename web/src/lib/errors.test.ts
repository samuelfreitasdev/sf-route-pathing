import { describe, expect, it } from 'vitest'
import { explain } from './errors'

describe('server messages', () => {
  it('are told in Portuguese, keeping their numbers and names', () => {
    expect(explain('no route was found for leg 3', 'pt')).toBe('nenhuma rota encontrada no trecho 3')
    expect(explain("solver 'pgrouting' cannot answer now", 'pt')).toBe('o solver pgrouting não pode responder agora')
  })

  it('stay as written in English, or when unknown', () => {
    expect(explain('no route was found for leg 3', 'en')).toBe('no route was found for leg 3')
    expect(explain('Bad Gateway', 'pt')).toBe('Bad Gateway')
  })
})
