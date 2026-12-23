import { useQuery, useQueryClient } from '@tanstack/react-query'
import { createContext, type FormEvent, type ReactNode, useContext, useState } from 'react'
import { type Account, api, ApiError } from './api'

const Session = createContext<(Account & { signOut: () => Promise<void> }) | undefined>(undefined)

export function useAccount() {
  const account = useContext(Session)
  if (!account) throw new Error('not signed in')
  return { ...account, canEdit: account.role === 'admin' }
}

/** Shows the dashboard to somebody who is signed in and the login form to everybody else. */
export function SignedIn({ children }: { children: ReactNode }) {
  const client = useQueryClient()
  const { data, error, isPending, refetch } = useQuery({ queryKey: ['/me'], queryFn: () => api<Account>('/me'), staleTime: Infinity })
  if (isPending) return null
  if (error && !(error instanceof ApiError && error.status === 401)) {
    return <main className="login"><p className="empty" role="alert">{error.message} <button onClick={() => refetch()}>Try again</button></p></main>
  }
  if (error || !data) return <Login onSignedIn={(account) => { client.clear(); client.setQueryData(['/me'], account); refetch() }} />
  const signOut = async () => {
    await api('/logout', { method: 'POST' })
    window.location.assign('/')
  }
  return <Session value={{ ...data, signOut }}>{children}</Session>
}

function Login({ onSignedIn }: { onSignedIn: (account: Account) => void }) {
  const [error, setError] = useState('')
  const [isBusy, setBusy] = useState(false)
  const submit = async (event: FormEvent<HTMLFormElement>) => {
    event.preventDefault()
    setBusy(true)
    setError('')
    try {
      onSignedIn(await api<Account>('/login', { method: 'POST', body: Object.fromEntries(new FormData(event.currentTarget)) }))
    } catch (problem) {
      setError((problem as Error).message)
      setBusy(false)
    }
  }
  return (
    <main className="login">
      <form className="card" onSubmit={submit}>
        <img src="/icon.svg" alt="" width="48" height="48" />
        <h1>DoodleFlow Admin</h1>
        <label className="field">User name<input name="username" autoComplete="username" required autoFocus /></label>
        <label className="field">Password<input name="password" type="password" autoComplete="current-password" required /></label>
        {error && <p className="notice bad" role="alert">{error}</p>}
        <button className="primary" disabled={isBusy}>Sign in</button>
      </form>
    </main>
  )
}
