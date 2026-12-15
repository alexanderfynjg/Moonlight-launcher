import { useEffect, useState } from 'react'
import { Check, Trash2 } from 'lucide-react'
import type { AccountRecord } from '../../shared/types'
import { mvx, resolveAccountAvatarAsync, resolveAccountAvatarSync, STEVE_FALLBACK_SVG } from '../services/client'

function MicrosoftLogo({ size = 14 }: { size?: number }) {
  return (
    <svg width={size} height={size} viewBox="0 0 21 21" aria-hidden="true" className="shrink-0">
      <rect x="1" y="1" width="9" height="9" fill="#F25022" />
      <rect x="11" y="1" width="9" height="9" fill="#7FBA00" />
      <rect x="1" y="11" width="9" height="9" fill="#00A4EF" />
      <rect x="11" y="11" width="9" height="9" fill="#FFB900" />
    </svg>
  )
}

function ElyByLogo({ size = 14 }: { size?: number }) {
  return (
    <svg width={size} height={size} viewBox="0 0 24 24" aria-hidden="true" className="shrink-0">
      <rect x="1" y="1" width="22" height="22" rx="6" fill="#26B968" />
      <path d="M7.5 6.5h9v2.6h-5.8v2.3h5.1v2.5h-5.1v2.5h5.8V19h-9V6.5z" fill="#FFFFFF" />
    </svg>
  )
}

function OfflineLogo({ size = 14 }: { size?: number }) {
  return (
    <svg
      width={size}
      height={size}
      viewBox="0 0 24 24"
      fill="none"
      stroke="currentColor"
      strokeWidth="2.2"
      strokeLinecap="round"
      strokeLinejoin="round"
      aria-hidden="true"
      className="shrink-0 text-[#D4D4D8]"
    >
      <path d="M2 2l20 20" />
      <path d="M8.5 16.5a5 5 0 0 1 7 0" />
      <path d="M5 12.859a10 10 0 0 1 5.17-2.69" />
      <path d="M19 12.859a10 10 0 0 0-2.007-1.523" />
      <path d="M12 20h.01" />
    </svg>
  )
}

type ProviderTab = 'microsoft' | 'elyby' | 'offline'

export default function AccountsPage({
  accounts,
  activeAccountId,
  onChanged,
  notify,
}: {
  accounts: AccountRecord[]
  activeAccountId: string | null
  onChanged: () => Promise<void>
  notify: (kind: 'success' | 'error' | 'info', title: string, detail?: string) => void
}) {
  const [provider, setProvider] = useState<ProviderTab>('elyby')
  const [offlineName, setOfflineName] = useState('')
  const [skinHeads, setSkinHeads] = useState<Record<string, string>>({})

  useEffect(() => {
    let cancelled = false
    const loadAll = () => {
      accounts.forEach(acc => {
        const key = acc.username.toLowerCase()
        void resolveAccountAvatarAsync(acc.username, acc.uuid, 64).then(url => {
          if (!cancelled) setSkinHeads(prev => (prev[key] === url ? prev : { ...prev, [key]: url }))
        })
      })
    }
    loadAll()
    window.addEventListener('minevex-skin-updated', loadAll)
    return () => { cancelled = true; window.removeEventListener('minevex-skin-updated', loadAll) }
  }, [accounts])
  const [elyLogin, setElyLogin] = useState('')
  const [elyPassword, setElyPassword] = useState('')
  const [busy, setBusy] = useState(false)

  const signInMs = async () => {
    setBusy(true)
    try {
      const acc = await mvx().accounts.signInMicrosoft()
      await onChanged()
      notify('success', 'Microsoft Account Added', `Signed in as ${acc.username}`)
    } catch (e) {
      notify('error', 'Microsoft Sign-In Failed', e instanceof Error ? e.message : 'Cancelled')
    } finally {
      setBusy(false)
    }
  }

  const addOffline = async () => {
    setBusy(true)
    try {
      const acc = await mvx().accounts.addOffline(offlineName)
      setOfflineName('')
      await onChanged()
      notify('success', 'Offline Profile Created', acc.username)
    } catch (e) {
      notify('error', 'Invalid Username', e instanceof Error ? e.message : 'Check username format')
    } finally {
      setBusy(false)
    }
  }

  const signInElyBy = async () => {
    setBusy(true)
    try {
      const acc = await mvx().accounts.signInElyBy(elyLogin, elyPassword)
      setElyLogin('')
      setElyPassword('')
      await onChanged()
      notify('success', 'Ely.by Account Added', `Signed in as ${acc.username}`)
    } catch (e) {
      notify('error', 'Ely.by Sign-In Failed', e instanceof Error ? e.message : String(e))
    } finally {
      setBusy(false)
    }
  }

  return (
    <div className="mx-auto grid max-w-[1160px] grid-cols-1 gap-5 lg:grid-cols-12">
      {/* LEFT PANEL: Saved Accounts */}
      <section className="flex flex-col rounded-[22px] border border-white/[0.11] bg-[#111114]/90 p-5 shadow-[0_14px_36px_rgba(0,0,0,0.42)] lg:col-span-6">
        <div className="mb-4 flex items-center gap-2.5">
          <h1 className="text-lg font-extrabold tracking-tight text-white">Accounts</h1>
          <span className="rounded-full border border-white/[0.10] bg-white/[0.07] px-2.5 py-0.5 text-[11px] font-bold text-[#A1A1AA]">
            {accounts.length} Saved
          </span>
        </div>

        <div className="space-y-2.5">
          {accounts.length === 0 ? (
            <div className="rounded-2xl border border-white/[0.08] bg-[#18181B]/60 p-6 text-center text-xs text-[#A1A1AA]">
              No accounts added yet. Sign in on the right to get started.
            </div>
          ) : (
            accounts.map(acc => {
              const active = acc.id === activeAccountId
              return (
                <div
                  key={acc.id}
                  className={`flex items-center gap-3.5 rounded-2xl px-3.5 py-3 transition ${
                    active
                      ? 'border-[1.5px] border-[#8B5CF6]/65 bg-[#8B5CF6]/12'
                      : 'border border-white/[0.09] bg-[#18181B]/72 hover:border-white/20'
                  }`}
                >
                  <img
                    src={skinHeads[acc.username.toLowerCase()] || resolveAccountAvatarSync(acc.username, acc.uuid, 64)}
                    onError={e => { e.currentTarget.src = STEVE_FALLBACK_SVG }}
                    alt={acc.username}
                    className="pixelated h-11 w-11 shrink-0 rounded-xl border border-white/[0.16] bg-[#09090B]"
                  />

                  <div className="min-w-0 flex-1">
                    <p className="truncate text-[15px] font-extrabold text-white">{acc.username}</p>
                    <p className="mt-0.5 inline-flex items-center gap-1.5 text-[11.5px] font-semibold text-[#A1A1AA]">
                      {acc.type === 'microsoft' ? (
                        <><MicrosoftLogo size={12} /> Microsoft</>
                      ) : acc.type === 'elyby' ? (
                        <><ElyByLogo size={13} /> Ely.by</>
                      ) : (
                        <><OfflineLogo size={13} /> Offline Mode</>
                      )}
                    </p>
                  </div>

                  {active ? (
                    <span className="inline-flex h-8 items-center gap-1.5 rounded-[10px] border border-[#A78BFA]/50 bg-[#8B5CF6]/25 px-3 text-[11.5px] font-bold text-[#E9D5FF]">
                      <span className="grid h-4 w-4 shrink-0 place-items-center rounded-full bg-white shadow-[0_0_0_2px_rgba(167,139,250,0.35)]">
                        <Check size={11} strokeWidth={4} className="text-[#7C3AED]" />
                      </span> Active
                    </span>
                  ) : (
                    <button
                      type="button"
                      onClick={async () => {
                        await mvx().accounts.setActive(acc.id)
                        await onChanged()
                        notify('info', 'Account Switched', acc.username)
                      }}
                      className="inline-flex h-8 items-center rounded-[10px] border border-white/[0.14] bg-white/[0.08] px-3.5 text-[11.5px] font-bold text-[#FAFAFA] transition hover:bg-white/[0.15]"
                    >
                      Use
                    </button>
                  )}

                  <button
                    type="button"
                    onClick={async () => {
                      await mvx().accounts.remove(acc.id)
                      await onChanged()
                      notify('info', 'Account Removed', acc.username)
                    }}
                    title="Remove account"
                    className="grid h-8 w-8 shrink-0 place-items-center rounded-[10px] border border-white/[0.10] bg-white/[0.05] text-[#A1A1AA] transition hover:border-rose-500/40 hover:text-rose-300"
                  >
                    <Trash2 size={13} />
                  </button>
                </div>
              )
            })
          )}
        </div>
      </section>

      {/* RIGHT PANEL: Add Account with 3 Crisp Provider Logo Tabs */}
      <section className="flex flex-col rounded-[22px] border border-white/[0.11] bg-[#111114]/90 p-5 shadow-[0_14px_36px_rgba(0,0,0,0.42)] lg:col-span-6">
        <div className="mb-4 flex items-center justify-between">
          <h2 className="text-lg font-extrabold tracking-tight text-white">Add Account</h2>
        </div>

        <div className="mb-4 grid grid-cols-3 gap-2">
          <button
            type="button"
            onClick={() => setProvider('microsoft')}
            className={`inline-flex h-11 items-center justify-center gap-2 rounded-[13px] text-xs font-bold transition ${
              provider === 'microsoft'
                ? 'border-[1.5px] border-[#A78BFA]/65 bg-white/[0.11] text-white'
                : 'border border-white/[0.10] bg-[#18181B]/80 text-[#D4D4D8] hover:border-white/25'
            }`}
          >
            <MicrosoftLogo size={14} /> Microsoft
          </button>

          <button
            type="button"
            onClick={() => setProvider('elyby')}
            className={`inline-flex h-11 items-center justify-center gap-2 rounded-[13px] text-xs font-bold transition ${
              provider === 'elyby'
                ? 'border-[1.5px] border-[#A78BFA]/65 bg-white/[0.11] text-white'
                : 'border border-white/[0.10] bg-[#18181B]/80 text-[#D4D4D8] hover:border-white/25'
            }`}
          >
            <ElyByLogo size={15} /> Ely.by
          </button>

          <button
            type="button"
            onClick={() => setProvider('offline')}
            className={`inline-flex h-11 items-center justify-center gap-2 rounded-[13px] text-xs font-bold transition ${
              provider === 'offline'
                ? 'border-[1.5px] border-[#A78BFA]/65 bg-white/[0.11] text-white'
                : 'border border-white/[0.10] bg-[#18181B]/80 text-[#D4D4D8] hover:border-white/25'
            }`}
          >
            <OfflineLogo size={14} /> Offline
          </button>
        </div>

        <div className="flex flex-1 flex-col justify-between rounded-2xl border border-white/[0.09] bg-[#09090B]/60 p-5">
          {provider === 'microsoft' && (
            <>
              <div className="space-y-4">
                <div className="flex items-center gap-3.5">
                  <MicrosoftLogo size={34} />
                  <div>
                    <h3 className="text-[15px] font-extrabold text-white">Sign in with Microsoft</h3>
                    <p className="mt-0.5 text-xs text-[#A1A1AA]">
                      Official Xbox Live &amp; Minecraft Java authentication for Realms &amp; online servers.
                    </p>
                  </div>
                </div>
              </div>
              <button
                type="button"
                disabled={busy}
                onClick={() => void signInMs()}
                className="mt-6 inline-flex h-11 w-full items-center justify-center gap-2 rounded-xl border border-white/[0.18] text-xs font-extrabold text-white transition hover:brightness-110 disabled:opacity-55"
                style={{ background: 'linear-gradient(135deg, #8B5CF6 0%, #7C3AED 100%)' }}
              >
                {busy ? 'Opening Microsoft Login...' : 'Continue with Microsoft'}
              </button>
            </>
          )}

          {provider === 'elyby' && (
            <>
              <div className="space-y-4">
                <div className="flex items-center gap-3.5">
                  <ElyByLogo size={34} />
                  <div>
                    <h3 className="text-[15px] font-extrabold text-white">Sign in with Ely.by</h3>
                    <p className="mt-0.5 text-xs text-[#A1A1AA]">
                      Custom skins &amp; capes synced automatically in-game.
                    </p>
                  </div>
                </div>

                <div className="space-y-2.5">
                  <input
                    value={elyLogin}
                    onChange={e => setElyLogin(e.target.value)}
                    placeholder="Username or email address"
                    className="h-10 w-full rounded-[11px] border border-white/[0.12] bg-[#18181B]/90 px-3.5 text-xs text-white placeholder-[#71717A] outline-none focus:border-[#8B5CF6]"
                  />
                  <input
                    type="password"
                    value={elyPassword}
                    onChange={e => setElyPassword(e.target.value)}
                    onKeyDown={e => { if (e.key === 'Enter' && elyLogin.trim() && elyPassword) void signInElyBy() }}
                    placeholder="Password"
                    className="h-10 w-full rounded-[11px] border border-white/[0.12] bg-[#18181B]/90 px-3.5 text-xs text-white placeholder-[#71717A] outline-none focus:border-[#8B5CF6]"
                  />
                </div>
              </div>

              <button
                type="button"
                disabled={busy || !elyLogin.trim() || !elyPassword}
                onClick={() => void signInElyBy()}
                className="mt-5 inline-flex h-11 w-full items-center justify-center rounded-xl border border-white/[0.18] text-xs font-extrabold text-white transition hover:brightness-110 disabled:opacity-50"
                style={{ background: 'linear-gradient(135deg, #8B5CF6 0%, #7C3AED 100%)' }}
              >
                {busy ? 'Signing in...' : 'Sign In with Ely.by'}
              </button>
            </>
          )}

          {provider === 'offline' && (
            <>
              <div className="space-y-4">
                <div className="flex items-center gap-3.5">
                  <OfflineLogo size={34} />
                  <div>
                    <h3 className="text-[15px] font-extrabold text-white">Add Offline Mode</h3>
                    <p className="mt-0.5 text-xs text-[#A1A1AA]">
                      Local profile for single-player, LAN, and offline-compatible servers.
                    </p>
                  </div>
                </div>

                <input
                  value={offlineName}
                  onChange={e => setOfflineName(e.target.value)}
                  onKeyDown={e => { if (e.key === 'Enter' && offlineName.trim().length >= 3) void addOffline() }}
                  placeholder="Username (3–16 characters)"
                  maxLength={16}
                  className="h-10 w-full rounded-[11px] border border-white/[0.12] bg-[#18181B]/90 px-3.5 text-xs text-white placeholder-[#71717A] outline-none focus:border-[#8B5CF6]"
                />
              </div>

              <button
                type="button"
                disabled={busy || offlineName.trim().length < 3}
                onClick={() => void addOffline()}
                className="mt-5 inline-flex h-11 w-full items-center justify-center rounded-xl border border-white/[0.18] text-xs font-extrabold text-white transition hover:brightness-110 disabled:opacity-50"
                style={{ background: 'linear-gradient(135deg, #8B5CF6 0%, #7C3AED 100%)' }}
              >
                {busy ? 'Adding...' : 'Add Offline Profile'}
              </button>
            </>
          )}
        </div>
      </section>
    </div>
  )
}
