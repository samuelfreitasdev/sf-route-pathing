<script setup lang="ts">
import { t, type Message } from '../lib/i18n'
import { SIZE_FIELDS } from '../lib/size'
import type { Vehicle, VehicleSize } from '../lib/types'

const props = defineProps<{ vehicle: Vehicle; size: VehicleSize }>()
const emit = defineEmits<{ change: [size: VehicleSize] }>()

function set(name: keyof VehicleSize, text: string) {
  emit('change', { ...props.size, [name]: text === '' ? undefined : Number(text) })
}
</script>

<template>
  <fieldset class="space-y-1">
    <legend class="panel-title mb-2">{{ t('measures') }}</legend>
    <div class="grid grid-cols-3 gap-2">
      <label v-for="field in SIZE_FIELDS" :key="field.name" class="text-xs">
        <span class="opacity-70">{{ t(field.label as Message) }}</span>
        <input
          type="number"
          class="input input-sm validator w-full"
          step="0.1"
          :min="field.min"
          :max="field.max"
          :value="size[field.name] ?? ''"
          :placeholder="vehicle === 'truck' ? String(field.truck) : '–'"
          @change="set(field.name, ($event.target as HTMLInputElement).value)"
        />
      </label>
    </div>
    <p class="text-xs opacity-70">{{ t(vehicle === 'truck' ? 'truckMeasures' : 'carMeasures') }}</p>
  </fieldset>
</template>
