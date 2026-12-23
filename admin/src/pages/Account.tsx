import { type FormEvent, useState } from 'react'
import { api } from '../api'
import { Card, PageHeader } from '../components'
import { useAccount } from '../session'

export function Account() {
  const { username, canEdit } = useAccount()
  const [message, setMessage] = useState<{ text: string; isError: boolean }>()
  const submit = async (event: FormEvent<HTMLFormElement>) => {
    event.preventDefault()
    const form = event.currentTarget
    const { current, next, again } = Object.fromEntries(new FormData(form)) as Record<string, string>
    if (next !== again) return setMessage({ text: 'The new passwords are different.', isError: true })
    try {
      await api('/password', { method: 'POST', body: { current, next } })
      form.reset()
      setMessage({ text: 'Password changed. Other devices were signed out.', isError: false })
    } catch (problem) {
      setMessage({ text: (problem as Error).message, isError: true })
    }
  }
  return (
    <>
      <PageHeader title="Account" />
      <Card title="Change password" className="narrow">
        <p className="muted">Signed in as {username}{canEdit ? '' : ' (can look, not change)'}. Accounts are created and removed on the server.</p>
        <form onSubmit={submit}>
          <input type="hidden" name="username" autoComplete="username" value={username} />
          <label className="field">Current password<input name="current" type="password" autoComplete="current-password" required /></label>
          <label className="field">New password, at least 12 characters<input name="next" type="password" autoComplete="new-password" minLength={12} required /></label>
          <label className="field">New password again<input name="again" type="password" autoComplete="new-password" minLength={12} required /></label>
          {message && <p className={`notice ${message.isError ? 'bad' : 'good'}`} role={message.isError ? 'alert' : 'status'}>{message.text}</p>}
          <div className="actions"><button className="primary">Change password</button></div>
        </form>
      </Card>
    </>
  )
}
