export const THEMES = ['neon', 'daylight', 'estrada'] as const
export type Theme = (typeof THEMES)[number]

export const toTheme = (value: string | null): Theme => THEMES.find((theme) => theme === value) ?? 'neon'

/** The color of each solver's line. The road theme draws over a light map, with one accent only. */
export function solverColors(theme: Theme): Record<string, string> {
  return theme === 'estrada'
    ? { graphhopper: '#f5a800', haversine: '#4b5563', pgrouting: '#1f2937' }
    : { graphhopper: '#22d3ee', haversine: '#fbbf24', pgrouting: '#34d399' }
}
