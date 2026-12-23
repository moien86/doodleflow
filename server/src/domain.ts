/** The values the app knows, spelled like its Kotlin enums. */
export const CATEGORIES = ['LOVE', 'WORDS', 'ANIMALS', 'CHARACTERS', 'FLOWERS', 'NATURE'] as const
export const COMPLEXITIES = ['SIMPLE', 'MEDIUM', 'DETAILED', 'HIGH_DETAIL'] as const
export const STYLES = ['SKETCH', 'LINE_ART', 'PENCIL', 'ARTISTIC'] as const
export const QUALITIES = ['MAX', 'ULTRA', 'ULTRA_MAX'] as const
export const OUTCOMES = ['COMPLETED', 'FAILED', 'CANCELLED', 'NOT_ENOUGH_TOKENS'] as const

/** Number of ink colours and pen sizes a template can use. */
export const INKS = 6
export const BRUSHES = 4
/** Coordinates go from 0 to this. */
export const COORDINATE_SCALE = 2000
