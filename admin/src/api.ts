/** The answers of the server; see server/src/app.ts. */
export type Role = 'admin' | 'viewer'
export interface Account { username: string; role: Role }
export interface Share { name: string; count: number }
export interface Totals { activeUsers: number; newUsers: number; drawings: number; failures: number; canvasRuns: number; tokens: number }
export interface Day { date: string; activeUsers: number; newUsers: number; photos: number; templates: number; tokens: number }
export interface Overview {
  current: Totals; previous: Totals; totalUsers: number; daily: Day[]
  qualities: Share[]; styles: Share[]; complexities: Share[]; outcomes: Share[]
  templates: (Share & { id: string })[]; versions: Share[]; languages: Share[]
}
export interface User {
  id: string; firstSeenAt: number; lastSeenAt: number; appVersion: string; androidVersion: string; language: string
  tokenBalance: number | null; drawings: number; tokens: number
}
export interface UserDetail extends User { opens: number; canvasRuns: number; daily: Day[]; qualities: Share[] }
export interface Page<T> { total: number; pageSize: number; items: T[] }
export interface UserPage extends Page<User> { languages: string[]; appVersions: string[] }
export interface Generation {
  id: string; userId: string; at: number; templateId: string | null; templateName: string | null; style: string; complexity: string
  quality: string | null; outcome: string; tokens: number; strokes: number; durationMillis: number
}
export interface QualityUse {
  name: string; attempts: number; count: number; failures: number; averageMillis: number | null; averageStrokes: number | null; tokens: number
}
export interface Sales { sales: number; income: number }
export interface PremiumOverview extends Page<{
  id: string; productId: string; purchasedAt: number; endsAt: number; price: number | null; lastSeenAt: number; isRefunded: boolean
}> { isConfigured: boolean; active: number; withoutPrice: number; current: Sales; previous: Sales }
export interface TemplateContent {
  name: string; category: string; complexity: string; isPremium: boolean; aspectRatio: number; strokes: string; isPublished: boolean
}
export interface Template extends TemplateContent { id: string; drawings: number; recentDrawings: number; users: number }

export class ApiError extends Error {
  constructor(readonly status: number, message: string) { super(message) }
}

export async function api<T>(path: string, options: { method?: string; body?: unknown } = {}): Promise<T> {
  let response: Response
  try {
    response = await fetch(`/api${path}`, {
      method: options.method ?? 'GET',
      headers: options.body === undefined ? undefined : { 'Content-Type': 'application/json' },
      body: options.body === undefined ? undefined : JSON.stringify(options.body),
    })
  } catch {
    throw new ApiError(0, 'The server cannot be reached.')
  }
  if (response.status === 204) return undefined as T
  const answer = await response.json().catch(() => ({}))
  if (!response.ok) throw new ApiError(response.status, answer.message ?? `The server answered with an error (${response.status}).`)
  return answer
}

/** Leaves out empty filters. Days are counted in the time zone of this computer. */
export function search(values: Record<string, string | number | null | undefined>): string {
  const params = new URLSearchParams({ offset: String(-new Date().getTimezoneOffset()) })
  for (const [name, value] of Object.entries(values)) if (value != null && value !== '') params.set(name, String(value))
  return `?${params}`
}
