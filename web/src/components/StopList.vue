<script setup lang="ts">
import { t } from '../lib/i18n'
import type { Point } from '../lib/types'
import AppIcon from './AppIcon.vue'

const props = defineProps<{ points: Point[] }>()
const emit = defineEmits<{ change: [points: Point[]] }>()

function swap(a: number, b: number) {
  const list = [...props.points]
  ;[list[a], list[b]] = [list[b], list[a]]
  emit('change', list)
}
</script>

<template>
  <section>
    <header class="mb-2 flex items-center justify-between">
      <h2 class="panel-title flex items-center gap-1.5"><AppIcon name="pin" class="!h-4 !w-4" />{{ t('stops') }}</h2>
      <div class="flex gap-1">
        <button class="btn btn-ghost btn-xs gap-1" :disabled="points.length < 2" @click="emit('change', [...points].reverse())">
          <AppIcon name="swap" class="!h-3.5 !w-3.5" />{{ t('reverse') }}
        </button>
        <button class="btn btn-ghost btn-xs gap-1" :disabled="!points.length" @click="emit('change', [])">
          <AppIcon name="trash" class="!h-3.5 !w-3.5" />{{ t('clear') }}
        </button>
      </div>
    </header>
    <p v-if="!points.length" class="rounded-box border border-dashed border-base-300 p-3 text-sm opacity-70">{{ t('clickMap') }}</p>
    <ol class="space-y-1">
      <li v-for="(point, index) in points" :key="index" class="flex items-center gap-2 rounded-field bg-base-200/60 py-0.5 pr-1 pl-2">
        <span class="text-primary w-4 font-mono text-sm font-bold">{{ index + 1 }}</span>
        <span class="flex-1 font-mono text-xs">{{ point.latitude.toFixed(4) }}, {{ point.longitude.toFixed(4) }}</span>
        <button class="btn btn-ghost btn-xs btn-square" :disabled="index === 0" :aria-label="t('moveUp')" @click="swap(index, index - 1)">
          <AppIcon name="up" class="!h-4 !w-4" />
        </button>
        <button class="btn btn-ghost btn-xs btn-square" :disabled="index === points.length - 1" :aria-label="t('moveDown')" @click="swap(index, index + 1)">
          <AppIcon name="down" class="!h-4 !w-4" />
        </button>
        <button class="btn btn-ghost btn-xs btn-square" :aria-label="t('remove')" @click="emit('change', points.filter((_, i) => i !== index))">
          <AppIcon name="close" class="!h-4 !w-4" />
        </button>
      </li>
    </ol>
  </section>
</template>
