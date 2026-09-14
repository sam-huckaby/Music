interface Point {
  x: number
  y: number
}

export function isDownwardSwipe(start: Point, end: Point, minimumDistance = 64) {
  const distanceX = end.x - start.x
  const distanceY = end.y - start.y
  return distanceY >= minimumDistance && distanceY > Math.abs(distanceX) * 1.25
}
