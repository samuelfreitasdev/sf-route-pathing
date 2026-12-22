<script setup lang="ts">
import { t } from '../lib/i18n'
import type { Point } from '../lib/types'
import { MAX_ZONES, type Zone } from '../lib/zones'
import AppIcon from './AppIcon.vue'

defineProps<{ zones: Zone[]; draft: Point[] | null }>()
const emit = defineEmits<{
  draw: []
  undo: []
  finish: []
  cancel: []
  example: []
  toggle: [id: number]
  remove: [id: number]
}>()
</script>

<template>
  <section>
    <header class="mb-2 flex items-center justify-between">
      <h2 class="panel-title flex items-center gap-1.5"><AppIcon name="shield" class="!h-4 !w-4" />{{ t('zones') }}</h2>
      <button v-if="!draft" class="btn btn-ghost btn-xs" :disabled="zones.length >= MAX_ZONES" @click="emit('example')">
        {{ t('exampleZone') }}
      </button>
    </header>

    <div v-if="draft" class="rounded-box border-error/60 space-y-2 border border-dashed p-3" role="status">
      <p class="text-sm">{{ t('drawHelp') }} <span class="font-mono">({{ draft.length }})</span></p>
      <div class="flex gap-1">
        <button class="btn btn-error btn-xs gap-1" :disabled="draft.length < 3" @click="emit('finish')">
          <AppIcon name="check" class="!h-3.5 !w-3.5" />{{ t('finish') }}
        </button>
        <button class="btn btn-ghost btn-xs gap-1" :disabled="!draft.length" @click="emit('undo')">
          <AppIcon name="undo" class="!h-3.5 !w-3.5" />{{ t('undo') }}
        </button>
        <button class="btn btn-ghost btn-xs" @click="emit('cancel')">{{ t('cancel') }}</button>
      </div>
    </div>
    <button v-else class="btn btn-outline btn-error btn-sm btn-block gap-2" :disabled="zones.length >= MAX_ZONES" @click="emit('draw')">
      <AppIcon name="polygon" />{{ t('drawZone') }}
    </button>

    <ul class="mt-2 space-y-1">
      <li v-for="zone in zones" :key="zone.id" class="flex items-center gap-2 rounded-field bg-base-200/60 py-0.5 pr-1 pl-2 text-sm">
        <span class="h-2.5 w-2.5 rounded-sm" :class="zone.enabled ? 'bg-error' : 'bg-base-300'"></span>
        <span class="flex-1" :class="{ 'opacity-50': !zone.enabled }">{{ t('zone') }} {{ zone.id }}</span>
        <button class="btn btn-ghost btn-xs btn-square" :aria-pressed="zone.enabled" :aria-label="t('toggleZone')" @click="emit('toggle', zone.id)">
          <AppIcon :name="zone.enabled ? 'eye' : 'eyeOff'" class="!h-4 !w-4" />
        </button>
        <button class="btn btn-ghost btn-xs btn-square" :aria-label="t('remove')" @click="emit('remove', zone.id)">
          <AppIcon name="trash" class="!h-4 !w-4" />
        </button>
      </li>
    </ul>
  </section>
</template>
