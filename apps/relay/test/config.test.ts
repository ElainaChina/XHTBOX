import { describe, expect, it } from 'vitest'
import { loadConfig } from '../src/server/config.ts'

describe('relay config environment compatibility', () => {
  it('uses SORA_* variables as the primary configuration source', () => {
    const config = loadConfig({
      SORA_HOST: '127.0.0.1',
      SORA_PORT: '9443',
      SORA_DATA_DIR: '/var/lib/sora',
      SORA_CERT: '/etc/sora/server.crt',
      SORA_KEY: '/etc/sora/server.key',
      SORA_CA: '/etc/sora/ca.crt',
      SORA_PUBLIC_ORIGIN: 'https://relay.example.com',
      SORA_LAN_ORIGIN: 'https://192.168.1.20:9443',
    })
    expect(config).toMatchObject({
      host: '127.0.0.1',
      port: 9443,
      dataDir: '/var/lib/sora',
      certPath: '/etc/sora/server.crt',
      keyPath: '/etc/sora/server.key',
      caPath: '/etc/sora/ca.crt',
    })
    expect(config.entries).toEqual([
      { kind: 'public', origin: 'https://relay.example.com' },
      { kind: 'lan', origin: 'https://192.168.1.20:9443' },
    ])
  })

  it('falls back to legacy SUPERPI_* variables without changing port or TLS semantics', () => {
    const config = loadConfig({
      SUPERPI_HOST: '0.0.0.0',
      SUPERPI_PORT: '8443',
      SUPERPI_DATA_DIR: '/srv/legacy-relay-data',
      SUPERPI_CERT: '/srv/legacy-relay/server.crt',
      SUPERPI_KEY: '/srv/legacy-relay/server.key',
      SUPERPI_CA: '/srv/legacy-relay/ca.crt',
      SUPERPI_PUBLIC_ORIGIN: 'https://legacy.example.com',
    })
    expect(config).toMatchObject({
      host: '0.0.0.0',
      port: 8443,
      dataDir: '/srv/legacy-relay-data',
      certPath: '/srv/legacy-relay/server.crt',
      keyPath: '/srv/legacy-relay/server.key',
      caPath: '/srv/legacy-relay/ca.crt',
    })
    expect(config.entries).toEqual([{ kind: 'public', origin: 'https://legacy.example.com' }])
  })

  it('prefers SORA_* values when both prefixes are present', () => {
    const config = loadConfig({
      SORA_HOST: '127.0.0.1',
      SORA_PORT: '7000',
      SUPERPI_HOST: '0.0.0.0',
      SUPERPI_PORT: '9999',
    })
    expect(config.host).toBe('127.0.0.1')
    expect(config.port).toBe(7000)
  })

  it('keeps default listen host, port, and data directory when nothing is configured', () => {
    const config = loadConfig({})
    expect(config.host).toBe('0.0.0.0')
    expect(config.port).toBe(8443)
    expect(config.dataDir.replace(/\\/g, '/').endsWith('/data/')).toBe(true)
    expect(config.certPath).toBeNull()
    expect(config.keyPath).toBeNull()
  })

  it('rejects invalid ports and a key without a certificate', () => {
    expect(() => loadConfig({ SORA_PORT: 'not-a-port' })).toThrow(/invalid SORA_PORT/)
    expect(() => loadConfig({ SORA_PORT: '70000' })).toThrow(/invalid SORA_PORT/)
    expect(() => loadConfig({ SORA_KEY: '/etc/sora/server.key' })).toThrow(/SORA_KEY requires SORA_CERT/)
  })
})
