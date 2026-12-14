export interface GalleryArrowProps {
  direction: 'prev' | 'next'
  label: string
  onClick: () => void
}

/** Round arrow button laid over the main gallery image to step to the previous or next item. */
export function GalleryArrow({ direction, label, onClick }: GalleryArrowProps) {
  const side = direction === 'prev' ? 'left-2' : 'right-2'
  return (
    <button
      type="button"
      onClick={onClick}
      aria-label={label}
      title={label}
      className={`absolute top-1/2 ${side} z-10 flex h-10 w-10 -translate-y-1/2 items-center justify-center rounded-full bg-black/45 text-white shadow transition hover:bg-black/65 focus-visible:outline focus-visible:outline-2 focus-visible:outline-white`}
    >
      <svg className="h-6 w-6" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2.5" aria-hidden="true">
        <path
          strokeLinecap="round"
          strokeLinejoin="round"
          d={direction === 'prev' ? 'M15 18l-6-6 6-6' : 'M9 6l6 6-6 6'}
        />
      </svg>
    </button>
  )
}
