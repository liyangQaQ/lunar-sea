<script setup lang="ts">
import { computed, ref, watch } from 'vue'

import type { AccountUser } from '@/types/account'
import { safeAvatarUrl } from '@/utils/sanitize'

const props = withDefaults(
  defineProps<{
    user: Pick<AccountUser, 'displayName' | 'username' | 'avatarUrl' | 'avatarColor'> | null
    size?: number
  }>(),
  {
    size: 36,
  },
)

const failed = ref(false)
const src = computed(() => safeAvatarUrl(props.user?.avatarUrl) ?? '')

watch(src, () => {
  failed.value = false
})

const initials = computed(() => {
  const name = props.user?.displayName?.trim() || props.user?.username?.trim() || '月'
  if (/[\u3400-\u9fff]/.test(name)) {
    return name.slice(0, 2)
  }
  const letters = name
    .split(/\s+/)
    .filter(Boolean)
    .slice(0, 2)
    .map((word) => word[0]?.toUpperCase() ?? '')
    .join('')
  return letters || name.slice(0, 2).toUpperCase()
})

const avatarStyle = computed(() => ({
  '--avatar-size': `${props.size}px`,
  '--avatar-bg': props.user?.avatarColor || '#2c69e8',
}))
</script>

<template>
  <span class="avatar" :style="avatarStyle" aria-hidden="true">
    <img v-if="src && !failed" :src="src" alt="" @error="failed = true" />
    <span v-else class="avatar__initials">{{ initials }}</span>
  </span>
</template>

<style scoped>
.avatar {
  display: inline-grid;
  flex: 0 0 auto;
  width: var(--avatar-size);
  height: var(--avatar-size);
  place-items: center;
  overflow: hidden;
  border-radius: 50%;
  color: #ffffff;
  background: var(--avatar-bg);
  box-shadow: inset 0 0 0 1px rgba(15, 20, 30, 0.08);
  font-family: var(--font-display);
  font-size: calc(var(--avatar-size) * 0.36);
  font-weight: 600;
  line-height: 1;
  letter-spacing: 0;
  user-select: none;
}

.avatar img {
  width: 100%;
  height: 100%;
  object-fit: cover;
}
</style>
