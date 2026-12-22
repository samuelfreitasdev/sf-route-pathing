import type { Vehicle, VehicleSize } from './types'

/** The measures the server accepts. */
export const SIZE_FIELDS = [
  { name: 'heightMeters', label: 'height', min: 0.5, max: 6, truck: 4 },
  { name: 'widthMeters', label: 'width', min: 0.5, max: 5, truck: 3 },
  { name: 'weightTons', label: 'weight', min: 0.1, max: 100, truck: 18 },
] as const

/** Only what can be sent: empty or out of range fields are left out, and a motorcycle has no measures. */
export function validSize(vehicle: Vehicle, size: Partial<Record<keyof VehicleSize, unknown>> = {}): VehicleSize {
  if (vehicle === 'motorcycle') return {}
  return Object.fromEntries(
    SIZE_FIELDS.flatMap(({ name, min, max }) => {
      const value = size[name]
      return typeof value === 'number' && value >= min && value <= max ? [[name, value]] : []
    }),
  )
}

/** "3.2 m · 2.5 m · 8 t" */
export function sizeLabel(size: VehicleSize, locale: string): string {
  const number = (value: number) => value.toLocaleString(locale)
  return [
    size.heightMeters && `↕ ${number(size.heightMeters)} m`,
    size.widthMeters && `↔ ${number(size.widthMeters)} m`,
    size.weightTons && `${number(size.weightTons)} t`,
  ]
    .filter(Boolean)
    .join(' · ')
}
