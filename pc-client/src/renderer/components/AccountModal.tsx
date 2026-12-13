import { useState } from 'react'
import { AlertTriangle, CheckCircle2, ShieldCheck, Trash2, UserPlus, Users, X } from 'lucide-react'
import type { AccountRecord } from '../../shared/types'
import { OFFLINE_WARNING } from '../../shared/constants'
import { avatarUrl, mvx, STEVE_FALLBACK_SVG } from '../services/client'

export default function AccountModal({
  open,
  accounts,
  activeAccountId,
  onClose,
  onChanged,
  notify,
}: {
  open: boolean
  accounts: AccountRecord[]
  activeAccountId: string | null
  onClose: () => void
  onChanged: () => Promise<void>
  notify: (kind: 'success' | 'error' | 'info', title: string, detail?: string) => void
}) {
  const [mode, setMode] = useState<'select' | 'offline' | 'elyby'>('select')
  const [offlineName, setOfflineName] = useState('')
  const [elyUser, setElyUser] = useState('')
  const [elyPass, setElyPass] = useState('')
  const [elyTotp, setElyTotp] = useState('')
  const [busy, setBusy] = useState(false)

  if (!open) return null

  const handleMicrosoft = async () => {
    setBusy(true)
    try {
      const acc = await mvx().accounts.signInMicrosoft()
      await onChanged()
      notify('success', 'Microsoft Account Connected', `Signed in as ${acc.username}`)
      onClose()
    } catch (e) {
      notify('error', 'Microsoft Sign-In Failed', e instanceof Error ? e.message : 'Sign-in cancelled.')
    } finally {
      setBusy(false)
    }
  }

  const handleElyBy = async () => {
    if (!elyUser.trim() || !elyPass) {
      notify('error', 'Missing Credentials', 'Enter your Ely.by username/email and password.')
      return
    }
    setBusy(true)
    try {
      const effectivePass = elyTotp.trim() ? `${elyPass}:${elyTotp.trim()}` : elyPass
      const acc = await mvx().accounts.signInElyBy(elyUser.trim(), effectivePass)
      setElyUser('')
      setElyPass('')
      setElyTotp('')
      setMode('select')
      await onChanged()
      notify('success', 'Ely.by Account Connected', `Signed in as ${acc.username}`)
      onClose()
    } catch (e) {
      notify('error', 'Ely.by Sign-In Failed', e instanceof Error ? e.message : 'Authentication failed.')
    } finally {
      setBusy(false)
    }
  }

  const handleOffline = async () => {
    setBusy(true)
    try {
      const acc = await mvx().accounts.addOffline(offlineName)
      setOfflineName('')
      setMode('select')
      await onChanged()
      notify('success', 'Offline Profile Ready', `Active offline player: ${acc.username}`)
      onClose()
    } catch (e) {
      notify('error', 'Invalid Username', e instanceof Error ? e.message : 'Could not create offline account.')
    } finally {
      setBusy(false)
    }
  }

  return (
    <div className="fixed inset-0 z-50 flex items-center justify-center bg-black/75 p-4 backdrop-blur-sm">
      <div className="mvx-card w-full max-w-md p-5">
        <div className="flex items-start justify-between gap-4 border-b border-white/[0.06] pb-3">
          <div>
            <h2 className="text-base font-bold text-white">Accounts</h2>
            <p className="mt-0.5 text-xs text-[#A1A1AA]">Switch players or sign in with Microsoft, Ely.by, or Offline Mode.</p>
          </div>
          <button onClick={onClose} className="rounded p-1 text-[#64748B] hover:bg-white/[0.06] hover:text-white"><X size={16} /></button>
        </div>

        {mode === 'select' ? (
          <div className="mt-4 space-y-2.5">
            <button
              disabled={busy}
              onClick={() => void handleMicrosoft()}
              className="flex w-full items-center gap-3 rounded-md border border-white/[0.09] bg-[#141417] px-3.5 py-3 text-left transition hover:border-white/30 hover:bg-[#1B2438]"
            >
              <div className="grid h-9 w-9 shrink-0 place-items-center rounded-md border border-white/[0.08] bg-[#18181B]">
                <svg width={18} height={18} viewBox="0 0 21 21" aria-hidden="true">
                  <rect x="1" y="1" width="9" height="9" fill="#F25022" />
                  <rect x="11" y="1" width="9" height="9" fill="#7FBA00" />
                  <rect x="1" y="11" width="9" height="9" fill="#00A4EF" />
                  <rect x="11" y="11" width="9" height="9" fill="#FFB900" />
                </svg>
              </div>
              <div className="flex-1">
                <p className="text-xs font-bold text-[#F8FAFC]">Continue with Microsoft</p>
                <p className="text-[11px] text-[#94A3B8]">Official Xbox &amp; Minecraft Java authentication.</p>
              </div>
            </button>

            <button
              disabled={busy}
              onClick={() => setMode('elyby')}
              className="flex w-full items-center gap-3 rounded-md border border-white/[0.09] bg-[#141417] px-3.5 py-3 text-left transition hover:border-white/30 hover:bg-[#1A1A20]"
            >
              <div className="grid h-9 w-9 shrink-0 place-items-center">
                <svg width={24} height={24} viewBox="0 0 24 24" aria-hidden="true">
                  <path d="M5 4h14v3.5H9v3.2h8.5V14H9v3.5h10V21H5V4z" fill="#22C55E" />
                </svg>
              </div>
              <div className="flex-1">
                <p className="text-xs font-bold text-[#F8FAFC]">Continue with Ely.by</p>
                <p className="text-[11px] text-[#A1A1AA]">Custom skins &amp; capes synced automatically via authserver.ely.by.</p>
              </div>
            </button>

            <button
              disabled={busy}
              onClick={() => setMode('offline')}
              className="flex w-full items-center gap-3 rounded-md border border-white/[0.08] bg-[#141417] px-3.5 py-3 text-left transition hover:border-white/[0.16] hover:bg-[#1A1A20]"
            >
              <div className="grid h-9 w-9 shrink-0 place-items-center rounded-md border border-white/[0.08] bg-[#18181B] text-[#94A3B8]">
                <UserPlus size={18} />
              </div>
              <div className="flex-1">
                <p className="text-xs font-bold text-[#F8FAFC]">Continue with Offline Account</p>
                <p className="text-[11px] text-[#94A3B8]">Local username for single-player, LAN, and offline servers.</p>
              </div>
            </button>

            {accounts.length > 0 && (
              <div className="pt-2">
                <p className="mb-2 flex items-center gap-1.5 text-[11px] font-semibold text-[#94A3B8]">
                  <Users size={12} /> Saved Accounts ({accounts.length})
                </p>
                <div className="max-h-52 space-y-1.5 overflow-y-auto pr-1">
                  {accounts.map(acc => {
                    const active = acc.id === activeAccountId
                    return (
                      <div key={acc.id} className={`flex items-center gap-3 rounded-md border px-3 py-2 ${active ? 'border-[#8B5CF6]/70 bg-[#1B2438]' : 'border-white/[0.06] bg-[#141417]'}`}>
                        <img
                          src={avatarUrl(acc.username, acc.uuid, 36)}
                          onError={e => { e.currentTarget.src = STEVE_FALLBACK_SVG }}
                          alt={acc.username}
                          className="pixelated h-8 w-8 rounded-sm bg-[#0E0E11]"
                        />
                        <div className="min-w-0 flex-1">
                          <div className="flex items-center gap-2">
                            <span className="truncate text-xs font-bold text-white">{acc.username}</span>
                            <span className={`rounded px-1.5 py-0.5 text-[9px] font-bold uppercase ${acc.type === 'microsoft' ? 'bg-[#22C55E]/15 text-[#22C55E]' : acc.type === 'elyby' ? 'bg-emerald-500/15 text-emerald-300' : 'bg-amber-500/15 text-amber-300'}`}>
                              {acc.type === 'microsoft' ? 'MS' : acc.type === 'elyby' ? 'ELY.BY' : 'OFFLINE'}
                            </span>
                          </div>
                          <p className="truncate font-mono text-[10px] text-[#64748B]">{acc.uuid}</p>
                        </div>
                        {active ? (
                          <span className="inline-flex items-center gap-1 text-[11px] font-semibold text-[#22C55E]"><CheckCircle2 size={13} /> Active</span>
                        ) : (
                          <button
                            onClick={async () => { await mvx().accounts.setActive(acc.id); await onChanged(); notify('info', 'Account Switched', `Active player: ${acc.username}`); onClose() }}
                            className="mvx-btn-ghost !px-2.5 !py-1 text-[11px]"
                          >Use</button>
                        )}
                        <button
                          onClick={async () => { await mvx().accounts.remove(acc.id); await onChanged(); notify('info', 'Account Removed', acc.username) }}
                          className="rounded p-1.5 text-[#64748B] hover:bg-rose-500/15 hover:text-rose-300"
                          title="Remove account"
                        ><Trash2 size={13} /></button>
                      </div>
                    )
                  })}
                </div>
              </div>
            )}
          </div>
        ) : mode === 'elyby' ? (
          <div className="mt-4 space-y-3">
            <div className="flex items-center gap-2.5">
              <svg width={22} height={22} viewBox="0 0 24 24" aria-hidden="true">
                <path d="M5 4h14v3.5H9v3.2h8.5V14H9v3.5h10V21H5V4z" fill="#22C55E" />
              </svg>
              <div>
                <p className="text-xs font-bold text-white">Sign in with Ely.by</p>
                <p className="text-[11px] text-[#A1A1AA]">Authenticates via authserver.ely.by</p>
              </div>
            </div>
            <input
              value={elyUser}
              onChange={e => setElyUser(e.target.value)}
              placeholder="Ely.by username or email"
              className="mvx-input w-full text-xs"
              autoFocus
            />
            <div className="grid grid-cols-2 gap-2">
              <input
                type="password"
                value={elyPass}
                onChange={e => setElyPass(e.target.value)}
                onKeyDown={e => { if (e.key === 'Enter') void handleElyBy() }}
                placeholder="Password"
                className="mvx-input w-full text-xs"
              />
              <input
                value={elyTotp}
                onChange={e => setElyTotp(e.target.value)}
                onKeyDown={e => { if (e.key === 'Enter') void handleElyBy() }}
                placeholder="2FA Code (optional)"
                className="mvx-input w-full text-xs"
              />
            </div>
            <div className="flex justify-end gap-2 pt-1">
              <button onClick={() => setMode('select')} className="mvx-btn-ghost">Back</button>
              <button disabled={busy || !elyUser.trim() || !elyPass} onClick={() => void handleElyBy()} className="mvx-btn-primary">
                {busy ? 'Signing in...' : 'Sign in with Ely.by'}
              </button>
            </div>
          </div>
        ) : (
          <div className="mt-4 space-y-3.5">
            <div className="flex items-start gap-2 rounded-md border border-amber-500/25 bg-amber-500/10 p-3 text-[11px] leading-relaxed text-amber-200">
              <AlertTriangle size={15} className="mt-0.5 shrink-0 text-amber-400" />
              <span>{OFFLINE_WARNING}</span>
            </div>
            <div>
              <label className="block text-[11px] font-bold uppercase tracking-wider text-[#94A3B8]">Offline Username (3–16 chars)</label>
              <input
                value={offlineName}
                onChange={e => setOfflineName(e.target.value)}
                onKeyDown={e => { if (e.key === 'Enter') void handleOffline() }}
                maxLength={16}
                placeholder="e.g. KervsDev"
                className="mvx-input mt-1.5 w-full font-mono text-xs"
                autoFocus
              />
            </div>
            <div className="flex justify-end gap-2">
              <button onClick={() => setMode('select')} className="mvx-btn-ghost">Back</button>
              <button disabled={busy || offlineName.trim().length < 3} onClick={() => void handleOffline()} className="mvx-btn-primary">
                {busy ? 'Creating...' : 'Create & Select'}
              </button>
            </div>
          </div>
        )}
      </div>
    </div>
  )
}
