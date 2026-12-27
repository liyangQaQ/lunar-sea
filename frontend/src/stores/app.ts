import { defineStore } from 'pinia'

/**
 * Small cross-page UI state. The demo flag flips on when the API cannot be
 * reached and the bundled sample catalog is served instead.
 */
export const useAppStore = defineStore('app', {
  state: () => ({
    demoMode: false,
  }),
  actions: {
    enableDemoMode() {
      this.demoMode = true
    },
  },
})
