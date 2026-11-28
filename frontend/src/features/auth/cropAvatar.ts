/** Side of the square avatar sent to the backend (D-59). */
export const AVATAR_SIZE = 512

/**
 * Crops a photo to its centred square and scales it to {@link AVATAR_SIZE}×{@link AVATAR_SIZE} JPEG in the browser
 * (canvas, no library), so uploads are small and every avatar is framed the same way. EXIF orientation is applied
 * by the browser when it decodes the image.
 */
export async function cropAvatar(file: File): Promise<File> {
  const bitmap = await createImageBitmap(file)
  const side = Math.min(bitmap.width, bitmap.height)
  const canvas = document.createElement('canvas')
  canvas.width = AVATAR_SIZE
  canvas.height = AVATAR_SIZE
  const context = canvas.getContext('2d')
  if (!context) throw new Error('Canvas is not available')
  context.drawImage(
    bitmap,
    (bitmap.width - side) / 2,
    (bitmap.height - side) / 2,
    side,
    side,
    0,
    0,
    AVATAR_SIZE,
    AVATAR_SIZE,
  )
  bitmap.close()
  const blob = await new Promise<Blob | null>((resolve) => canvas.toBlob(resolve, 'image/jpeg', 0.9))
  if (!blob) throw new Error('Could not encode the photo')
  return new File([blob], 'avatar.jpg', { type: 'image/jpeg' })
}
