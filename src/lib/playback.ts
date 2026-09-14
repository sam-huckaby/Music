export function resolveDuration(mediaDuration: number, catalogDuration?: number) {
  if (Number.isFinite(mediaDuration) && mediaDuration > 0) return mediaDuration
  if (catalogDuration && Number.isFinite(catalogDuration) && catalogDuration > 0) return catalogDuration
  return 0
}
