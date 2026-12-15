import react from '@vitejs/plugin-react'
import { defineConfig } from 'vite'

// https://vite.dev/config/
export default defineConfig({
  devtools: {
    // Remove this `apply` property to enable devtools for build as well
    apply: 'serve',
  },
  plugins: [react()],
  server: {
    port: 5173,
    // Forward API calls to Spring Boot, so the browser talks to one origin (no CORS needed in development).
    // BACKEND_URL=http://localhost:8082 npm run dev  → use a backend on another port.
    proxy: {
      '/api': {
        target: process.env.BACKEND_URL ?? 'http://localhost:8080',
        // The browser still sends its own Origin header; drop it so Spring doesn't apply CORS checks
        // (which would reject any port other than the one in @CrossOrigin).
        configure: (proxy) => proxy.on('proxyReq', (proxyReq) => proxyReq.removeHeader('origin')),
      },
    },
  },
})
