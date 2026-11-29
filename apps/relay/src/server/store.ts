import { mkdirSync } from 'node:fs'
import path from 'node:path'
import { DatabaseSync } from 'node:sqlite'
import type { SuperHostInfo } from '@superpi/protocol'

export interface AccountRecord {
  id: string
  secretHash: string
  createdAt: number
}

export interface DeviceRecord {
  id: string
  name: string
  platform: string
  tokenHash: string
  createdAt: number
  lastSeen: number
  revoked: boolean
}

export type PairCodeStatus = 'ok' | 'missing' | 'used' | 'expired' | 'too_many_attempts'

const PAIR_CODE_ATTEMPTS = 5

export class RelayStore {
  private readonly db: DatabaseSync

  constructor(dataDir: string) {
    mkdirSync(dataDir, { recursive: true })
    this.db = new DatabaseSync(path.join(dataDir, 'relay.db'))
    this.db.exec('PRAGMA journal_mode = WAL')
    this.db.exec(`
      CREATE TABLE IF NOT EXISTS accounts (
        id TEXT PRIMARY KEY,
        secret_hash TEXT NOT NULL,
        created_at INTEGER NOT NULL
      );
      CREATE TABLE IF NOT EXISTS devices (
        id TEXT PRIMARY KEY,
        name TEXT NOT NULL,
        platform TEXT NOT NULL,
        token_hash TEXT NOT NULL UNIQUE,
        created_at INTEGER NOT NULL,
        last_seen INTEGER NOT NULL,
        revoked INTEGER NOT NULL DEFAULT 0
      );
      CREATE TABLE IF NOT EXISTS pair_codes (
        code TEXT PRIMARY KEY,
        created_at INTEGER NOT NULL,
        expires_at INTEGER NOT NULL,
        used_at INTEGER,
        attempts INTEGER NOT NULL DEFAULT 0
      );
      CREATE TABLE IF NOT EXISTS memory_leases (
        name TEXT PRIMARY KEY,
        device_id TEXT NOT NULL,
        lease_id TEXT NOT NULL,
        expires_at INTEGER NOT NULL
      );
      CREATE TABLE IF NOT EXISTS super_host (
        singleton_id INTEGER PRIMARY KEY CHECK (singleton_id = 1),
        device_id TEXT NOT NULL,
        epoch INTEGER NOT NULL,
        updated_at INTEGER NOT NULL,
        updated_by TEXT
      );
      CREATE TABLE IF NOT EXISTS super_state_snapshots (
        singleton_id INTEGER PRIMARY KEY CHECK (singleton_id = 1),
        epoch INTEGER NOT NULL,
        revision INTEGER NOT NULL,
        host_device_id TEXT NOT NULL,
        updated_at INTEGER NOT NULL,
        sha256 TEXT NOT NULL,
        payload_gzip BLOB NOT NULL
      );
      CREATE TABLE IF NOT EXISTS user_profile (
        singleton_id INTEGER PRIMARY KEY CHECK (singleton_id = 1),
        nickname TEXT NOT NULL DEFAULT '',
        avatar_data_url TEXT,
        updated_at INTEGER NOT NULL DEFAULT 0
      );
    `)
    this.ensureValidExistingSuperHost()
  }

  close(): void {
    this.db.close()
  }

  get database(): DatabaseSync {
    return this.db
  }

  account(): AccountRecord | null {
    const row = this.db.prepare('SELECT id, secret_hash, created_at FROM accounts LIMIT 1').get() as
      | { id: string; secret_hash: string; created_at: number }
      | undefined
    if (!row) return null
    return { id: row.id, secretHash: row.secret_hash, createdAt: row.created_at }
  }

  createAccount(id: string, secretHash: string, now: number): AccountRecord {
    this.db.prepare('INSERT INTO accounts (id, secret_hash, created_at) VALUES (?, ?, ?)').run(id, secretHash, now)
    return { id, secretHash, createdAt: now }
  }

  createDevice(device: Omit<DeviceRecord, 'revoked'>, _now: number): DeviceRecord {
    this.db
      .prepare('INSERT INTO devices (id, name, platform, token_hash, created_at, last_seen, revoked) VALUES (?, ?, ?, ?, ?, ?, 0)')
      .run(device.id, device.name, device.platform, device.tokenHash, device.createdAt, device.lastSeen)
    return { ...device, revoked: false }
  }

  ensureSuperHostIfUnset(deviceId: string, now: number): { superHost: SuperHostInfo; assigned: boolean } | null {
    this.db.exec('BEGIN IMMEDIATE')
    try {
      const target = this.db
        .prepare('SELECT id, revoked FROM devices WHERE id = ?')
        .get(deviceId) as { id: string; revoked: number } | undefined
      if (!target || target.revoked !== 0) {
        this.db.exec('COMMIT')
        return null
      }
      const existingHost = this.db
        .prepare('SELECT device_id FROM super_host WHERE singleton_id = 1')
        .get() as { device_id: string } | undefined
      if (existingHost) {
        this.db.exec('COMMIT')
        const current = this.superHost()
        return current ? { superHost: current, assigned: false } : null
      }
      const snapshot = this.db
        .prepare('SELECT epoch FROM super_state_snapshots WHERE singleton_id = 1')
        .get() as { epoch: number } | undefined
      const nextEpoch = snapshot ? Math.max(1, snapshot.epoch + 1) : 1
      this.db
        .prepare('INSERT INTO super_host (singleton_id, device_id, epoch, updated_at, updated_by) VALUES (1, ?, ?, ?, ?)')
        .run(deviceId, nextEpoch, now, deviceId)
      this.db.exec('COMMIT')
      const current = this.superHost()
      return current ? { superHost: current, assigned: true } : null
    } catch (error) {
      try {
        this.db.exec('ROLLBACK')
      } catch {}
      throw error
    }
  }

  deviceByTokenHash(tokenHash: string): DeviceRecord | null {
    const row = this.db
      .prepare('SELECT id, name, platform, token_hash, created_at, last_seen, revoked FROM devices WHERE token_hash = ?')
      .get(tokenHash) as DeviceRow | undefined
    return row ? toDevice(row) : null
  }

  listDevices(): DeviceRecord[] {
    const rows = this.db
      .prepare('SELECT id, name, platform, token_hash, created_at, last_seen, revoked FROM devices ORDER BY created_at')
      .all() as unknown as DeviceRow[]
    return rows.map(toDevice)
  }

  revokeDevice(
    id: string,
    now: number,
    eligibleFallbackIds?: ReadonlySet<string>,
  ): 'revoked' | 'already_revoked' | 'not_found' {
    this.db.exec('BEGIN IMMEDIATE')
    try {
      const existing = this.db
        .prepare('SELECT id, revoked FROM devices WHERE id = ?')
        .get(id) as { id: string; revoked: number } | undefined
      if (!existing) {
        this.db.exec('COMMIT')
        return 'not_found'
      }
      if (existing.revoked !== 0) {
        this.db.exec('COMMIT')
        return 'already_revoked'
      }
      this.db.prepare('UPDATE devices SET revoked = 1, last_seen = ? WHERE id = ? AND revoked = 0').run(now, id)
      this.db.prepare('DELETE FROM memory_leases WHERE device_id = ?').run(id)
      const currentHost = this.db
        .prepare('SELECT device_id, epoch FROM super_host WHERE singleton_id = 1')
        .get() as { device_id: string; epoch: number } | undefined
      if (currentHost && currentHost.device_id === id) {
        const candidates = this.db
          .prepare('SELECT id FROM devices WHERE revoked = 0 ORDER BY created_at ASC, rowid ASC')
          .all() as unknown as Array<{ id: string }>
        const fallback = eligibleFallbackIds
          ? candidates.find((c) => eligibleFallbackIds.has(c.id))
          : candidates[0]
        if (fallback) {
          this.db
            .prepare('UPDATE super_host SET device_id = ?, epoch = ?, updated_at = ?, updated_by = NULL WHERE singleton_id = 1')
            .run(fallback.id, currentHost.epoch + 1, now)
        } else {
          this.db.prepare('DELETE FROM super_host WHERE singleton_id = 1').run()
        }
      }
      this.db.exec('COMMIT')
      return 'revoked'
    } catch (error) {
      try {
        this.db.exec('ROLLBACK')
      } catch {}
      throw error
    }
  }

  renameDevice(id: string, name: string, now: number): DeviceRecord | null {
    const result = this.db
      .prepare('UPDATE devices SET name = ?, last_seen = ? WHERE id = ? AND revoked = 0')
      .run(name, now, id)
    if (Number(result.changes) === 0) return null
    const row = this.db
      .prepare('SELECT id, name, platform, token_hash, created_at, last_seen, revoked FROM devices WHERE id = ?')
      .get(id) as DeviceRow | undefined
    return row ? toDevice(row) : null
  }

  touchDevice(id: string, now: number): void {
    this.db.prepare('UPDATE devices SET last_seen = ? WHERE id = ?').run(now, id)
  }

  createPairCode(code: string, now: number, ttlMs: number): { expiresAt: number } {
    const expiresAt = now + ttlMs
    this.db
      .prepare('INSERT INTO pair_codes (code, created_at, expires_at, used_at, attempts) VALUES (?, ?, ?, NULL, 0)')
      .run(code, now, expiresAt)
    return { expiresAt }
  }

  consumePairCode(code: string, now: number): PairCodeStatus {
    const row = this.db
      .prepare('SELECT code, expires_at, used_at, attempts FROM pair_codes WHERE code = ?')
      .get(code) as { code: string; expires_at: number; used_at: number | null; attempts: number } | undefined
    if (!row) return 'missing'
    if (row.used_at !== null) return 'used'
    if (row.attempts >= PAIR_CODE_ATTEMPTS) return 'too_many_attempts'
    if (row.expires_at < now) return 'expired'
    this.db.prepare('UPDATE pair_codes SET used_at = ? WHERE code = ?').run(now, code)
    return 'ok'
  }

  registerPairCodeFailure(code: string): void {
    this.db.prepare('UPDATE pair_codes SET attempts = attempts + 1 WHERE code = ?').run(code)
  }

  acquireLease(
    name: string,
    deviceId: string,
    leaseId: string,
    now: number,
    ttlMs: number,
    minIntervalMs = 0,
    lastCompletedAt: number | null = null,
  ): { acquired: boolean; leaseId?: string; holderDeviceId?: string; expiresAt: number } {
    this.db.exec('BEGIN IMMEDIATE')
    try {
      if (minIntervalMs > 0 && lastCompletedAt !== null && now - lastCompletedAt < minIntervalMs) {
        this.db.exec('COMMIT')
        return {
          acquired: false,
          expiresAt: lastCompletedAt + minIntervalMs,
        }
      }
      const existing = this.db
        .prepare('SELECT device_id, expires_at FROM memory_leases WHERE name = ?')
        .get(name) as { device_id: string; expires_at: number } | undefined
      if (existing && existing.expires_at > now && existing.device_id !== deviceId) {
        const holder = this.db
          .prepare('SELECT revoked FROM devices WHERE id = ?')
          .get(existing.device_id) as { revoked: number } | undefined
        if (holder && holder.revoked === 0) {
          this.db.exec('COMMIT')
          return {
            acquired: false,
            holderDeviceId: existing.device_id,
            expiresAt: existing.expires_at,
          }
        }
      }
      const expiresAt = now + ttlMs
      this.db
        .prepare('INSERT OR REPLACE INTO memory_leases (name, device_id, lease_id, expires_at) VALUES (?, ?, ?, ?)')
        .run(name, deviceId, leaseId, expiresAt)
      this.db.exec('COMMIT')
      return { acquired: true, leaseId, expiresAt }
    } catch (error) {
      try {
        this.db.exec('ROLLBACK')
      } catch {}
      throw error
    }
  }

  releaseLease(name: string, deviceId: string, leaseId?: string): boolean {
    const result = leaseId
      ? this.db
          .prepare('DELETE FROM memory_leases WHERE name = ? AND device_id = ? AND lease_id = ?')
          .run(name, deviceId, leaseId)
      : this.db.prepare('DELETE FROM memory_leases WHERE name = ? AND device_id = ?').run(name, deviceId)
    return Number(result.changes) > 0
  }

  superHost(): SuperHostInfo | null {
    const row = this.db
      .prepare('SELECT device_id, epoch, updated_at, updated_by FROM super_host WHERE singleton_id = 1')
      .get() as { device_id: string; epoch: number; updated_at: number; updated_by: string | null } | undefined
    if (!row) return null
    const snap = this.db
      .prepare('SELECT epoch, revision, updated_at FROM super_state_snapshots WHERE singleton_id = 1')
      .get() as { epoch: number; revision: number; updated_at: number } | undefined
    const info: SuperHostInfo = {
      deviceId: row.device_id,
      epoch: row.epoch,
      updatedAt: row.updated_at,
      updatedBy: row.updated_by,
    }
    if (snap && snap.epoch === row.epoch) {
      info.snapshotRevision = snap.revision
      info.snapshotUpdatedAt = snap.updated_at
    }
    return info
  }

  setSuperHost(
    targetDeviceId: string,
    expectedEpoch: number | undefined,
    updatedBy: string,
    now: number,
  ): { ok: true; superHost: SuperHostInfo; changed: boolean } | { ok: false; code: 'not_found' | 'conflict'; message: string } {
    this.db.exec('BEGIN IMMEDIATE')
    try {
      const target = this.db
        .prepare('SELECT id, revoked FROM devices WHERE id = ?')
        .get(targetDeviceId) as { id: string; revoked: number } | undefined
      if (!target || target.revoked !== 0) {
        this.db.exec('COMMIT')
        return { ok: false, code: 'not_found', message: `unknown or revoked device: ${targetDeviceId}` }
      }
      const existing = this.db
        .prepare('SELECT device_id, epoch, updated_at, updated_by FROM super_host WHERE singleton_id = 1')
        .get() as { device_id: string; epoch: number; updated_at: number; updated_by: string | null } | undefined
      if (expectedEpoch !== undefined && existing && existing.epoch !== expectedEpoch) {
        this.db.exec('COMMIT')
        return {
          ok: false,
          code: 'conflict',
          message: `super host epoch mismatch: expected ${expectedEpoch}, current ${existing.epoch}`,
        }
      }
      if (existing && existing.device_id === targetDeviceId) {
        this.db.exec('COMMIT')
        return { ok: true, superHost: this.superHost()!, changed: false }
      }
      const snap = this.db
        .prepare('SELECT epoch FROM super_state_snapshots WHERE singleton_id = 1')
        .get() as { epoch: number } | undefined
      const baseEpoch = Math.max(existing?.epoch ?? 0, snap?.epoch ?? 0)
      const nextEpoch = baseEpoch + 1
      this.db
        .prepare(
          `INSERT INTO super_host (singleton_id, device_id, epoch, updated_at, updated_by)
           VALUES (1, ?, ?, ?, ?)
           ON CONFLICT(singleton_id) DO UPDATE SET
             device_id = excluded.device_id,
             epoch = excluded.epoch,
             updated_at = excluded.updated_at,
             updated_by = excluded.updated_by`,
        )
        .run(targetDeviceId, nextEpoch, now, updatedBy)
      this.db.exec('COMMIT')
      return { ok: true, superHost: this.superHost()!, changed: true }
    } catch (error) {
      try {
        this.db.exec('ROLLBACK')
      } catch {}
      throw error
    }
  }

  saveSuperSnapshot(
    deviceId: string,
    epoch: number,
    payloadGzip: Uint8Array,
    sha256Hex: string,
    now: number,
  ):
    | { ok: true; epoch: number; revision: number; updatedAt: number; sha256: string }
    | { ok: false; code: 'conflict'; message: string } {
    this.db.exec('BEGIN IMMEDIATE')
    try {
      const host = this.db
        .prepare('SELECT device_id, epoch FROM super_host WHERE singleton_id = 1')
        .get() as { device_id: string; epoch: number } | undefined
      if (!host || host.device_id !== deviceId || host.epoch !== epoch) {
        this.db.exec('COMMIT')
        return {
          ok: false,
          code: 'conflict',
          message: `stale or unauthorized super host snapshot push (expected ${host?.device_id ?? 'none'}@${host?.epoch ?? 0})`,
        }
      }
      const prev = this.db
        .prepare('SELECT revision FROM super_state_snapshots WHERE singleton_id = 1')
        .get() as { revision: number } | undefined
      const nextRevision = (prev?.revision ?? 0) + 1
      this.db
        .prepare(
          `INSERT INTO super_state_snapshots (singleton_id, epoch, revision, host_device_id, updated_at, sha256, payload_gzip)
           VALUES (1, ?, ?, ?, ?, ?, ?)
           ON CONFLICT(singleton_id) DO UPDATE SET
             epoch = excluded.epoch,
             revision = excluded.revision,
             host_device_id = excluded.host_device_id,
             updated_at = excluded.updated_at,
             sha256 = excluded.sha256,
             payload_gzip = excluded.payload_gzip`,
        )
        .run(epoch, nextRevision, deviceId, now, sha256Hex, payloadGzip)
      this.db.exec('COMMIT')
      return { ok: true, epoch, revision: nextRevision, updatedAt: now, sha256: sha256Hex }
    } catch (error) {
      try {
        this.db.exec('ROLLBACK')
      } catch {}
      throw error
    }
  }

  getSuperSnapshot(): SuperSnapshotRecord | null {
    const row = this.db
      .prepare('SELECT epoch, revision, host_device_id, updated_at, sha256, payload_gzip FROM super_state_snapshots WHERE singleton_id = 1')
      .get() as
      | {
          epoch: number
          revision: number
          host_device_id: string
          updated_at: number
          sha256: string
          payload_gzip: Uint8Array
        }
      | undefined
    if (!row) return null
    return {
      epoch: row.epoch,
      revision: row.revision,
      hostDeviceId: row.host_device_id,
      updatedAt: row.updated_at,
      sha256: row.sha256,
      payloadGzip: Buffer.from(row.payload_gzip),
    }
  }

  getUserProfile(): { nickname: string; avatarDataUrl: string | null; updatedAt: number } | null {
    const row = this.db
      .prepare('SELECT nickname, avatar_data_url, updated_at FROM user_profile WHERE singleton_id = 1')
      .get() as { nickname: string; avatar_data_url: string | null; updated_at: number } | undefined
    if (!row) return null
    return {
      nickname: row.nickname,
      avatarDataUrl: row.avatar_data_url ?? null,
      updatedAt: row.updated_at,
    }
  }

  putUserProfile(
    input: { nickname?: string; avatarDataUrl?: string | null; updatedAt?: number },
    now: number,
  ): { profile: { nickname: string; avatarDataUrl: string | null; updatedAt: number }; updated: boolean } {
    this.db.exec('BEGIN IMMEDIATE')
    try {
      const existing = this.getUserProfile()
      const incomingTs =
        typeof input.updatedAt === 'number' && Number.isFinite(input.updatedAt) && input.updatedAt > 0
          ? Math.floor(input.updatedAt)
          : now
      if (existing && existing.updatedAt > incomingTs) {
        this.db.exec('COMMIT')
        return { profile: existing, updated: false }
      }
      const nextNickname = input.nickname !== undefined ? input.nickname : (existing?.nickname ?? '')
      const nextAvatar = input.avatarDataUrl !== undefined ? input.avatarDataUrl : (existing?.avatarDataUrl ?? null)
      const nextUpdatedAt = existing ? Math.max(incomingTs, existing.updatedAt + (existing.updatedAt === incomingTs ? 1 : 0)) : incomingTs
      this.db
        .prepare(
          `INSERT INTO user_profile (singleton_id, nickname, avatar_data_url, updated_at)
           VALUES (1, ?, ?, ?)
           ON CONFLICT(singleton_id) DO UPDATE SET
             nickname = excluded.nickname,
             avatar_data_url = excluded.avatar_data_url,
             updated_at = excluded.updated_at`,
        )
        .run(nextNickname, nextAvatar, nextUpdatedAt)
      this.db.exec('COMMIT')
      return {
        profile: {
          nickname: nextNickname,
          avatarDataUrl: nextAvatar,
          updatedAt: nextUpdatedAt,
        },
        updated: true,
      }
    } catch (error) {
      try {
        this.db.exec('ROLLBACK')
      } catch {}
      throw error
    }
  }

  private ensureValidExistingSuperHost(): void {
    const existing = this.db
      .prepare('SELECT device_id FROM super_host WHERE singleton_id = 1')
      .get() as { device_id: string } | undefined
    if (!existing) return
    const dev = this.db
      .prepare('SELECT id, revoked FROM devices WHERE id = ?')
      .get(existing.device_id) as { id: string; revoked: number } | undefined
    if (!dev || dev.revoked !== 0) {
      this.db.prepare('DELETE FROM super_host WHERE singleton_id = 1').run()
    }
  }
}

export interface SuperSnapshotRecord {
  epoch: number
  revision: number
  hostDeviceId: string
  updatedAt: number
  sha256: string
  payloadGzip: Buffer
}

interface DeviceRow {
  id: string
  name: string
  platform: string
  token_hash: string
  created_at: number
  last_seen: number
  revoked: number
}

function toDevice(row: DeviceRow): DeviceRecord {
  return {
    id: row.id,
    name: row.name,
    platform: row.platform,
    tokenHash: row.token_hash,
    createdAt: row.created_at,
    lastSeen: row.last_seen,
    revoked: row.revoked !== 0,
  }
}
