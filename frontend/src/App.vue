<script setup lang="ts">
import { watchEffect } from 'vue'

import DefaultLayout from '@/layouts/DefaultLayout.vue'
import { useAuthStore } from '@/stores/auth'

const auth = useAuthStore()

watchEffect(() => {
  document.documentElement.classList.toggle(
    'reduce-motion',
    Boolean(auth.user?.preferences.reduceMotion),
  )
})
</script>

<template>
  <DefaultLayout>
    <RouterView v-slot="{ Component, route }">
      <Transition :name="route.name === 'reader' ? 'reader-page' : 'page'" mode="out-in">
        <component
          :is="Component"
          :key="route.name === 'reader' ? String(route.params.slug) : route.path"
        />
      </Transition>
    </RouterView>
  </DefaultLayout>
</template>
