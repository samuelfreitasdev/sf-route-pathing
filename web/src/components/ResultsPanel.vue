<script setup lang="ts">
import { computed } from 'vue'
import * as format from '../lib/format'
import { locale, t } from '../lib/i18n'
import type { SolvedRoute } from '../lib/types'
import AppIcon from './AppIcon.vue'

const props = defineProps<{ routes: SolvedRoute[]; active: string | null; colors: Record<string, string> }>()
const emit = defineEmits<{ select: [solver: string] }>()

const selected = computed(() => props.routes.find((r) => r.solver === props.active) ?? props.routes[0])

const metrics = computed(() => [
  { icon: 'ruler' as const, label: t('distance'), value: format.distance(selected.value.distanceMeters, locale()) },
  { icon: 'clock' as const, label: t('time'), value: format.duration(selected.value.durationSeconds) },
  { icon: 'gauge' as const, label: t('speed'), value: format.speed(selected.value.distanceMeters, selected.value.durationSeconds) },
])
</script>

<template>
  <section v-if="selected" class="glass-panel flex flex-col gap-3 p-4" aria-live="polite">
    <div class="flex flex-wrap items-center gap-2">
      <div role="tablist" class="flex gap-1">
        <button
          v-for="route in routes"
          :key="route.solver"
          role="tab"
          class="btn btn-xs gap-2"
          :class="route.solver === selected.solver ? 'btn-outline btn-primary' : 'btn-ghost'"
          :aria-selected="route.solver === selected.solver"
          @click="emit('select', route.solver)"
        >
          <span class="dot h-2 w-2 rounded-full" :style="{ background: colors[route.solver], boxShadow: `0 0 8px ${colors[route.solver]}` }"></span>
          {{ route.solver }}
        </button>
      </div>
      <span v-if="selected.avoid.length" class="badge badge-error badge-soft badge-sm gap-1">
        <AppIcon name="shield" class="!h-3.5 !w-3.5" />
        {{ selected.avoid.length }} {{ t('avoided') }}
      </span>
      <button class="btn btn-ghost btn-xs ml-auto gap-1" @click="format.downloadGeoJson(selected)">
        <AppIcon name="download" class="!h-4 !w-4" />
        {{ t('export') }}
      </button>
    </div>

    <dl class="grid grid-cols-3 gap-2">
      <div v-for="metric in metrics" :key="metric.label" class="min-w-0 rounded-box border border-base-300/50 bg-base-200/60 px-2 py-2 sm:px-3">
        <dt class="panel-title flex items-center gap-1 max-sm:tracking-normal max-sm:normal-case">
          <AppIcon :name="metric.icon" class="!h-3.5 !w-3.5 text-primary max-sm:hidden" />
          {{ metric.label }}
        </dt>
        <dd class="gradient-text font-mono text-sm font-bold whitespace-nowrap sm:text-2xl">{{ metric.value }}</dd>
      </div>
    </dl>

    <ol v-if="selected.legs.length > 1" class="flex gap-2 overflow-x-auto text-xs" :aria-label="t('legs')">
      <li v-for="(leg, index) in selected.legs" :key="index" class="rounded-field bg-base-200/60 px-2.5 py-1 whitespace-nowrap">
        <span class="text-primary font-semibold">{{ index + 1 }} → {{ index + 2 }}</span>
        <span class="ml-2 font-mono">{{ format.distance(leg.distanceMeters, locale()) }} · {{ format.duration(leg.durationSeconds) }}</span>
      </li>
    </ol>
  </section>
</template>
