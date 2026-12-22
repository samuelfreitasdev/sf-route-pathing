<script setup lang="ts">
import L from 'leaflet'
import { onBeforeUnmount, onMounted, ref, watch } from 'vue'
import type { Point, SolvedRoute, Track } from '../lib/types'
import type { Zone } from '../lib/zones'

const props = defineProps<{
  points: Point[]
  routes: SolvedRoute[]
  active: string | null
  colors: Record<string, string>
  zones: Zone[]
  /** Corners of the zone being drawn, or null when not drawing. */
  draft: Point[] | null
  /** Road theme: a dark edge under the line instead of glow, and the results on the right. */
  road: boolean
  /** The recording on screen: its readings as dots and, once matched, the streets it went through. */
  track: Track | null
}>()
const emit = defineEmits<{ add: [point: Point]; move: [index: number, point: Point]; closeZone: [] }>()

const element = ref<HTMLElement>()
let map: L.Map
let observer: ResizeObserver
const markers = L.layerGroup()
const lines = L.layerGroup()
const areas = L.layerGroup()
const sketch = L.layerGroup()
const recording = L.layerGroup()
let dots: L.Renderer

const toPoint = (position: L.LatLng): Point => ({ latitude: +position.lat.toFixed(6), longitude: +position.lng.toFixed(6) })
const position = (p: Point): L.LatLngTuple => [p.latitude, p.longitude]

function drawMarkers() {
  markers.clearLayers()
  props.points.forEach((point, index) => {
    const icon = L.divIcon({ className: 'route-marker', html: String(index + 1), iconSize: [28, 28] })
    const marker = L.marker(position(point), { icon, draggable: true, keyboard: true })
    marker.on('dragend', () => emit('move', index, toPoint(marker.getLatLng())))
    markers.addLayer(marker)
  })
}

function drawZones() {
  areas.clearLayers()
  for (const zone of props.zones) {
    areas.addLayer(
      L.polygon(zone.corners.map(position), {
        color: zone.enabled ? '#fb5779' : '#8a93a8',
        weight: 2,
        dashArray: '6 6',
        fillOpacity: zone.enabled ? 0.18 : 0.05,
        interactive: false,
      }),
    )
  }
}

function drawSketch() {
  sketch.clearLayers()
  if (!props.draft?.length) return
  sketch.addLayer(L.polygon(props.draft.map(position), { color: '#fb5779', weight: 2, fillOpacity: 0.12, interactive: false }))
  props.draft.forEach((corner, index) => {
    const marker = L.marker(position(corner), { icon: L.divIcon({ className: 'zone-corner', iconSize: [14, 14] }) })
    // clicking the first corner again closes the polygon
    if (index === 0) marker.on('click', () => emit('closeZone'))
    sketch.addLayer(marker)
  })
}

function drawRoutes() {
  lines.clearLayers()
  // the highlighted route is drawn last, on top of the others
  const ordered = [...props.routes].sort((a) => (a.solver === props.active ? 1 : -1))
  for (const route of ordered) {
    const path = route.path.coordinates.map(([lng, lat]) => [lat, lng] as L.LatLngTuple)
    const highlighted = route.solver === props.active
    const line = L.polyline(path, {
      color: props.colors[route.solver],
      weight: highlighted ? 5 : 3,
      opacity: highlighted ? 1 : 0.55,
      dashArray: route.solver === 'haversine' ? '8 8' : undefined,
      className: highlighted && !props.road ? 'route-glow' : undefined,
    })
    if (props.road && highlighted) lines.addLayer(L.polyline(path, { color: '#1f1b16', weight: 9, interactive: false }))
    lines.addLayer(line)
    // small lights running in the direction of travel
    if (highlighted && !props.road && route.solver !== 'haversine') {
      lines.addLayer(L.polyline(path, { color: '#ffffff', weight: 2, className: 'route-flow', interactive: false }))
    }
    const glow = line.getElement() as SVGElement | undefined
    glow?.style.setProperty('color', props.colors[route.solver])
  }
}

function drawTrack() {
  recording.clearLayers()
  const track = props.track
  if (!track) return
  const matched = (track.match?.path.coordinates ?? []).map(([lng, lat]) => [lat, lng] as L.LatLngTuple)
  if (matched.length > 1) {
    recording.addLayer(L.polyline(matched, { color: '#1f1b16', weight: 8, interactive: false }))
    recording.addLayer(L.polyline(matched, { color: props.road ? '#f5a800' : '#34d399', weight: 4, interactive: false }))
  }
  const readings = (track.positions ?? []).map(position)
  // canvas, because a long recording has thousands of dots
  for (const reading of readings) {
    recording.addLayer(L.circleMarker(reading, { renderer: dots, radius: 2.5, color: '#e11d48', weight: 1, fillOpacity: 0.9, interactive: false }))
  }
  if (readings.length > 1) map.fitBounds(L.latLngBounds(readings), { paddingTopLeft: map.getSize().x > 800 ? [420, 60] : [30, 30], paddingBottomRight: [50, 50], maxZoom: 16 })
}

function fit() {
  const positions: L.LatLngTuple[] = [
    ...props.points.map(position),
    ...props.routes.flatMap((r) => r.path.coordinates.map(([lng, lat]) => [lat, lng] as L.LatLngTuple)),
  ]
  if (positions.length < 2) return
  // on wide screens the side panel covers the left and the results cover the bottom
  const wide = map.getSize().x > 800
  const results = props.routes.length > 0
  map.fitBounds(L.latLngBounds(positions), {
    paddingTopLeft: wide ? [420, 90] : [30, 60],
    paddingBottomRight: wide ? [results && props.road ? 380 : 60, results && !props.road ? 260 : 60] : [30, 30],
    maxZoom: 15,
  })
}

onMounted(() => {
  map = L.map(element.value!, { zoomControl: false, doubleClickZoom: false }).setView([-3.745, -38.56], 12)
  L.control.zoom({ position: 'topright' }).addTo(map)
  // the readings go above the lines, without taking their clicks
  const pane = map.createPane('readings')
  pane.style.zIndex = '450'
  pane.style.pointerEvents = 'none'
  dots = L.canvas({ pane: 'readings' })
  L.tileLayer('https://tile.openstreetmap.org/{z}/{x}/{y}.png', {
    maxZoom: 19,
    attribution: '&copy; <a href="https://www.openstreetmap.org/copyright">OpenStreetMap</a> contributors',
  }).addTo(map)
  for (const layer of [areas, lines, recording, sketch, markers]) layer.addTo(map)
  map.on('click', (event) => emit('add', toPoint(event.latlng)))
  observer = new ResizeObserver(() => map.invalidateSize())
  observer.observe(element.value!)
  drawMarkers()
  drawZones()
})

onBeforeUnmount(() => {
  observer.disconnect()
  map.remove()
})

watch(() => props.points, drawMarkers, { deep: true })
watch(() => props.zones, drawZones, { deep: true })
watch(() => props.draft, drawSketch, { deep: true })
watch(() => [props.track, props.road], drawTrack)
watch(() => [props.routes, props.active, props.road, props.colors], drawRoutes)
watch(() => [props.routes, props.road], fit)
</script>

<template>
  <!-- Leaflet adds its own classes to its element, so no class there may change: Vue would erase them -->
  <div class="h-full w-full" :class="{ drawing: draft }">
    <div ref="element" class="h-full w-full" role="application" aria-label="map"></div>
  </div>
</template>
