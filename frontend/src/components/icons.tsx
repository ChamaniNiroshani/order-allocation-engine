import type { ReactNode } from 'react'

interface IconProps {
  size?: number
}

function Line({ size = 20, children }: IconProps & { children: ReactNode }) {
  return (
    <svg
      width={size}
      height={size}
      viewBox="0 0 24 24"
      fill="none"
      stroke="currentColor"
      strokeWidth={2}
      strokeLinecap="round"
      strokeLinejoin="round"
      aria-hidden="true"
    >
      {children}
    </svg>
  )
}

export const LogoIcon = ({ size = 40 }: IconProps) => (
  <svg width={size} height={size} viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth={2.6} strokeLinejoin="round" aria-hidden="true">
    <path d="M12 2 21 7v10l-9 5-9-5V7l9-5Z" />
    <path d="m3.5 7.2 8.5 4.9 8.5-4.9M12 12v9.5" />
  </svg>
)

export const BoltIcon = (p: IconProps) => (
  <Line {...p}><path d="M13 2 4 14h7l-1 8 9-12h-7l1-8Z" /></Line>
)

export const CartIcon = (p: IconProps) => (
  <Line {...p}>
    <path d="M2 3h3l2.5 12h11L21 7H6" />
    <circle cx="9" cy="20" r="1.5" />
    <circle cx="17" cy="20" r="1.5" />
  </Line>
)

export const WarehouseIcon = ({ size = 20 }: IconProps) => (
  <svg width={size} height={size} viewBox="0 0 24 24" fill="currentColor" aria-hidden="true">
    <path d="M12 2 2 8v13h4v-9h12v9h4V8L12 2ZM8 14v2h8v-2H8Zm0 4v3h8v-3H8Z" />
  </svg>
)

export const InfoIcon = (p: IconProps) => (
  <Line {...p}>
    <circle cx="12" cy="12" r="9" />
    <path d="M12 11v5M12 8h.01" />
  </Line>
)

export const PlayIcon = (p: IconProps) => (
  <Line {...p}><path d="M7 4v16l13-8L7 4Z" /></Line>
)

export const ResetIcon = (p: IconProps) => (
  <Line {...p}>
    <path d="M20 12a8 8 0 1 1-2.5-5.8" />
    <path d="M19 2.5V7h-4.5" />
  </Line>
)

export const ExternalIcon = (p: IconProps) => (
  <Line {...p}>
    <path d="M14 4h6v6M20 4l-9 9" />
    <path d="M18 14v6H4V6h6" />
  </Line>
)

export const ChevronUpIcon = (p: IconProps) => (
  <Line {...p}><path d="m6 15 6-6 6 6" /></Line>
)

export const ChevronDownIcon = (p: IconProps) => (
  <Line {...p}><path d="m6 9 6 6 6-6" /></Line>
)

export const ClockIcon = (p: IconProps) => (
  <Line size={12} {...p}>
    <circle cx="12" cy="12" r="9" />
    <path d="M12 7v5l3 2" />
  </Line>
)

export const CheckBadgeIcon = ({ size = 40 }: IconProps) => (
  <svg width={size} height={size} viewBox="0 0 40 40" aria-hidden="true">
    <circle cx="20" cy="20" r="20" fill="currentColor" />
    <path d="m11 20.5 6 6 12-12.5" fill="none" stroke="#fff" strokeWidth="4.5" strokeLinecap="round" strokeLinejoin="round" />
  </svg>
)

export const WarningIcon = ({ size = 30 }: IconProps) => (
  <svg width={size} height={size} viewBox="0 0 24 24" aria-hidden="true">
    <path d="M12 3 22 21H2L12 3Z" fill="currentColor" stroke="currentColor" strokeWidth="2.5" strokeLinejoin="round" />
    <path d="M12 9v5M12 17.5h.01" stroke="#fff" strokeWidth="2.5" strokeLinecap="round" />
  </svg>
)

export const CopyIcon = (p: IconProps) => (
  <Line {...p}>
    <rect x="9" y="9" width="11" height="11" rx="2" />
    <path d="M5 15V6a2 2 0 0 1 2-2h9" />
  </Line>
)

export const CheckIcon = (p: IconProps) => (
  <Line {...p}><path d="m5 12.5 4.5 4.5L19 7.5" /></Line>
)

export type MarkKind = 'check' | 'bang' | 'cross' | 'clock' | 'info'

/** Round status marker. Filled, except the clock which is an outline. Takes its colour from the text colour. */
export function Mark({ kind, size = 18 }: IconProps & { kind: MarkKind }) {
  return (
    <svg width={size} height={size} viewBox="0 0 20 20" aria-hidden="true" fill="none" strokeLinecap="round" strokeLinejoin="round">
      {kind === 'clock' ? (
        <path d="M10 1.5a8.5 8.5 0 1 1 0 17 8.5 8.5 0 0 1 0-17ZM10 5.5V10l3 2" stroke="currentColor" strokeWidth="2" />
      ) : (
        <>
          <circle cx="10" cy="10" r="10" fill="currentColor" />
          {kind === 'check' && <path d="m5.5 10.5 3 3 6-6.5" stroke="#fff" strokeWidth="2.4" />}
          {kind === 'bang' && <path d="M10 5v6M10 14.5h.01" stroke="#fff" strokeWidth="2.6" />}
          {kind === 'info' && <path d="M10 9v6M10 5.5h.01" stroke="#fff" strokeWidth="2.4" />}
          {kind === 'cross' && <path d="m6.5 6.5 7 7m0-7-7 7" stroke="#fff" strokeWidth="2.4" />}
        </>
      )}
    </svg>
  )
}

export const ScaleIcon = (p: IconProps) => (
  <Line {...p}>
    <path d="M12 4v16M7 20h10M5 7h14" />
    <path d="m5 7-3 7a3 3 0 0 0 6 0L5 7Zm14 0-3 7a3 3 0 0 0 6 0l-3-7Z" />
  </Line>
)

export const RouteIcon = (p: IconProps) => (
  <Line {...p}>
    <circle cx="12" cy="5" r="2.5" />
    <circle cx="5" cy="19" r="2.5" />
    <circle cx="19" cy="19" r="2.5" />
    <path d="M12 7.5V13m0 0-5.5 4M12 13l5.5 4" />
  </Line>
)

export const PinIcon = ({ size = 18 }: IconProps) => (
  <svg width={size} height={size} viewBox="0 0 24 24" fill="currentColor" aria-hidden="true">
    <path fillRule="evenodd" d="M12 2a7.5 7.5 0 0 0-7.5 7.5C4.500 15 12 22 12 22s7.500-7 7.500-12.500A7.500 7.500 0 0 0 12 2Zm0 10a2.700 2.700 0 1 1 0-5.400 2.700 2.700 0 0 1 0 5.400Z" />
  </svg>
)

export const StarIcon = ({ size = 18 }: IconProps) => (
  <svg width={size} height={size} viewBox="0 0 24 24" fill="currentColor" aria-hidden="true">
    <path d="m12 2 3 6.500 7 .800-5.200 4.800 1.500 7-6.300-3.600-6.300 3.600 1.500-7L2 9.300l7-.800L12 2Z" />
  </svg>
)


export const CodeIcon = (p: IconProps) => (
  <Line {...p}><path d="m8 7-5 5 5 5M16 7l5 5-5 5M14 4l-4 16" /></Line>
)

export const ChartIcon = (p: IconProps) => (
  <Line {...p}><path d="M4 4v16h16M8 15l3-4 3 2 5-6" /></Line>
)

export const BranchIcon = (p: IconProps) => (
  <Line {...p}>
    <circle cx="6" cy="5" r="2.5" />
    <circle cx="6" cy="19" r="2.5" />
    <circle cx="18" cy="8" r="2.5" />
    <path d="M6 7.500v9M18 10.500c0 4-6 3-11 6" />
  </Line>
)

export const BookIcon = (p: IconProps) => (
  <Line {...p}><path d="M4 5a2 2 0 0 1 2-2h13v16H6a2 2 0 0 0-2 2V5Zm2 14h13M8 7h7" /></Line>
)

export const VideoIcon = (p: IconProps) => (
  <Line {...p}>
    <rect x="3" y="5" width="18" height="14" rx="3" />
    <path d="m10 9.500 5 2.500-5 2.500v-5Z" />
  </Line>
)
