import { EventEmitter } from "node:events";
import fs from "node:fs";
import http from "node:http";
import os from "node:os";
import path from "node:path";
import type { ChildProcess } from "node:child_process";
import { afterEach, describe, expect, it } from "vitest";
import type { DesktopHostStatusEvent } from "../src/shared/bridge.js";
import {
  fetchActiveRunCount,
  hasChildExited,
  HostManager,
  locateHostLaunchSpec,
  normalizePathForJvm,
  notifySystemWake,
  probeHealth,
  readServeLock,
  resolveSoraHome,
  serveLockPath,
} from "../src/main/host-manager.js";

const tempDirs: string[] = [];

function makeTempDir(prefix: string): string {
  const dir = fs.mkdtempSync(path.join(os.tmpdir(), prefix));
  tempDirs.push(dir);
  return dir;
}

afterEach(() => {
  while (tempDirs.length > 0) {
    const dir = tempDirs.pop();
    if (dir) fs.rmSync(dir, { recursive: true, force: true });
  }
});

describe("host-manager", () => {
  it("resolves ~/.sora by default and honors SORA_HOME", () => {
    const homeRoot = makeTempDir("sora-home-root-");

    expect(resolveSoraHome({}, homeRoot)).toBe(path.join(homeRoot, ".sora"));
    expect(resolveSoraHome({ SORA_HOME: "/custom/sora-home" }, homeRoot)).toBe("/custom/sora-home");
  });

  it("parses valid serve.lock and rejects malformed payloads", () => {
    const dir = makeTempDir("sora-lock-");
    const lockFile = serveLockPath(dir);
    fs.mkdirSync(path.dirname(lockFile), { recursive: true });

    fs.writeFileSync(
      lockFile,
      JSON.stringify({ pid: 4321, port: 45123, token: "tok_secret", startedAt: 1700000000 }),
      "utf8",
    );
    expect(readServeLock(lockFile)).toEqual({
      pid: 4321,
      port: 45123,
      token: "tok_secret",
      startedAt: 1700000000,
    });

    fs.writeFileSync(lockFile, JSON.stringify({ pid: 1, port: 0, token: "" }), "utf8");
    expect(readServeLock(lockFile)).toBeNull();
  });

  it("verifies bearer token during loopback health probe", async () => {
    const server = http.createServer((req, res) => {
      if (req.url === "/api/v1/health" && req.headers.authorization === "Bearer valid-secret") {
        res.writeHead(200, { "Content-Type": "application/json" });
        res.end('{"ok":true}');
      } else {
        res.writeHead(401);
        res.end();
      }
    });

    await new Promise<void>((resolve) => server.listen(0, "127.0.0.1", resolve));
    const addr = server.address();
    if (!addr || typeof addr === "string") throw new Error("Expected TCP address");

    try {
      expect(await probeHealth(addr.port, "valid-secret")).toBe(true);
      expect(await probeHealth(addr.port, "wrong-secret")).toBe(false);
    } finally {
      await new Promise<void>((resolve) => server.close(() => resolve()));
    }
  });

  it("attaches to existing healthy daemon without owning it and deduplicates concurrent connects", async () => {
    const server = http.createServer((req, res) => {
      if (req.url === "/api/v1/health" && req.headers.authorization === "Bearer shared-tok") {
        res.writeHead(200, { "Content-Type": "application/json" });
        res.end('{"ok":true}');
      } else {
        res.writeHead(404);
        res.end();
      }
    });
    await new Promise<void>((resolve) => server.listen(0, "127.0.0.1", resolve));
    const addr = server.address();
    if (!addr || typeof addr === "string") throw new Error("Expected TCP address");

    const homeDir = makeTempDir("sora-home-");
    const lockFile = serveLockPath(homeDir);
    fs.mkdirSync(path.dirname(lockFile), { recursive: true });
    fs.writeFileSync(
      lockFile,
      JSON.stringify({ pid: 99999, port: addr.port, token: "shared-tok" }),
      "utf8",
    );

    try {
      const manager = new HostManager({ homeDir });
      const [c1, c2] = await Promise.all([manager.ensureConnected(), manager.ensureConnected()]);
      expect(c1).toEqual(c2);
      expect(c1.port).toBe(addr.port);
      expect(c1.ownedSidecar).toBe(false);
      await manager.shutdownIfOwned();
    } finally {
      await new Promise<void>((resolve) => server.close(() => resolve()));
    }
  });

  it("locates sidecar java runtime before fallback binary and normalizes Windows UNC paths", () => {
    expect(normalizePathForJvm("\\\\?\\C:\\Sora")).toBe("C:\\Sora");
    expect(normalizePathForJvm("\\\\?\\UNC\\server\\share")).toBe("\\\\server\\share");

    const resDir = makeTempDir("sora-res-");
    const sidecar = path.join(resDir, "sidecar");
    fs.mkdirSync(path.join(sidecar, "runtime", "bin"), { recursive: true });
    fs.mkdirSync(path.join(sidecar, "lib"), { recursive: true });
    const javaBin =
      process.platform === "win32"
        ? path.join(sidecar, "runtime", "bin", "java.exe")
        : path.join(sidecar, "runtime", "bin", "java");
    fs.writeFileSync(javaBin, "stub", "utf8");

    const spec = locateHostLaunchSpec({
      homeDir: "/tmp/sp-home",
      resourceDir: resDir,
    });
    expect(spec?.kind).toBe("sidecar");
    expect(spec?.command).toBe(javaBin);
    expect(spec?.args).toContain("serve");
    const launcherName = process.platform === "win32" ? "sora.bat" : "sora";
    expect(spec?.args).toContain(`-Dsora.launcher=${path.join(sidecar, "bin", launcherName)}`);
  });

  it("detects exited children across both exitCode and signalCode", () => {
    expect(hasChildExited({ exitCode: null, signalCode: null })).toBe(false);
    expect(hasChildExited({ exitCode: 0, signalCode: null })).toBe(true);
    expect(hasChildExited({ exitCode: null, signalCode: "SIGTERM" })).toBe(true);
  });

  it("queries active run count from host status and returns null on error", async () => {
    const server = http.createServer((req, res) => {
      if (req.url === "/api/v1/status" && req.headers.authorization === "Bearer status-tok") {
        res.writeHead(200, { "Content-Type": "application/json" });
        res.end(JSON.stringify({ busySessionsCount: 3 }));
      } else {
        res.writeHead(401);
        res.end();
      }
    });
    await new Promise<void>((resolve) => server.listen(0, "127.0.0.1", resolve));
    const addr = server.address();
    if (!addr || typeof addr === "string") throw new Error("Expected TCP address");

    try {
      expect(await fetchActiveRunCount(addr.port, "status-tok")).toBe(3);
      expect(await fetchActiveRunCount(addr.port, "wrong-tok")).toBeNull();
    } finally {
      await new Promise<void>((resolve) => server.close(() => resolve()));
    }
  });

  it("auto-respawns crashed owned sidecar and trips circuit breaker on crash loop", async () => {
    const homeDir = makeTempDir("sora-supervise-");
    const statuses: DesktopHostStatusEvent[] = [];
    const crashes: Array<{ code: number | null; signal: NodeJS.Signals | null }> = [];
    let spawnCount = 0;
    const children: Array<EventEmitter & { pid: number; exitCode: number | null; signalCode: NodeJS.Signals | null; kill: () => boolean }> = [];
    let activePort = 0;
    let activeToken = "";

    const manager = new HostManager({
      homeDir,
      restartBackoffMs: [10, 10, 10],
      crashWindowMs: 60_000,
      maxCrashesInWindow: 3,
      startupTimeoutMs: 2_000,
      jitterFn: (ms) => ms,
      onStatusChange: (ev) => statuses.push(ev),
      onCrashRecord: (details) => crashes.push({ code: details.code, signal: details.signal }),
      locateLaunchSpecFn: () => ({ kind: "binary", command: "/fake/sora", args: ["serve"] }),
      readServeLockFn: () =>
        activePort > 0 ? { pid: 1000 + spawnCount, port: activePort, token: activeToken } : null,
      probeHealthFn: async (port, token) => port === activePort && token === activeToken && activePort > 0,
      spawnProcessFn: () => {
        spawnCount += 1;
        activePort = 41000 + spawnCount;
        activeToken = `tok-${spawnCount}`;
        const fakeChild = Object.assign(new EventEmitter(), {
          pid: 1000 + spawnCount,
          exitCode: null as number | null,
          signalCode: null as NodeJS.Signals | null,
          kill: () => {
            fakeChild.exitCode = 0;
            return true;
          },
        });
        children.push(fakeChild);
        return fakeChild as unknown as ChildProcess;
      },
    });

    const initial = await manager.ensureConnected();
    expect(initial.port).toBe(41001);
    expect(initial.ownedSidecar).toBe(true);

    // Crash #1 -> auto-respawns
    children[0].exitCode = 137;
    activePort = 0;
    children[0].emit("exit", 137, null);
    await new Promise((r) => setTimeout(r, 120));
    expect(spawnCount).toBe(2);
    expect(statuses.some((s) => s.status === "restarting")).toBe(true);
    expect(statuses.some((s) => s.status === "restarted" && s.connection?.port === 41002)).toBe(true);

    // Crash #2 -> auto-respawns
    children[1].exitCode = 1;
    activePort = 0;
    children[1].emit("exit", 1, null);
    await new Promise((r) => setTimeout(r, 120));
    expect(spawnCount).toBe(3);

    // Crash #3 -> hits maxCrashesInWindow (3), trips breaker and emits crashed without spawning #4
    children[2].exitCode = 1;
    activePort = 0;
    children[2].emit("exit", 1, null);
    await new Promise((r) => setTimeout(r, 120));
    expect(spawnCount).toBe(3);
    expect(crashes).toHaveLength(3);
    expect(statuses[statuses.length - 1]?.status).toBe("crashed");

    await manager.shutdownIfOwned();
  });

  it("notifies /api/v1/system/wake on system resume", async () => {
    let wakeHits = 0;
    const server = http.createServer((req, res) => {
      if (req.method === "POST" && req.url === "/api/v1/system/wake" && req.headers.authorization === "Bearer wake-tok") {
        wakeHits += 1;
        res.writeHead(200, { "Content-Type": "application/json" });
        res.end('{"ok":true}');
      } else if (req.url === "/api/v1/health" && req.headers.authorization === "Bearer wake-tok") {
        res.writeHead(200, { "Content-Type": "application/json" });
        res.end('{"ok":true}');
      } else {
        res.writeHead(401);
        res.end();
      }
    });
    await new Promise<void>((resolve) => server.listen(0, "127.0.0.1", resolve));
    const addr = server.address();
    if (!addr || typeof addr === "string") throw new Error("Expected TCP address");

    try {
      expect(await notifySystemWake(addr.port, "wake-tok")).toBe(true);
      expect(wakeHits).toBe(1);

      const homeDir = makeTempDir("sora-wake-");
      const lockFile = serveLockPath(homeDir);
      fs.mkdirSync(path.dirname(lockFile), { recursive: true });
      fs.writeFileSync(lockFile, JSON.stringify({ pid: 99999, port: addr.port, token: "wake-tok" }), "utf8");
      const manager = new HostManager({ homeDir });
      await manager.ensureConnected();
      await manager.handleSystemWake();
      expect(wakeHits).toBe(2);
    } finally {
      await new Promise<void>((resolve) => server.close(() => resolve()));
    }
  });
});
