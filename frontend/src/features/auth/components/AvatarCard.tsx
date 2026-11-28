import { useEffect, useRef, useState } from 'react'
import { useMutation, useQueryClient } from '@tanstack/react-query'
import { problemMessage } from '@/api/problem'
import { Alert } from '@/components/ui/Alert'
import { Button } from '@/components/ui/Button'
import { UserAvatar } from '@/components/ui/UserAvatar'
import { accountApi } from '@/features/auth/api/accountApi'
import { cropAvatar } from '@/features/auth/cropAvatar'
import { currentUserKey } from '@/features/auth/hooks/useCurrentUser'
import type { User } from '@/features/auth/types'
import { uk } from '@/i18n/uk'

const t = uk.profile.avatar

/** D-59: the profile photo — choose, preview the centred square crop, save; or remove it (initials are shown then). */
export function AvatarCard({ user }: { user: User }) {
  const queryClient = useQueryClient()
  const input = useRef<HTMLInputElement>(null)
  const [draft, setDraft] = useState<{ file: File; url: string } | null>(null)
  const [cropFailed, setCropFailed] = useState(false)
  const save = useMutation({
    mutationFn: (file: File | null) => (file ? accountApi.uploadAvatar(file) : accountApi.removeAvatar()),
    onSuccess: (updated) => {
      queryClient.setQueryData(currentUserKey, updated)
      // Every list that shows this user's avatar (chat, bookings, reviews…) reloads with the new URL.
      void queryClient.invalidateQueries({
        predicate: (q) => q.queryKey[0] !== currentUserKey[0],
      })
      setDraft(null)
    },
  })

  useEffect(
    () => () => {
      if (draft) URL.revokeObjectURL(draft.url)
    },
    [draft],
  )

  const choose = async (file: File | undefined) => {
    if (!file) return
    save.reset()
    setCropFailed(false)
    try {
      const cropped = await cropAvatar(file)
      setDraft({ file: cropped, url: URL.createObjectURL(cropped) })
    } catch {
      setCropFailed(true)
    }
  }

  return (
    <section className="rounded-lg border border-slate-200 bg-surface p-6">
      <h2 className="text-lg font-semibold text-slate-900">{t.title}</h2>
      <p className="mt-1 text-sm text-slate-600">{t.text}</p>
      <div className="mt-4 flex flex-wrap items-center gap-4">
        <UserAvatar id={user.id} name={user.name} avatarUrl={draft?.url ?? user.avatarUrl} size="lg" />
        <div className="flex flex-wrap gap-2">
          {draft ? (
            <>
              <Button loading={save.isPending} onClick={() => save.mutate(draft.file)}>
                {t.save}
              </Button>
              <Button variant="secondary" disabled={save.isPending} onClick={() => setDraft(null)}>
                {t.cancel}
              </Button>
            </>
          ) : (
            <>
              <Button variant="secondary" disabled={save.isPending} onClick={() => input.current?.click()}>
                {user.avatarUrl ? t.change : t.upload}
              </Button>
              {user.avatarUrl && (
                <Button
                  variant="ghost"
                  className="text-red-700"
                  loading={save.isPending}
                  onClick={() => save.mutate(null)}
                >
                  {t.remove}
                </Button>
              )}
            </>
          )}
        </div>
      </div>
      {draft && <p className="mt-2 text-xs text-slate-500">{t.previewHint}</p>}
      {cropFailed && (
        <Alert tone="error" className="mt-3">
          {t.unreadable}
        </Alert>
      )}
      {save.isError && (
        <Alert tone="error" className="mt-3">
          {problemMessage(save.error)}
        </Alert>
      )}
      <input
        ref={input}
        type="file"
        accept="image/jpeg,image/png,image/webp"
        hidden
        onChange={(e) => {
          void choose(e.target.files?.[0])
          e.target.value = ''
        }}
      />
    </section>
  )
}
