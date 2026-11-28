import { useState } from 'react'

const COLORS = ['bg-brand-600', 'bg-sky-600', 'bg-indigo-600', 'bg-emerald-600', 'bg-amber-600', 'bg-red-600']

const sizes = {
  sm: 'h-7 w-7 text-[11px]',
  md: 'h-10 w-10 text-sm',
  lg: 'h-20 w-20 text-2xl',
} as const

/** «Богдан Войцеховський» → «БВ»: the first letters of the first two words (name and surname). */
function initials(name: string) {
  return (
    name
      .split(/\s+/)
      .filter(Boolean)
      .slice(0, 2)
      .map((word) => word[0]?.toUpperCase())
      .join('') || '?'
  )
}

export interface UserAvatarProps {
  id: number
  name: string
  avatarUrl?: string | null
  size?: keyof typeof sizes
  /** Green dot in the corner (chat presence, D-58). */
  online?: boolean
}

/**
 * A user's profile photo in a circle (D-59), or — without a photo, or if it fails to load — their initials on a
 * colour that stays the same for each user. Decorative: the name is always shown next to it.
 */
export function UserAvatar({ id, name, avatarUrl, size = 'md', online = false }: UserAvatarProps) {
  const [failed, setFailed] = useState<string | null>(null)
  const showPhoto = Boolean(avatarUrl) && failed !== avatarUrl
  return (
    <span className="relative inline-flex shrink-0" aria-hidden="true">
      {showPhoto ? (
        <img
          src={avatarUrl ?? undefined}
          alt=""
          loading="lazy"
          onError={() => setFailed(avatarUrl ?? null)}
          className={`rounded-full bg-slate-100 object-cover ${sizes[size]}`}
        />
      ) : (
        <span
          className={`flex items-center justify-center rounded-full font-semibold text-white ${sizes[size]} ${COLORS[id % COLORS.length]}`}
        >
          {initials(name)}
        </span>
      )}
      {online && (
        <span className="absolute right-0 bottom-0 h-3 w-3 rounded-full border-2 border-surface bg-emerald-500" />
      )}
    </span>
  )
}
