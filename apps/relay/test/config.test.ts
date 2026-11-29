import { describe, expect, it } from 'vitest'
import { loadConfig } from '../src/server/config.ts'

describe('relay config environment', () => {
  it('uses SORA_* variables as the configuration source', () => {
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
