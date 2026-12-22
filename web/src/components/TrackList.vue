<script setup lang="ts">
import { onMounted, onUnmounted, ref } from 'vue'
import { api } from '../lib/api'
import * as format from '../lib/format'
import { sizeLabel } from '../lib/size'
import { locale, t, type Message } from '../lib/i18n'
import type { Track, Vehicle } from '../lib/types'
import AppIcon from './AppIcon.vue'
import CalibrationCard from './CalibrationCard.vue'

const props = defineProps<{ vehicle: Vehicle; selected: string | null }>()
const emit = defineEmits<{ show: [track: Track | null]; imported: [track: Track]; fail: [cause: unknown] }>()

const tracks = ref<Track[]>([])
const sending = ref(false)
let timer: ReturnType<typeof setTimeout> | undefined
let alive = true

const waiting = (track: Track) => track.status === 'COMPLETED' || track.status === 'MATCHING'
const refused = (track: Track) => Object.values(track.rejected).reduce((sum, n) => sum + n, 0)

async function load() {
  clearTimeout(timer)
  try {
    tracks.value = await api.tracks()
    // keeps asking only while something is being matched
    if (alive && tracks.value.some(waiting)) timer = setTimeout(load, 1500)
  } catch (cause) {
    emit('fail', cause)
  }
}

async function upload(event: Event) {
  const input = event.target as HTMLInputElement
  const file = input.files?.[0]
  if (!file) return
  sending.value = true
  try {
    emit('imported', await api.importTrack(file, props.vehicle))
    await load()
  } catch (cause) {
    emit('fail', cause)
  } finally {
    sending.value = false
    input.value = ''
  }
}

async function open(track: Track) {
  try {
    emit('show', await api.track(track.id))
  } catch (cause) {
    emit('fail', cause)
  }
}

async function remove(track: Track) {
  try {
    await api.deleteTrack(track.id)
    if (track.id === props.selected) emit('show', null)
    await load()
  } catch (cause) {
    emit('fail', cause)
  }
}

onMounted(load)
onUnmounted(() => {
  alive = false
  clearTimeout(timer)
})
</script>

<template>
  <div class="flex min-h-0 flex-1 flex-col gap-3 p-3">
    <label class="btn btn-outline btn-primary btn-sm btn-block shrink-0 gap-2">
      <span v-if="sending" class="loading loading-spinner loading-xs"></span>
      <AppIcon v-else name="download" class="!h-4 !w-4 rotate-180" />
      {{ t('importFile') }}
      <input type="file" class="hidden" accept=".gpx,.json" :disabled="sending" @change="upload" />
    </label>
    <p class="text-xs opacity-70">{{ t('importHelp') }}</p>
    <CalibrationCard @fail="(cause) => emit('fail', cause)" />
    <p v-if="!tracks.length" class="text-sm opacity-70">{{ t('emptyTracks') }}</p>
    <ul class="min-h-0 flex-1 space-y-2 overflow-auto">
      <li v-for="track in tracks" :key="track.id" class="rounded-box bg-base-200/60 flex items-center gap-1 border pr-1" :class="track.id === selected ? 'border-primary' : 'border-base-300/40'">
        <button class="flex min-w-0 flex-1 cursor-pointer items-center gap-3 p-3 text-left" @click="open(track)">
          <AppIcon :name="track.vehicle" class="text-primary !h-6 !w-6" />
          <span class="min-w-0 flex-1">
            <span class="block truncate text-sm font-semibold">{{ track.name || new Date(track.createdAt).toLocaleString(locale()) }}</span>
            <span class="block text-xs opacity-70">
              {{ track.points }} {{ t('positions') }}<template v-if="track.match"> · {{ format.distance(track.match.distanceMeters, locale()) }}</template><template v-if="refused(track)"> · {{ refused(track) }} {{ t('refused') }}</template>
            </span>
            <span v-if="sizeLabel(track.size, locale())" class="block text-xs opacity-70">{{ sizeLabel(track.size, locale()) }}</span>
            <span class="badge badge-xs badge-soft mt-1" :class="track.status === 'MATCHED' ? 'badge-success' : track.status === 'FAILED' ? 'badge-error' : 'badge-info'">
              {{ t(('track' + track.status) as Message) }}
            </span>
          </span>
        </button>
        <button class="btn btn-ghost btn-xs btn-square" :aria-label="t('remove')" @click="remove(track)">
          <AppIcon name="trash" class="!h-4 !w-4" />
        </button>
      </li>
    </ul>
  </div>
</template>
