export const PAGES = [
  { path: 'concurrency', label: 'Concurrency' },
  { path: 'checkout', label: 'Checkout saga' },
  { path: 'warehouses', label: 'Warehouses' },
  { path: 'about', label: 'About' },
] as const

export type PagePath = (typeof PAGES)[number]['path']
