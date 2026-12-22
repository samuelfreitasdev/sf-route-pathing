<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { api } from '../lib/api'
import { locale, t } from '../lib/i18n'
import type { Calibration } from '../lib/types'
import AppIcon from './AppIcon.vue'

const emit = defineEmits<{ fail: [cause: unknown] }>()

const versions = ref<Calibration[]>([])
const busy = ref(false)

async function run(action?: () => Promise<unknown>) {
  busy.value = true
  try {
    await action?.()
    versions.value = await api.calibrations()
  } catch (cause) {
    emit('fail', cause)
  } finally {
    busy.value = false
  }
}

onMounted(() => run())
</script>

<template>
  <div class="rounded-box border-base-300/40 bg-base-200/60 shrink-0 space-y-2 border p-3">
    <p class="panel-title">{{ t('learnedSpeeds') }}</p>
    <p class="text-xs opacity-70">
      <template v-if="versions[0]">
        {{ t('version') }} {{ versions[0].version }} · {{ versions[0].segments }} {{ t('segments') }} ·
        {{ new Date(versions[0].createdAt).toLocaleString(locale()) }}
      </template>
      <template v-else>{{ t('noCalibration') }}</template>
    </p>
    <div class="flex gap-2">
      <button class="btn btn-outline btn-primary btn-xs flex-1 gap-1" :disabled="busy" @click="run(api.calibrate)">
        <span v-if="busy" class="loading loading-spinner loading-xs"></span>
        <AppIcon v-else name="bolt" class="!h-3 !w-3" />
        {{ t('learn') }}
      </button>
      <button v-if="versions[0]" class="btn btn-ghost btn-xs" :disabled="busy" @click="run(() => api.removeCalibration(versions[0]!.version))">
        {{ t('undoCalibration') }}
      </button>
    </div>
  </div>
</template>
