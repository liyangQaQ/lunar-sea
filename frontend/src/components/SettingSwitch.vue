<script setup lang="ts">
const props = defineProps<{
  modelValue: boolean
  title: string
  description?: string
  disabled?: boolean
}>()

const emit = defineEmits<{
  'update:modelValue': [value: boolean]
}>()

function toggle(): void {
  if (!props.disabled) {
    emit('update:modelValue', !props.modelValue)
  }
}
</script>

<template>
  <button
    class="setting-switch"
    type="button"
    role="switch"
    :aria-checked="modelValue"
    :disabled="disabled"
    @click="toggle"
  >
    <span class="setting-switch__copy">
      <span class="setting-switch__title">{{ title }}</span>
      <span v-if="description" class="setting-switch__desc">{{ description }}</span>
    </span>
    <span class="setting-switch__track" :class="{ 'is-on': modelValue }" aria-hidden="true">
      <span class="setting-switch__thumb"></span>
    </span>
  </button>
</template>

<style scoped>
.setting-switch {
  display: flex;
  width: 100%;
  align-items: center;
  justify-content: space-between;
  gap: 20px;
  padding: 12px 0;
  border-bottom: 1px solid var(--line);
  text-align: left;
}

.setting-switch:last-child {
  border-bottom: 0;
}

.setting-switch:disabled {
  cursor: not-allowed;
  opacity: 0.5;
}

.setting-switch__copy {
  display: flex;
  min-width: 0;
  flex-direction: column;
  gap: 3px;
}

.setting-switch__title {
  color: var(--paper-bright);
  font-size: 13px;
  font-weight: 600;
  line-height: 1.4;
}

.setting-switch__desc {
  color: var(--paper-muted);
  font-size: 12px;
  line-height: 1.55;
}

.setting-switch__track {
  position: relative;
  display: inline-flex;
  flex: 0 0 auto;
  width: 36px;
  height: 20px;
  align-items: center;
  padding: 2px;
  border-radius: 999px;
  background: var(--line-strong);
  transition: background-color var(--duration-fast) var(--ease-soft);
}

.setting-switch__track.is-on {
  background: var(--accent);
}

.setting-switch__thumb {
  width: 16px;
  height: 16px;
  border-radius: 50%;
  background: #ffffff;
  box-shadow: 0 1px 2px rgba(16, 24, 40, 0.18);
  transition: transform var(--duration-fast) var(--ease-out);
}

.setting-switch__track.is-on .setting-switch__thumb {
  transform: translateX(16px);
}
</style>
