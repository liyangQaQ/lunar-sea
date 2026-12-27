import '@fontsource-variable/inter/index.css'
import '@fontsource-variable/jetbrains-mono/index.css'
import '@fontsource-variable/noto-sans-sc/index.css'
import '@fontsource-variable/noto-serif-sc/index.css'
import '@/assets/styles/main.css'

import { createPinia } from 'pinia'
import { createApp } from 'vue'

import App from './App.vue'
import { vReveal } from './directives/reveal'
import router from './router'
import { useAuthStore } from './stores/auth'

// localStorage is scoped per origin: localhost and 127.0.0.1 are two separate
// sites even on the same port. Redirect loopback IPs to localhost while
// preserving the current protocol so saved sessions stay consistent.
const { protocol, hostname, port, pathname, search, hash } = window.location
if (hostname === '127.0.0.1' || hostname === '[::1]' || hostname === '::1') {
  window.location.replace(`${protocol}//localhost${port ? `:${port}` : ''}${pathname}${search}${hash}`)
} else {
  const app = createApp(App)

  const pinia = createPinia()
  app.use(pinia)
  void useAuthStore(pinia).init()
  app.use(router)
  app.directive('reveal', vReveal)
  app.mount('#app')
}
