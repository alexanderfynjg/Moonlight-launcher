import { useState } from 'react'
import { AlertTriangle, Check, Copy, Terminal, X } from 'lucide-react'

export interface DiagnosticError {
  context: string
  message: string
  logs: string[]
}

type Classification = {
  category: string
  fix: string
  mod?: string
  missingClass?: string
  exception?: string
}

export function classifyError(message: string, logs: string[]): Classification {
  // Fabric prints the entrypoint owner and the missing class earlier in the log,
  // so this detector must scan all lines instead of only the tail used below.
  const fullLog = `${message}\n${logs.join('\n')}`
  const entrypoint = fullLog.match(/Could not execute entrypoint stage '[^']+'[^]*?provided by '([^']+)'/i)
  const missingClassMatch =
    fullLog.match(/NoClassDefFoundError:\s*([\w/$ .]+)/i) ||
    fullLog.match(/ClassNotFoundException:\s*([^\s:]+)/i)

  if (entrypoint && missingClassMatch) {
    const mod = entrypoint[1].trim()
    const missingClass = missingClassMatch[1].trim().replace(/[.\s]+$/, '')
    // A missing Fabric API class usually means the named mod was built against an API
    // that no longer exists in this Minecraft version, not that Fabric API is absent.
    const isFabricApiClass = /^net\/fabricmc\/fabric\/api\//i.test(missingClass.replace(/\./g, '/'))
    if (isFabricApiClass) {
      return {
        category: 'Outdated Mod Detected',
        fix: `The mod '${mod}' references '${missingClass}', a Fabric API class that is not available in this Minecraft/Fabric API version. Update '${mod}' to a build for this version, or remove '${mod}' if no update exists. Fabric API itself is present, so installing it again will not fix this.`,
        mod,
        missingClass,
      }
    }
    return {
      category: 'Missing Fabric API Module',
      fix: `Install or update Fabric API for this Minecraft version from the Mods tab, then launch again. The mod '${mod}' needs '${missingClass}', which is supplied by Fabric API. Do not disable '${mod}'.`,
      mod,
      missingClass,
    }
  }

  const blob = `${message}\n${logs.slice(-40).join('\n')}`.toLowerCase()
  if (blob.includes('outofmemory') || blob.includes('could not reserve enough space')) {
    return {
      category: 'Out of Memory (RAM)',
      fix: 'Open Profiles or Settings and adjust Maximum RAM Allocation (recommended 2.0 to 4.0 GB on 8 GB PCs).',
    }
  }
  if (blob.includes('unsupportedclassversion') || blob.includes('class file version') || blob.includes('java 21')) {
    return {
      category: 'Java Version Mismatch',
      fix: 'Minevex auto-installs the Java release required by your Minecraft version on Play. You can also open Settings -> Advanced Java Options -> Install Java.',
    }
  }
  if (blob.includes('modresolutionexception') || blob.includes('incompatible mod')) {
    return {
      category: 'Incompatible Mod Detected',
      fix: 'Open the Mods tab and toggle off recently added mods, or verify that Fabric API matches your exact Minecraft version.',
    }
  }
  if (entrypoint) {
    const mod = entrypoint[1].trim()
    return {
      category: 'Incompatible Mod Detected',
      fix: `Open the Mods tab and check '${mod}'. Update it or toggle off recently added mods, and make sure Fabric API matches your exact Minecraft version.`,
      mod,
    }
  }
  if (blob.includes('safety guard') || blob.includes('sha-1') || blob.includes('sha-256') || blob.includes('traversal')) {
    return {
      category: 'Safety Protection Triggered',
      fix: 'Minevex Safety Guard blocked an unsafe path, untrusted URL, or corrupted checksum. Retry the download.',
    }
  }
  if (blob.includes('timed out') || blob.includes('dns') || blob.includes('connect') || blob.includes('network')) {
    return {
      category: 'Network Connection Error',
      fix: 'Check your internet connection or firewall settings so Minevex Client can reach Mojang and Modrinth servers.',
    }
  }
  if (/description:|mixin transformation .* failed|bootstrapmethoderror|failed to initialize glfw|pixel format|nosuchmethoderror/i.test(fullLog)) {
    const normalized = fullLog
      .split('\n')
      .map(l => l.replace(/^\[\d{2}:\d{2}:\d{2}\]\s*/, '').trim())
      .filter(Boolean)
    const descIndex = normalized.findIndex(l => /^Description:/i.test(l))
    let exception = ''
    if (descIndex >= 0) {
      for (let j = descIndex + 1; j < Math.min(descIndex + 8, normalized.length); j++) {
        if (/(?:Exception|Error)\b/i.test(normalized[j])) {
          exception = normalized[j]
          break
        }
      }
      if (!exception && descIndex + 1 < normalized.length) exception = normalized[descIndex + 1]
    }
    return {
      category: 'Crash report',
      fix: exception
        ? `Minecraft wrote a crash report. The captured exception is "${exception}", shown at the top of the console tail below. Update or remove the mod named in its stack trace, then launch again.`
        : 'Minecraft wrote a crash report. Read the captured exception at the top of the console tail below, then update or remove the mod named in its stack trace and launch again.',
      exception,
    }
  }
  const reportLines = fullLog.split('\n').map(line =>
    line.replace(/^\[\d{2}:\d{2}:\d{2}\]\s*/, '').trim(),
  )
  const descriptionIndex = reportLines.findIndex(line => /^Description:/i.test(line))
  let exactReason = ''
  if (descriptionIndex >= 0) {
    exactReason = reportLines[descriptionIndex].replace(/^Description:\s*/i, '')
    const reportException = reportLines
      .slice(descriptionIndex + 1, descriptionIndex + 13)
      .find(line => /(?:Caused by:\s*)?[\w.$]*(?:Exception|Error):\s*\S/i.test(line))
    if (reportException) exactReason = reportException
  } else {
    const rootCauses = reportLines.filter(line => /^Caused by:\s*.+/i.test(line))
    const rootCause = rootCauses[rootCauses.length - 1]
    const exception = reportLines.find(line => /(?:Exception in thread|[\w.$]+(?:Exception|Error):)\s*\S/i.test(line))
    exactReason = rootCause || exception || ''
  }
  if (exactReason) {
    return {
      category: 'Crash report',
      fix: `Minecraft reported: "${exactReason}". Review the surrounding stack trace below to identify the failing mod or runtime component.`,
      exception: exactReason,
    }
  }
  return {
    category: 'Launch / Runtime Error',
    fix: 'Review the error details and console log tail below, or copy the report to troubleshoot the failing mod or setting.',
  }
}

export default function ErrorModal({
  error,
  onClose,
  onOpenConsole,
}: {
  error: DiagnosticError | null
  onClose: () => void
  onOpenConsole: () => void
}) {
  const [copied, setCopied] = useState(false)
  if (!error) return null

  const diag = classifyError(error.message, error.logs)
  const tail = error.logs.slice(-80)
  const eventLines = error.logs
    .filter(l => /\[SIGNAL\]|\[MODSYNC\]|\[UPDATE\]|\[SETTINGS\]|\[PROFILE\]|\[ACCOUNT\]|\[IMPORT\]|\[DOWNLOAD\]|\[SKINSYNC\]/.test(l))
    .slice(-60)
  const fullReport = [
    `Minevex Client Error Diagnostics`,
    `Context: ${error.context}`,
    `Category: ${diag.category}`,
    `Message: ${error.message}`,
    `Suggested Fix: ${diag.fix}`,
    ...(diag.mod ? [`Mod: ${diag.mod}`] : []),
    ...(diag.missingClass ? [`Missing Class: ${diag.missingClass}`] : []),
    ...(diag.exception ? [`Exception: ${diag.exception}`] : []),
    ...(eventLines.length > 0 ? ['', '--- Launcher Events (signals & mods sync) ---', ...eventLines] : []),
    '',
    '--- Recent Console Tail (Up to 80 Lines) ---',
    ...tail,
  ].join('\n')

  const handleCopy = () => {
    void navigator.clipboard.writeText(fullReport)
    setCopied(true)
    window.setTimeout(() => setCopied(false), 1800)
  }

  return (
    <div className="fixed inset-0 z-[90] flex items-center justify-center bg-black/70 p-4 backdrop-blur-sm">
      <div className="animate-pop w-full max-w-xl overflow-hidden rounded-2xl border border-rose-500/35 bg-[#18181B] shadow-2xl">
        <div className="flex items-center justify-between border-b border-[#27272A] bg-[#141417] px-5 py-3.5">
          <div className="flex items-center gap-2.5">
            <AlertTriangle size={16} className="text-rose-400" />
            <div>
              <h2 className="text-sm font-bold text-[#F8FAFC]">{diag.category}</h2>
              <p className="text-[11px] text-[#94A3B8]">{error.context}</p>
            </div>
          </div>
          <button onClick={onClose} className="rounded-lg p-1 text-[#94A3B8] hover:bg-white/[0.06] hover:text-white">
            <X size={15} />
          </button>
        </div>

        <div className="space-y-3.5 p-5">
          <div className="rounded-xl border border-rose-500/25 bg-rose-500/10 px-3.5 py-2.5 text-xs text-rose-200">
            {error.message}
          </div>

          <div className="rounded-xl border border-[#27272A] bg-[#141417] px-3.5 py-2.5">
            <p className="text-[11px] font-semibold text-[#F8FAFC]">Suggested Fix</p>
            <p className="mt-1 text-xs leading-relaxed text-[#94A3B8]">{diag.fix}</p>
            {(diag.mod || diag.missingClass || diag.exception) && (
              <div className="mt-2 flex flex-wrap gap-x-4 gap-y-1 text-[11px] text-[#94A3B8]">
                {diag.mod && <span>Mod: <span className="font-mono text-[#F8FAFC]">{diag.mod}</span></span>}
                {diag.missingClass && (
                  <span>Missing Class: <span className="font-mono text-[#F8FAFC]">{diag.missingClass}</span></span>
                )}
                {diag.exception && (
                  <span>Exception: <span className="font-mono text-[#F8FAFC]">{diag.exception}</span></span>
                )}
              </div>
            )}
          </div>

          {tail.length > 0 && (
            <div className="max-h-44 overflow-y-auto rounded-xl border border-[#27272A] bg-[#0E0E11] p-3 font-mono text-[10.5px] leading-relaxed text-[#94A3B8] select-text">
              {tail.map((line, i) => (
                <div key={i} className={/ERROR|Exception|Caused by/i.test(line) ? 'text-rose-400' : ''}>
                  {line}
                </div>
              ))}
            </div>
          )}

          <div className="flex items-center justify-end gap-2 pt-1">
            <button
              type="button"
              onClick={() => {
                onClose()
                onOpenConsole()
              }}
              className="mvx-btn-ghost py-2 text-xs"
            >
              <Terminal size={13} /> Open Console
            </button>
            <button type="button" onClick={handleCopy} className="mvx-btn-ghost py-2 text-xs">
              {copied ? <Check size={13} className="text-[#22C55E]" /> : <Copy size={13} />}
              {copied ? 'Copied' : 'Copy Error Report'}
            </button>
            <button type="button" onClick={onClose} className="mvx-btn-primary py-2 text-xs">
              Close
            </button>
          </div>
        </div>
      </div>
    </div>
  )
}
