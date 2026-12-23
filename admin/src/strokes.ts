/** Drawings in the format of the app: one stroke per line, "colour brush x,y x,y …" with coordinates from 0 to 2000. */
export const SCALE = 2000
/** The ink colours of the app, in its order (InkColor.kt). */
export const INKS = ['#2b2730', '#e5266e', '#6b4bd8', '#f08a24', '#2f9e5b', '#2f7de1']
export const BRUSHES = 4

export interface Stroke { color: number; brush: number; points: [number, number][] }

export function parseStrokes(text: string): Stroke[] {
  return text.split('\n').filter(Boolean).map((line) => {
    const [color, brush, ...points] = line.split(' ')
    return { color: Number(color), brush: Number(brush), points: points.map((p) => p.split(',').map(Number) as [number, number]) }
  })
}

export const formatStrokes = (strokes: Stroke[]) =>
  strokes.map((s) => `${s.color} ${s.brush} ${s.points.map(([x, y]) => `${x},${y}`).join(' ')}`).join('\n')

const GEOMETRY = ['path', 'line', 'polyline', 'polygon', 'circle', 'ellipse', 'rect']
const ATTRIBUTES = ['d', 'x', 'y', 'x1', 'y1', 'x2', 'y2', 'cx', 'cy', 'r', 'rx', 'ry', 'width', 'height', 'points', 'transform', 'fill', 'stroke', 'stroke-width', 'style']
const NS = 'http://www.w3.org/2000/svg'
const MAX_POINTS = 60_000

/** Turns the shapes of an SVG file into pen strokes along their outlines. Throws with a message for the user. */
export function strokesFromSvg(source: string): { strokes: Stroke[]; aspectRatio: number } {
  const file = new DOMParser().parseFromString(source, 'image/svg+xml')
  if (file.querySelector('parsererror') || file.documentElement.localName !== 'svg') throw new Error('This file is not a valid SVG picture.')
  // Only plain shapes are copied into the page: a file may contain scripts or links.
  const stage = document.createElementNS(NS, 'svg')
  stage.setAttribute('class', 'offstage')
  const copy = (from: Element, to: Element) => {
    for (const child of from.children) {
      const isShape = GEOMETRY.includes(child.localName)
      if (!isShape && child.localName !== 'g') continue
      const clone = document.createElementNS(NS, child.localName)
      for (const name of ATTRIBUTES) {
        const value = child.getAttribute(name)
        if (value === null) continue
        if (name !== 'style') clone.setAttribute(name, value)
        else for (const [, property, setting] of value.matchAll(/(fill|stroke|stroke-width)\s*:\s*([^;]+)/g)) clone.setAttribute(property!, setting!.trim())
      }
      to.append(clone)
      if (!isShape) copy(child, clone)
    }
  }
  copy(file.documentElement, stage)
  document.body.append(stage)
  try {
    return trace(stage)
  } finally {
    stage.remove()
  }
}

function trace(stage: SVGSVGElement) {
  const found: { points: DOMPoint[]; color: string; width: number }[] = []
  const shapes = [...stage.querySelectorAll<SVGGeometryElement>(GEOMETRY.join(','))]
  if (shapes.length === 0) throw new Error('There are no shapes in this file. Text and pictures have to be converted to paths first.')
  let left = Infinity, top = Infinity, right = -Infinity, bottom = -Infinity
  const lengths = shapes.map((shape) => shape.getTotalLength())
  const step = Math.max(lengths.reduce((a, b) => a + b, 0) / MAX_POINTS, 1e-6)
  shapes.forEach((shape, index) => {
    const length = lengths[index]!
    const matrix = shape.getCTM()
    if (!matrix || !(length > 0)) return
    const style = getComputedStyle(shape)
    const color = style.stroke !== 'none' ? style.stroke : style.fill
    if (color === 'none') return
    const width = style.stroke === 'none' ? 0 : parseFloat(style.strokeWidth) * Math.sqrt(Math.abs(matrix.a * matrix.d - matrix.b * matrix.c))
    const samples = Math.max(2, Math.min(400, Math.ceil(length / step)))
    const distance = length / samples
    let points: DOMPoint[] = []
    let previous: DOMPoint | undefined
    const finish = () => {
      if (points.length > 1) found.push({ points, color, width })
      points = []
    }
    for (let i = 0; i <= samples; i++) {
      const raw = shape.getPointAtLength(i * distance)
      // One path element can consist of several lines; the pen has to be lifted between them.
      if (previous && Math.hypot(raw.x - previous.x, raw.y - previous.y) > distance * 1.05) finish()
      previous = raw
      const p = raw.matrixTransform(matrix)
      points.push(p)
      left = Math.min(left, p.x); right = Math.max(right, p.x); top = Math.min(top, p.y); bottom = Math.max(bottom, p.y)
    }
    finish()
  })
  if (found.length === 0) throw new Error('The shapes in this file have no lines or fills to draw.')
  const width = right - left, height = bottom - top, side = Math.max(width, height)
  const aspectRatio = Math.min(5, Math.max(0.2, width / Math.max(height, 1e-6)))
  const fit = (value: number, start: number, size: number) => (size > 0 ? Math.round(((value - start) / size) * SCALE) : SCALE / 2)
  const strokes = found.map(({ points, color, width: line }) => ({
    color: nearestInk(color),
    brush: Math.min(BRUSHES - 1, Math.max(0, Math.round((line / side - 0.0025) / 0.0019))),
    points: simplify(points, side * 0.0012).map((p): [number, number] => [fit(p.x, left, width), fit(p.y, top, height)]),
  }))
  // The app draws the most significant strokes first, and only those at low complexity.
  const reach = (s: Stroke) => s.points.slice(1).reduce((sum, p, i) => sum + Math.hypot(p[0] - s.points[i]![0], p[1] - s.points[i]![1]), 0)
  strokes.sort((a, b) => reach(b) - reach(a))
  if (strokes.length > SCALE) throw new Error(`This picture has ${strokes.length} lines; a template can have at most 2000.`)
  return { strokes, aspectRatio }
}

/** Ramer-Douglas-Peucker: drops points that are closer than [tolerance] to the line without them. */
function simplify(points: DOMPoint[], tolerance: number): DOMPoint[] {
  const keep = new Set([0, points.length - 1])
  const open: [number, number][] = [[0, points.length - 1]]
  while (open.length) {
    const [from, to] = open.pop()!
    const a = points[from]!, b = points[to]!
    const length = Math.hypot(b.x - a.x, b.y - a.y)
    let farthest = -1, most = tolerance
    for (let i = from + 1; i < to; i++) {
      const p = points[i]!
      const distance = length < 1e-9
        ? Math.hypot(p.x - a.x, p.y - a.y)
        : Math.abs((b.x - a.x) * (a.y - p.y) - (a.x - p.x) * (b.y - a.y)) / length
      if (distance > most) { most = distance; farthest = i }
    }
    if (farthest > 0) { keep.add(farthest); open.push([from, farthest], [farthest, to]) }
  }
  return [...keep].sort((a, b) => a - b).map((i) => points[i]!)
}

function nearestInk(css: string): number {
  const [r = 0, g = 0, b = 0] = (css.match(/[\d.]+/g) ?? []).map(Number)
  const max = Math.max(r, g, b), min = Math.min(r, g, b)
  if (max < 40 || (max - min) / max < 0.25) return 0
  const channels = (hex: string) => [1, 3, 5].map((i) => parseInt(hex.slice(i, i + 2), 16))
  const distances = INKS.map((ink) => Math.hypot(...channels(ink).map((c, i) => c - [r, g, b][i]!)))
  return distances.indexOf(Math.min(...distances.slice(1)))
}
