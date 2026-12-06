export type Tone = 'success' | 'nostock' | 'declined' | 'reused' | 'busy' | 'error'

/** One mapping from HTTP status to colour, used on every page. */
export function toneFor(status: number): Tone {
  if (status === 402) return 'declined'
  if (status === 409) return 'nostock'
  if (status === 422) return 'reused'
  if (status === 429 || status === 503) return 'busy'
  if (status >= 200 && status < 300) return 'success'
  return 'error'
}
