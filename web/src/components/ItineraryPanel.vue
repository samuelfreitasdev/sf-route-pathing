<script setup lang="ts">
import { computed } from 'vue'
import * as format from '../lib/format'
import { locale, t } from '../lib/i18n'
import type { SolvedRoute } from '../lib/types'
import AppIcon from './AppIcon.vue'

const props = defineProps<{ routes: SolvedRoute[]; active: string | null; colors: Record<string, string> }>()
const emit = defineEmits<{ select: [solver: string] }>()

const selected = computed(() => props.routes.find((r) => r.solver === props.active) ?? props.routes[0])
const stops = computed(() => format.itinerary(selected.value.createdAt, selected.value.legs))
const clock = (date: Date) => date.toLocaleTimeString(locale(), { hour: '2-digit', minute: '2-digit' })
</script>

<template>
  <section v-if="selected" class="glass-panel flex flex-col" aria-live="polite">
    <div v-if="routes.length > 1" role="tablist" class="tabs tabs-border px-2">
      <button
        v-for="route in routes"
        :key="route.solver"
        role="tab"
        class="tab gap-2"
        :class="{ 'tab-active': route.solver === selected.solver }"
        :aria-selected="route.solver === selected.solver"
        @click="emit('select', route.solver)"
      >
        <span class="h-2 w-2 rounded-full" :style="{ background: colors[route.solver] }"></span>
        {{ route.solver }}
      </button>
    </div>

    <header class="border-base-300 border-b px-4 py-3">
      <p class="text-3xl leading-tight font-bold">{{ format.duration(selected.durationSeconds) }}</p>
      <p class="text-sm opacity-75">
        {{ format.distance(selected.distanceMeters, locale()) }} · {{ format.speed(selected.distanceMeters, selected.durationSeconds) }}
        {{ t('average') }}
      </p>
      <p v-if="selected.avoid.length" class="text-error mt-1 flex items-center gap-1 text-sm">
        <AppIcon name="shield" class="!h-4 !w-4" />{{ selected.avoid.length }} {{ t('avoided') }}
      </p>
    </header>

    <ol class="min-h-0 flex-1 overflow-auto px-4 py-3" :aria-label="t('itinerary')">
      <li v-for="(stop, index) in stops" :key="index">
        <p v-if="stop.leg" class="border-base-300 ml-3 border-l-2 py-2 pl-6 text-xs opacity-70">
          {{ format.distance(stop.leg.distanceMeters, locale()) }} · {{ format.duration(stop.leg.durationSeconds) }}
        </p>
        <div class="flex items-center gap-3">
          <span class="bg-primary text-primary-content grid h-6.5 w-6.5 shrink-0 place-items-center rounded-full text-xs font-bold">{{ index + 1 }}</span>
          <span class="flex-1 text-sm">{{ index === 0 ? t('departure') : index === stops.length - 1 ? t('destination') : t('stop') }}</span>
          <time class="text-sm font-semibold">{{ clock(stop.arrival) }}</time>
        </div>
      </li>
    </ol>

    <footer class="border-base-300 border-t p-2 text-right">
      <button class="btn btn-ghost btn-xs gap-1" @click="format.downloadGeoJson(selected)">
        <AppIcon name="download" class="!h-4 !w-4" />{{ t('export') }}
      </button>
    </footer>
  </section>
</template>
