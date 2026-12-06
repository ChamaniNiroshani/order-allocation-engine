import react from '@vitejs/plugin-react'
import { defineConfig } from 'vite'

// The backend has no CORS settings, so the dev server forwards these paths to it.
// IDE run: 8080 (default). Docker Compose "app" profile: set BACKEND_URL=http://localhost:8081
const backend = process.env.BACKEND_URL ?? 'http://localhost:8080'

export default defineConfig({
  plugins: [react()],
  server: {
    proxy: Object.fromEntries(
      ['/api', '/actuator', '/swagger-ui', '/v3/api-docs'].map((path) => [path, backend]),
    ),
  },
})
