<script setup lang="ts">
import { computed } from 'vue'
import { useRoute } from 'vue-router'

import SiteFooter from '@/components/SiteFooter.vue'
import SiteHeader from '@/components/SiteHeader.vue'

const route = useRoute()
const immersive = computed(() => route.meta.immersive === true)
</script>

<template>
  <div class="site-shell">
    <a class="skip-link" href="#main-content">跳到主要内容</a>

    <SiteHeader v-if="!immersive" />

    <main
      id="main-content"
      class="site-main"
      :class="{ 'site-main--immersive': immersive }"
      tabindex="-1"
    >
      <slot />
    </main>

    <SiteFooter v-if="!immersive" />
  </div>
</template>

<style scoped>
.site-shell {
  position: relative;
  display: flex;
  flex-direction: column;
  min-height: 100vh;
}

.site-main {
  position: relative;
  z-index: 1;
  flex: 1;
  padding-top: var(--header-height);
  outline: none;
}

.site-main--immersive {
  padding-top: 0;
}
</style>
