<script setup lang="ts">
import { computed, onMounted, onUnmounted, ref, watch } from 'vue'
import AppIcon from './components/AppIcon.vue'
import ItineraryPanel from './components/ItineraryPanel.vue'
import ResultsPanel from './components/ResultsPanel.vue'
import RouteMap from './components/RouteMap.vue'
import StopList from './components/StopList.vue'
import TrackList from './components/TrackList.vue'
import VehicleSizeFields from './components/VehicleSizeFields.vue'
import ZoneList from './components/ZoneList.vue'
import { api, apiKey, ApiError } from './lib/api'
import { explain } from './lib/errors'
import * as format from './lib/format'
import { language, locale, t, toggleLanguage } from './lib/i18n'
import type { JobStatus, Point, SolvedRoute, SolverInfo, Track, Vehicle, VehicleSize } from './lib/types'
import { validSize } from './lib/size'
import { solverColors, THEMES, toTheme, type Theme } from './lib/themes'
import { activeAreas, addZone, loadZones, MAX_CORNERS, saveZones, showAreas, type Zone } from './lib/zones'

const VEHICLES: Vehicle[] = ['car', 'motorcycle', 'truck']
const corner = ([latitude, longitude]: [number, number]): Point => ({ latitude, longitude })
// every stop is on a street a truck with the default measures can use
const EXAMPLES: Record<'fortaleza' | 'coast' | 'inland', [number, number][]> = {
  fortaleza: [
    [-3.7226, -38.4845],
    [-3.7243, -38.5191],
    [-3.7277, -38.5243],
    [-3.8072, -38.5223],
  ],
  coast: [
    [-3.7299, -38.5247],
    [-3.8914, -38.3919],
    [-4.0347, -38.2467],
    [-4.5611, -37.7689],
  ],
  inland: [
    [-3.7299, -38.5247],
    [-4.9708, -39.0153],
    [-7.2306, -39.3153],
  ],
}
// a block on the way south in the Fortaleza example, so the detour is visible
const EXAMPLE_ZONE: [number, number][] = [
  [-3.757, -38.522],
  [-3.757, -38.498],
  [-3.773, -38.498],
  [-3.773, -38.522],
]

const points = ref<Point[]>([])
const zones = ref<Zone[]>(loadZones())
const draft = ref<Point[] | null>(null)
const vehicle = ref<Vehicle>('car')
/** The measures typed for each kind of vehicle, kept in this browser. */
const sizes = ref<Partial<Record<Vehicle, VehicleSize>>>(JSON.parse(localStorage.getItem('route.sizes') ?? '{}'))
const solvers = ref<SolverInfo[]>([])
const chosen = ref<string[]>(['graphhopper'])
const routes = ref<SolvedRoute[]>([])
const active = ref<string | null>(null)
const history = ref<SolvedRoute[]>([])
const tab = ref<'plan' | 'history' | 'tracks'>('plan')
const track = ref<Track | null>(null)
const background = ref(false)
/** Empty means leaving now. */
const departure = ref('')
const busy = ref(false)
const jobStatus = ref<JobStatus | null>(null)
const jobId = ref<string | null>(null)
const error = ref('')
const online = ref<boolean | null>(null)
const theme = ref(toTheme(localStorage.getItem('route.theme')))
const road = computed(() => theme.value === 'estrada')
const colors = computed(() => solverColors(theme.value))
const keyDialog = ref<HTMLDialogElement>()
const keyInput = ref(apiKey.get())

const areas = computed(() => activeAreas(zones.value))
/** With zones switched on, only the solvers able to avoid them take part. */
const usable = (solver: SolverInfo) => areas.value.length === 0 || solver.avoidsAreas
const selectedSolvers = computed(() => solvers.value.filter((s) => chosen.value.includes(s.name) && usable(s)).map((s) => s.name))
const ready = computed(() => points.value.length >= 2 && selectedSolvers.value.length > 0 && !busy.value && !draft.value)

function applyTheme(value: Theme) {
  theme.value = value
  document.documentElement.dataset.theme = value
  localStorage.setItem('route.theme', value)
}

function fail(cause: unknown) {
  error.value = cause instanceof Error ? cause.message : String(cause)
  if (cause instanceof ApiError && cause.status === 401) keyDialog.value?.showModal()
}

async function connect() {
  try {
    solvers.value = await api.solvers()
    online.value = true
    error.value = ''
  } catch (cause) {
    online.value = false
    fail(cause)
  }
}

function saveKey() {
  apiKey.set(keyInput.value)
  keyDialog.value?.close()
  connect()
}

function show(result: SolvedRoute[]) {
  routes.value = result
  active.value = result[0]?.solver ?? null
}

/** Stops or zones changed, so the drawn route no longer matches them. */
function invalidate() {
  show([])
  error.value = ''
}

function setSize(kind: Vehicle, size: VehicleSize) {
  sizes.value = { ...sizes.value, [kind]: size }
  localStorage.setItem('route.sizes', JSON.stringify(sizes.value))
}

/** A recording file that declares its vehicle also sets the planner to it. */
function adopt(found: Track) {
  if (!Object.values(found.size).some(Boolean)) return
  vehicle.value = found.vehicle
  setSize(found.vehicle, found.size)
}

function setPoints(list: Point[]) {
  points.value = list
  invalidate()
}

/** A click on the map adds a corner while drawing a zone, and a stop otherwise. */
function mapClick(point: Point) {
  if (!draft.value) setPoints([...points.value, point])
  else if (draft.value.length < MAX_CORNERS) draft.value = [...draft.value, point]
}

/** Changing the zones recalculates at once, when there was a route on screen. */
function setZones(list: Zone[]) {
  const hadRoute = routes.value.length > 0
  zones.value = list
  invalidate()
  if (hadRoute) calculate()
}

function finishZone() {
  if (!draft.value || draft.value.length < 3) return
  const corners = draft.value
  draft.value = null
  setZones(addZone(zones.value, corners))
}

function example(name: keyof typeof EXAMPLES) {
  setPoints(EXAMPLES[name].map(corner))
  calculate()
}

async function calculate() {
  if (!ready.value) return
  busy.value = true
  invalidate()
  jobStatus.value = null
  const body = {
    points: points.value,
    vehicle: vehicle.value,
    solvers: selectedSolvers.value,
    avoid: areas.value,
    size: validSize(vehicle.value, sizes.value[vehicle.value]),
    departureTime: departure.value ? new Date(departure.value).toISOString() : undefined,
  }
  try {
    if (!background.value) {
      show(await api.calculate(body))
    } else {
      const job = await api.submit(body)
      jobId.value = job.id
      jobStatus.value = job.status
      await api.follow(job.id, (current) => {
        jobStatus.value = current.status
        if (current.status === 'DONE') show(current.routes)
        if (current.status === 'FAILED') error.value = current.error ?? t('FAILED')
      })
    }
  } catch (cause) {
    fail(cause)
  } finally {
    busy.value = false
    jobId.value = null
  }
}

async function cancel() {
  if (jobId.value) await api.cancel(jobId.value).catch(fail)
}

function openTracks() {
  tab.value = 'tracks'
  show([])
  points.value = []
}

function leaveTracks(next: 'plan' | 'history') {
  track.value = null
  tab.value = next
}

async function openHistory() {
  leaveTracks('history')
  try {
    history.value = await api.history()
  } catch (cause) {
    fail(cause)
  }
}

function replay(route: SolvedRoute) {
  points.value = route.points
  vehicle.value = route.vehicle
  setSize(route.vehicle, route.size)
  zones.value = showAreas(zones.value, route.avoid)
  show([route])
}

const onKey = (event: KeyboardEvent) => {
  if (event.key === 'Escape') draft.value = null
}

watch(zones, saveZones, { deep: true })

onMounted(() => {
  applyTheme(theme.value)
  window.addEventListener('keydown', onKey)
  if (apiKey.get()) connect()
  else keyDialog.value?.showModal()
})
onUnmounted(() => window.removeEventListener('keydown', onKey))
</script>

<template>
  <div class="relative flex h-full flex-col overflow-hidden bg-base-100 md:block">
    <main class="relative isolate min-h-0 flex-1 md:h-full">
      <RouteMap
        :points="points"
        :routes="routes"
        :active="active"
        :colors="colors"
        :road="road"
        :track="track"
        :zones="zones"
        :draft="draft"
        @add="(point) => tab !== 'tracks' && mapClick(point)"
        @move="(index, point) => setPoints(points.map((p, i) => (i === index ? point : p)))"
        @close-zone="finishZone"
      />
    </main>

    <aside class="glass-panel z-[1000] flex flex-col max-md:max-h-[52%] max-md:rounded-b-none md:absolute md:top-3 md:bottom-3 md:left-3 md:w-90">
      <header class="flex items-center gap-3 px-4 pt-3">
        <div class="gradient-fill grid h-10 w-10 place-items-center rounded-field"><AppIcon name="logo" class="!h-6 !w-6" /></div>
        <div class="flex-1">
          <h1 class="leading-tight font-bold tracking-wide"><span class="gradient-text">SF Route</span> Pathing</h1>
          <p class="flex items-center gap-1.5 text-xs opacity-70" role="status">
            <span class="h-1.5 w-1.5 rounded-full" :class="online ? 'bg-success shadow-[0_0_8px_var(--color-success)]' : 'bg-error'"></span>
            {{ online ? t('online') : t('offline') }}
          </p>
        </div>
        <button class="btn btn-ghost btn-xs" @click="toggleLanguage">{{ language === 'pt' ? 'EN' : 'PT' }}</button>
        <select class="select select-xs w-24" :value="theme" :aria-label="t('theme')" @change="applyTheme(toTheme(($event.target as HTMLSelectElement).value))">
          <option v-for="option in THEMES" :key="option" :value="option">{{ t(option) }}</option>
        </select>
        <button class="btn btn-ghost btn-xs btn-square" :aria-label="t('settings')" @click="keyDialog?.showModal()">
          <AppIcon name="key" class="!h-4 !w-4" />
        </button>
      </header>

      <div role="tablist" class="tabs tabs-border mt-2 px-2">
        <button role="tab" class="tab flex-1 gap-1.5" :class="{ 'tab-active': tab === 'plan' }" @click="leaveTracks('plan')">
          <AppIcon name="route" class="!h-4 !w-4" />{{ t('plan') }}
        </button>
        <button role="tab" class="tab flex-1 gap-1.5" :class="{ 'tab-active': tab === 'history' }" @click="openHistory">
          <AppIcon name="history" class="!h-4 !w-4" />{{ t('history') }}
        </button>
        <button role="tab" class="tab flex-1 gap-1.5" :class="{ 'tab-active': tab === 'tracks' }" @click="openTracks">
          <AppIcon name="pin" class="!h-4 !w-4" />{{ t('tracks') }}
        </button>
      </div>

      <template v-if="tab === 'plan'">
        <div class="min-h-0 flex-1 space-y-4 overflow-auto p-4">
          <fieldset class="grid grid-cols-3 gap-2">
            <legend class="panel-title mb-2">{{ t('vehicle') }}</legend>
            <button
              v-for="option in VEHICLES"
              :key="option"
              class="flex cursor-pointer flex-col items-center gap-1 rounded-box border py-2 text-xs transition"
              :class="vehicle === option ? 'border-primary bg-primary/15 text-primary shadow-[0_0_16px_-4px_var(--color-primary)]' : 'border-base-300/60 hover:border-primary/60'"
              :aria-pressed="vehicle === option"
              @click="((vehicle = option), invalidate())"
            >
              <AppIcon :name="option" class="!h-8 !w-8" />
              {{ t(option) }}
            </button>
          </fieldset>

          <VehicleSizeFields
            v-if="vehicle !== 'motorcycle'"
            :vehicle="vehicle"
            :size="sizes[vehicle] ?? {}"
            @change="(size) => (setSize(vehicle, size), invalidate())"
          />

          <StopList :points="points" @change="setPoints" />

          <div class="flex flex-wrap items-center gap-1">
            <button v-for="(_, name) in EXAMPLES" :key="name" class="btn btn-soft btn-primary btn-xs gap-1" :disabled="busy" @click="example(name)">
              <AppIcon name="bolt" class="!h-3 !w-3" />{{ t(name) }}
            </button>
          </div>

          <ZoneList
            :zones="zones"
            :draft="draft"
            @draw="draft = []"
            @undo="draft = draft!.slice(0, -1)"
            @finish="finishZone"
            @cancel="draft = null"
            @example="setZones(addZone(zones, EXAMPLE_ZONE.map(corner)))"
            @toggle="(id) => setZones(zones.map((z) => (z.id === id ? { ...z, enabled: !z.enabled } : z)))"
            @remove="(id) => setZones(zones.filter((z) => z.id !== id))"
          />

          <label class="block">
            <span class="panel-title mb-1 block">{{ t('leaveAt') }}</span>
            <input v-model="departure" type="datetime-local" class="input input-sm w-full" @change="invalidate" />
          </label>

          <fieldset>
            <legend class="panel-title mb-1">{{ t('solvers') }}</legend>
            <label v-for="solver in solvers" :key="solver.name" class="flex cursor-pointer items-center gap-2 py-1 text-sm" :class="{ 'opacity-45': !usable(solver) }">
              <input v-model="chosen" type="checkbox" class="checkbox checkbox-primary checkbox-sm" :value="solver.name" :disabled="!usable(solver)" />
              <span class="dot h-2 w-2 rounded-full" :style="{ background: colors[solver.name], boxShadow: `0 0 8px ${colors[solver.name]}` }"></span>
              {{ solver.name }}
              <span v-if="!usable(solver)" class="text-xs">— {{ t('cannotAvoid') }}</span>
            </label>
          </fieldset>
        </div>

        <footer class="space-y-2 border-t border-base-300/50 p-3">
          <div class="flex items-center justify-between">
            <label class="flex cursor-pointer items-center gap-2 text-sm">
              <input v-model="background" type="checkbox" class="toggle toggle-primary toggle-sm" />
              {{ t('async') }}
            </label>
            <span v-if="background && jobStatus" class="badge badge-sm badge-soft" :class="jobStatus === 'DONE' ? 'badge-success' : jobStatus === 'FAILED' ? 'badge-error' : 'badge-info'" role="status">
              {{ t(jobStatus) }}
            </span>
            <button v-if="jobId" class="btn btn-ghost btn-xs" @click="cancel">{{ t('cancel') }}</button>
          </div>
          <div v-if="error" role="alert" class="alert alert-error alert-soft py-2 text-sm">{{ explain(error, language) }}</div>
          <button class="btn btn-block gradient-fill gap-2 border-0 disabled:opacity-40" :disabled="!ready" @click="calculate">
            <span v-if="busy" class="loading loading-spinner loading-sm"></span>
            <AppIcon v-else name="route" />
            {{ busy ? t('calculating') : t('calculate') }}
          </button>
        </footer>
      </template>

      <TrackList v-else-if="tab === 'tracks'" :vehicle="vehicle" :selected="track?.id ?? null" @show="(found) => (track = found)" @imported="adopt" @fail="fail" />
      <div v-if="tab === 'tracks' && error" role="alert" class="alert alert-error alert-soft m-3 py-2 text-sm">{{ explain(error, language) }}</div>

      <ul v-if="tab === 'history'" class="min-h-0 flex-1 space-y-2 overflow-auto p-3">
        <li v-if="!history.length" class="p-3 text-sm opacity-70">{{ t('emptyHistory') }}</li>
        <li v-for="route in history" :key="route.id">
          <button class="flex w-full cursor-pointer items-center gap-3 rounded-box border border-base-300/40 bg-base-200/60 p-3 text-left transition hover:border-primary/60" @click="replay(route)">
            <AppIcon :name="route.vehicle" class="text-primary !h-7 !w-7" />
            <span class="flex-1">
              <span class="block font-mono text-sm font-semibold">{{ format.distance(route.distanceMeters, locale()) }} · {{ format.duration(route.durationSeconds) }}</span>
              <span class="block text-xs opacity-60">{{ route.solver }} · {{ new Date(route.createdAt).toLocaleString(locale()) }}</span>
            </span>
            <AppIcon v-if="route.avoid.length" name="shield" class="text-error !h-4 !w-4" />
            <span class="dot h-2 w-2 rounded-full" :style="{ background: colors[route.solver] }"></span>
          </button>
        </li>
      </ul>
    </aside>

    <ItineraryPanel
      v-if="road"
      class="absolute z-[1000] max-md:top-2 max-md:right-14 max-md:left-2 max-md:max-h-[44%] md:top-3 md:right-14 md:max-h-[calc(100%-4rem)] md:w-72"
      :routes="routes"
      :active="active"
      :colors="colors"
      @select="(solver) => (active = solver)"
    />
    <ResultsPanel
      v-else
      class="absolute z-[1000] max-md:top-2 max-md:right-14 max-md:left-2 md:right-3 md:bottom-8 md:left-96 md:mx-auto md:max-w-2xl"
      :routes="routes"
      :active="active"
      :colors="colors"
      @select="(solver) => (active = solver)"
    />

    <dialog ref="keyDialog" class="modal">
      <form class="modal-box glass-panel" @submit.prevent="saveKey">
        <h2 class="flex items-center gap-2 text-lg font-bold"><AppIcon name="key" class="text-primary" />{{ t('needKey') }}</h2>
        <p class="py-2 text-sm opacity-70">{{ t('keyHelp') }}</p>
        <input v-model="keyInput" type="password" class="input w-full" autocomplete="off" :aria-label="t('settings')" />
        <div class="modal-action">
          <button type="submit" class="btn gradient-fill border-0">{{ t('save') }}</button>
        </div>
      </form>
    </dialog>
  </div>
</template>
