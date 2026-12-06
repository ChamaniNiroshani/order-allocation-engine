// Everything on the About page. The numbers come from the repository; change them here when they change.

export const REPO_URL = 'https://github.com/ChamaniNiroshani/order-allocation-engine'
export const AUTHOR_URL = 'https://github.com/ChamaniNiroshani'

export const FACTS = [
  {
    key: 'oversell',
    value: '0',
    unit: 'oversells',
    tone: 'green',
    detail: '200 units ordered against 100 in stock, in all 3 locking strategies.',
  },
  {
    key: 'latency',
    value: '26 s → 3.1 s',
    unit: '',
    tone: 'blue',
    detail: 'Worst-case latency during a database outage, before → after the fixes.',
  },
  {
    key: 'tests',
    // `mvnw verify` on feat/frontend-integration: 580 tests, 0 failures (530 on main before the demo features)
    value: '580',
    unit: 'tests',
    tone: 'plain',
    detail: 'Run against a real PostgreSQL on every pull request.',
  },
] as const

export const FACTS_NOTE = 'Latency was measured on one loaded laptop: it compares the design before and after, not capacity.'

export const STACK = [
  'Java 21',
  'Spring Boot',
  'PostgreSQL',
  'Flyway',
  'Testcontainers',
  'Docker',
  'GitHub Actions',
  'Micrometer',
  'OpenTelemetry',
  'Prometheus',
  'Grafana',
  'Jaeger',
  'k6',
  'React',
]

export interface AboutLink {
  title: string
  detail: string
  href: string | null // null: not available yet
  icon: 'code' | 'chart' | 'branch' | 'book' | 'video'
}

export const LINKS: AboutLink[] = [
  { title: 'Swagger API docs', detail: 'Try every endpoint in the browser.', href: '/swagger-ui.html', icon: 'code' },
  {
    title: 'Grafana dashboard',
    detail: 'Requests, latency and errors. Needs the local stack.',
    href: 'http://localhost:3000/d/allocation-engine/allocation-engine',
    icon: 'chart',
  },
  { title: 'GitHub repository', detail: 'Source, tests and CI.', href: REPO_URL, icon: 'branch' },
  {
    title: 'Decision records (ADRs)',
    detail: 'Why it is built this way, and what was rejected.',
    href: `${REPO_URL}/tree/main/docs/adr`,
    icon: 'book',
  },
  { title: 'Demo video', detail: 'Coming soon.', href: null, icon: 'video' },
]
