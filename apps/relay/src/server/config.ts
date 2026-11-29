import { readFileSync } from 'node:fs'
import { fileURLToPath } from 'node:url'
import type { PairEntry } from '@sora/protocol'

export interface RelayConfig {
  host: string
  port: number
  dataDir: string
  certPath: string | null
  keyPath: string | null
  caPath: string | null
  version: string
  entries: PairEntry[]
}

const DEFAULT_PORT = 8443

function readEnv(env: NodeJS.ProcessEnv, primary: string, legacy: string): string | undefined {
  const value = env[primary]?.trim()
  if (value) return value
  const legacyValue = env[legacy]?.trim()
  return legacyValue ? legacyValue : undefined
}

export function loadConfig(env: NodeJS.ProcessEnv = process.env): RelayConfig {
  const version = readVersion()
  const rawPort = readEnv(env, 'SORA_PORT', 'SUPERPI_PORT')
  const port = rawPort ? Number.parseInt(rawPort, 10) : DEFAULT_PORT
  if (!Number.isFinite(port) || port < 0 || port > 65535) {
    throw new Error(`invalid SORA_PORT: ${rawPort}`)
  }
  const certPath = readEnv(env, 'SORA_CERT', 'SUPERPI_CERT') ?? null
  const keyPath = readEnv(env, 'SORA_KEY', 'SUPERPI_KEY') ?? null
  if (keyPath !== null && certPath === null) {
    throw new Error('SORA_KEY requires SORA_CERT')
  }
  return {
    host: readEnv(env, 'SORA_HOST', 'SUPERPI_HOST') ?? '0.0.0.0',
    port,
    dataDir:
      readEnv(env, 'SORA_DATA_DIR', 'SUPERPI_DATA_DIR') ??
      fileURLToPath(new URL('../../data/', import.meta.url)),
    certPath,
    keyPath,
    caPath: readEnv(env, 'SORA_CA', 'SUPERPI_CA') ?? null,
    version,
    entries: readEntries(env),
  }
}

function readEntries(env: NodeJS.ProcessEnv): PairEntry[] {
  const entries: PairEntry[] = []
  const publicOrigin = readEnv(env, 'SORA_PUBLIC_ORIGIN', 'SUPERPI_PUBLIC_ORIGIN')
  if (publicOrigin) entries.push({ kind: 'public', origin: publicOrigin })
  const lanOrigin = readEnv(env, 'SORA_LAN_ORIGIN', 'SUPERPI_LAN_ORIGIN')
  if (lanOrigin) entries.push({ kind: 'lan', origin: lanOrigin })
  return entries
}

function readVersion(): string {
  const raw = readFileSync(fileURLToPath(new URL('../../package.json', import.meta.url)), 'utf8')
  const parsed: unknown = JSON.parse(raw)
  if (typeof parsed === 'object' && parsed !== null && 'version' in parsed && typeof parsed.version === 'string') {
    return parsed.version
  }
  return '0.0.0'
}
