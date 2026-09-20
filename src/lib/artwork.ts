export function artworkRequestSize(size: number, reduced: boolean) {
  return reduced ? Math.max(96, Math.round(size / 2)) : size
}
