import '@fontsource-variable/inter/wght.css'
import './styles.css'
import { QueryCache, QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { StrictMode } from 'react'
import { createRoot } from 'react-dom/client'
import { BrowserRouter, NavLink, Navigate, Route, Routes } from 'react-router-dom'
import { ApiError } from './api'
import { Account } from './pages/Account'
import { Drawings } from './pages/Drawings'
import { Overview } from './pages/Overview'
import { Premium } from './pages/Premium'
import { Templates } from './pages/Templates'
import { User, Users } from './pages/Users'
import { SignedIn, useAccount } from './session'

const client = new QueryClient({
  queryCache: new QueryCache({
    onError: (error, query) => {
      // The session ended while the dashboard was open: ask who it is, which shows the login form.
      if (error instanceof ApiError && error.status === 401 && query.queryKey[0] !== '/me') client.resetQueries({ queryKey: ['/me'] })
    },
  }),
  defaultOptions: {
    queries: { staleTime: 30_000, retry: (count, error) => count < 2 && !(error instanceof ApiError && error.status >= 400 && error.status < 500) },
  },
})

function Shell() {
  const { username, signOut } = useAccount()
  return (
    <div className="shell">
      <aside>
        <p className="brand"><img src="/icon.svg" alt="" width="28" height="28" /> DoodleFlow</p>
        <nav aria-label="Main">
          <NavLink to="/" end>Overview</NavLink>
          <NavLink to="/users">Users</NavLink>
          <NavLink to="/drawings">Drawings</NavLink>
          <NavLink to="/templates">Templates</NavLink>
          <NavLink to="/premium">Premium</NavLink>
          <NavLink to="/account">Account</NavLink>
        </nav>
        <p className="who"><span className="muted">{username}</span> <button className="link" onClick={signOut}>Sign out</button></p>
      </aside>
      <main>
        <Routes>
          <Route path="/" element={<Overview />} />
          <Route path="/users" element={<Users />} />
          <Route path="/users/:id" element={<User />} />
          <Route path="/drawings" element={<Drawings />} />
          <Route path="/templates" element={<Templates />} />
          <Route path="/premium" element={<Premium />} />
          <Route path="/account" element={<Account />} />
          <Route path="*" element={<Navigate to="/" replace />} />
        </Routes>
      </main>
    </div>
  )
}

createRoot(document.getElementById('root')!).render(
  <StrictMode>
    <QueryClientProvider client={client}>
      <BrowserRouter><SignedIn><Shell /></SignedIn></BrowserRouter>
    </QueryClientProvider>
  </StrictMode>,
)
