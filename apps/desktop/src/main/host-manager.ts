import fs from "node:fs";
import http from "node:http";
import os from "node:os";
import path from "node:path";
import { spawn, spawnSync, type ChildProcess } from "node:child_process";
import type { DesktopHostStatusEvent, HostConnectionInfo } from "../shared/bridge.js";
import { readEnv } from "../shared/env.js";

const MAIN_CLASS = "io.github.sadami3066.sora.host.MainKt";
const MAX_SIDECAR_LOG_BYTES = 5 * 1024 * 1024;
const STARTUP_TIMEOUT_MS = 25_000;
const SHUTDOWN_WAIT_MS = 2_500;
const DEFAULT_RESTART_BACKOFF_MS = [1_000, 2_000, 4_000, 8_000];
const DEFAULT_CRASH_WINDOW_MS = 60_000;
const DEFAULT_MAX_CRASHES_IN_WINDOW = 5;

export interface ServeLockInfo {
  pid: number;
  port: number;
  token: string;
  startedAt?: number;
}

export interface HostLaunchSpec {
  command: string;
  args: string[];
  kind: "sidecar" | "binary";
}

export function resolveSoraHome(
  env: NodeJS.ProcessEnv = process.env,
  homeRoot: string = os.homedir(),
): string {
  const envHome = readEnv("SORA_HOME", env);
  if (envHome) return envHome;
  return homeRoot ? path.join(homeRoot, ".sora") : path.resolve(".sora");
}

export function normalizePathForJvm(inputPath: string): string {
  if (inputPath.startsWith("\\\\?\\UNC\\")) {
    return `\\\\${inputPath.slice(8)}`;
  }
  if (inputPath.startsWith("\\\\?\\")) {
    return inputPath.slice(4);
  }
  return inputPath;
}

export function serveLockPath(homeDir: string): string {
  return path.join(homeDir, "cache", "serve.lock");
}

export function readServeLock(lockFile: string): ServeLockInfo | null {
  try {
    const raw = fs.readFileSync(lockFile, "utf8").trim();
    if (!raw) return null;
    const parsed = JSON.parse(raw) as Partial<ServeLockInfo>;
    if (
      typeof parsed.pid !== "number" ||
      typeof parsed.port !== "number" ||
      parsed.port <= 0 ||
      parsed.port > 65535 ||
      typeof parsed.token !== "string" ||
      parsed.token.trim().length === 0
    ) {
      return null;
    }
    return {
      pid: parsed.pid,
      port: parsed.port,
      token: parsed.token,
      startedAt: typeof parsed.startedAt === "number" ? parsed.startedAt : undefined,
    };
  } catch {
    return null;
  }
}

export function sendLoopbackRequest(
  method: "GET" | "POST",
  pathname: string,
  port: number,
  token: string,
  timeoutMs = 1200,
): Promise<number | null> {
  return new Promise((resolve) => {
    const req = http.request(
      {
        hostname: "127.0.0.1",
        port,
        path: pathname,
        method,
        timeout: timeoutMs,
        headers: {
          Authorization: `Bearer ${token}`,
          "Content-Length": "0",
        },
      },
      (res) => {
        res.resume();
        resolve(res.statusCode ?? null);
      },
    );
    req.on("timeout", () => {
      req.destroy();
      resolve(null);
    });
    req.on("error", () => resolve(null));
    req.end();
  });
}

export async function probeHealth(port: number, token: string): Promise<boolean> {
  const status = await sendLoopbackRequest("GET", "/api/v1/health", port, token);
  return status === 200;
}

export async function requestShutdown(port: number, token: string): Promise<boolean> {
  const status = await sendLoopbackRequest("POST", "/api/v1/shutdown", port, token);
  return status !== null && status >= 200 && status <= 204;
}

export async function notifySystemWake(port: number, token: string): Promise<boolean> {
  const status = await sendLoopbackRequest("POST", "/api/v1/system/wake", port, token, 3_000);
  return status !== null && status >= 200 && status <= 204;
}

export function fetchActiveRunCount(port: number, token: string, timeoutMs = 1500): Promise<number | null> {
  return new Promise((resolve) => {
    const req = http.request(
      {
        hostname: "127.0.0.1",
        port,
        path: "/api/v1/status",
        method: "GET",
        timeout: timeoutMs,
        headers: {
          Authorization: `Bearer ${token}`,
        },
      },
      (res) => {
        if ((res.statusCode ?? 0) !== 200) {
          res.resume();
          resolve(null);
          return;
        }
        const chunks: Buffer[] = [];
        res.on("data", (chunk: Buffer) => chunks.push(chunk));
        res.on("end", () => {
          try {
            const parsed = JSON.parse(Buffer.concat(chunks).toString("utf8")) as {
              busySessionsCount?: unknown;
            };
            if (typeof parsed.busySessionsCount !== "number" || !Number.isFinite(parsed.busySessionsCount)) {
              resolve(null);
              return;
            }
            resolve(parsed.busySessionsCount > 0 ? parsed.busySessionsCount : 0);
          } catch {
            resolve(null);
          }
        });
        res.on("error", () => resolve(null));
      },
    );
    req.on("timeout", () => {
      req.destroy();
      resolve(null);
    });
    req.on("error", () => resolve(null));
    req.end();
  });
}

export function hasChildExited(child: Pick<ChildProcess, "exitCode" | "signalCode">): boolean {
  return child.exitCode !== null || child.signalCode !== null;
}

export function isValidSidecarDir(dir: string, platform: NodeJS.Platform = process.platform): boolean {
  const javaBin =
    platform === "win32"
      ? path.join(dir, "runtime", "bin", "java.exe")
      : path.join(dir, "runtime", "bin", "java");
  const libDir = path.join(dir, "lib");
  return fs.existsSync(javaBin) && fs.statSync(javaBin).isFile() && fs.existsSync(libDir) && fs.statSync(libDir).isDirectory();
}

export function locateHostLaunchSpec(options: {
  homeDir: string;
  resourceDir?: string | null;
  repoRoot?: string | null;
  platform?: NodeJS.Platform;
  envHostBin?: string | null;
}): HostLaunchSpec | null {
  const platform = options.platform ?? process.platform;
  const cleanHome = normalizePathForJvm(options.homeDir);
  const serveArgs = ["--home", cleanHome, "serve", "--port", "0"];

  const sidecarCandidates: string[] = [];
  if (options.resourceDir) {
    const cleanRes = normalizePathForJvm(options.resourceDir);
    sidecarCandidates.push(path.join(cleanRes, "sidecar"));
    sidecarCandidates.push(path.join(cleanRes, "resources", "sidecar"));
  }
  if (options.repoRoot) {
    sidecarCandidates.push(path.join(normalizePathForJvm(options.repoRoot), "apps", "desktop", "resources", "sidecar"));
  }

  for (const dir of sidecarCandidates) {
    if (isValidSidecarDir(dir, platform)) {
      const cleanDir = normalizePathForJvm(dir);
      const javaBin =
        platform === "win32"
          ? path.join(cleanDir, "runtime", "bin", "java.exe")
          : path.join(cleanDir, "runtime", "bin", "java");
      const launcherPath =
        platform === "win32"
          ? path.join(cleanDir, "bin", "sora.bat")
          : path.join(cleanDir, "bin", "sora");
      return {
        kind: "sidecar",
        command: javaBin,
        args: [
          "-Dfile.encoding=UTF-8",
          "-Dstdout.encoding=UTF-8",
          "-Dstderr.encoding=UTF-8",
          `-Dsora.launcher=${launcherPath}`,
          "-Xms64m",
          "-Xmx1g",
          "-cp",
          path.join(cleanDir, "lib", "*"),
          MAIN_CLASS,
          ...serveArgs,
        ],
      };
    }
  }

  const binCandidates: string[] = [];
  if (options.envHostBin?.trim()) {
    binCandidates.push(options.envHostBin.trim());
  }
  if (options.repoRoot) {
    const binName = platform === "win32" ? "sora.bat" : "sora";
    binCandidates.push(
      path.join(options.repoRoot, "apps", "host", "build", "install", "sora", "bin", binName),
    );
  }

  for (const binPath of binCandidates) {
    if (fs.existsSync(binPath) && fs.statSync(binPath).isFile()) {
      return {
        kind: "binary",
        command: binPath,
        args: serveArgs,
      };
    }
  }

  return null;
}

function rotateLogIfLarge(logFile: string): void {
  try {
    if (!fs.existsSync(logFile)) return;
    const st = fs.statSync(logFile);
    if (st.size > MAX_SIDECAR_LOG_BYTES) {
      fs.renameSync(logFile, `${logFile}.prev`);
    }
  } catch {
    return;
  }
}

function sleep(ms: number): Promise<void> {
  return new Promise((resolve) => setTimeout(resolve, ms));
}

async function killChildTree(child: ChildProcess): Promise<void> {
  if (hasChildExited(child)) return;
  if (child.pid && process.platform === "win32") {
    try {
      spawnSync("taskkill", ["/PID", String(child.pid), "/T", "/F"], {
        stdio: "ignore",
        windowsHide: true,
      });
    } catch {
      void 0;
    }
  }
  try {
    child.kill("SIGTERM");
  } catch {
    return;
  }

  const waitUntilExit = async (timeoutMs: number): Promise<boolean> => {
    const deadline = Date.now() + timeoutMs;
    while (Date.now() < deadline) {
      if (hasChildExited(child)) return true;
      await sleep(50);
    }
    return hasChildExited(child);
  };

  if (await waitUntilExit(600)) return;
  try {
    child.kill("SIGKILL");
  } catch {
    return;
  }
  await waitUntilExit(1000);
}

export interface SidecarCrashDetails {
  code: number | null;
  signal: NodeJS.Signals | null;
  timestamp: number;
}

export interface HostManagerOptions {
  homeDir?: string;
  resourceDir?: string | null;
  repoRoot?: string | null;
  onStatusChange?: (event: DesktopHostStatusEvent) => void;
  onCrashRecord?: (details: SidecarCrashDetails) => void;
  restartBackoffMs?: number[];
  crashWindowMs?: number;
  maxCrashesInWindow?: number;
  startupTimeoutMs?: number;
  jitterFn?: (ms: number) => number;
  probeHealthFn?: (port: number, token: string) => Promise<boolean>;
  readServeLockFn?: (lockFile: string) => ServeLockInfo | null;
  locateLaunchSpecFn?: () => HostLaunchSpec | null;
  spawnProcessFn?: (spec: HostLaunchSpec) => ChildProcess;
  notifySystemWakeFn?: (port: number, token: string) => Promise<boolean>;
}

export class HostManager {
  readonly homeDir: string;
  private readonly resourceDir: string | null;
  private readonly repoRoot: string | null;
  private readonly restartBackoffMs: number[];
  private readonly crashWindowMs: number;
  private readonly maxCrashesInWindow: number;
  private readonly startupTimeoutMs: number;
  private readonly jitterFn: (ms: number) => number;
  private readonly probeHealthFn: (port: number, token: string) => Promise<boolean>;
  private readonly readServeLockFn: (lockFile: string) => ServeLockInfo | null;
  private readonly locateLaunchSpecFn: (() => HostLaunchSpec | null) | null;
  private readonly spawnProcessFn: ((spec: HostLaunchSpec) => ChildProcess) | null;
  private readonly notifySystemWakeFn: (port: number, token: string) => Promise<boolean>;
  private connection: HostConnectionInfo | null = null;
  private child: ChildProcess | null = null;
  private owned = false;
  private shuttingDown = false;
  private inFlight: Promise<HostConnectionInfo> | null = null;
  private restartTimer: ReturnType<typeof setTimeout> | null = null;
  private recentCrashTimestamps: number[] = [];
  private restartAttempt = 0;
  private statusListener: ((event: DesktopHostStatusEvent) => void) | null = null;
  private crashListener: ((details: SidecarCrashDetails) => void) | null = null;

  constructor(options?: HostManagerOptions) {
    this.homeDir = options?.homeDir ?? resolveSoraHome();
    this.resourceDir = options?.resourceDir ?? null;
    this.repoRoot = options?.repoRoot ?? null;
    this.restartBackoffMs =
      options?.restartBackoffMs && options.restartBackoffMs.length > 0
        ? options.restartBackoffMs
        : DEFAULT_RESTART_BACKOFF_MS;
    this.crashWindowMs = options?.crashWindowMs ?? DEFAULT_CRASH_WINDOW_MS;
    this.maxCrashesInWindow = options?.maxCrashesInWindow ?? DEFAULT_MAX_CRASHES_IN_WINDOW;
    this.startupTimeoutMs = options?.startupTimeoutMs ?? STARTUP_TIMEOUT_MS;
    this.jitterFn =
      options?.jitterFn ?? ((ms: number) => Math.max(1, Math.round(ms * (0.75 + Math.random() * 0.5))));
    this.probeHealthFn = options?.probeHealthFn ?? probeHealth;
    this.readServeLockFn = options?.readServeLockFn ?? readServeLock;
    this.locateLaunchSpecFn = options?.locateLaunchSpecFn ?? null;
    this.spawnProcessFn = options?.spawnProcessFn ?? null;
    this.notifySystemWakeFn = options?.notifySystemWakeFn ?? notifySystemWake;
    this.statusListener = options?.onStatusChange ?? null;
    this.crashListener = options?.onCrashRecord ?? null;
  }

  setStatusListener(listener: ((event: DesktopHostStatusEvent) => void) | null): void {
    this.statusListener = listener;
  }

  setCrashListener(listener: ((details: SidecarCrashDetails) => void) | null): void {
    this.crashListener = listener;
  }

  async ensureConnected(): Promise<HostConnectionInfo> {
    if (this.shuttingDown) {
      throw new Error("Sora Desktop is shutting down.");
    }
    if (this.inFlight) {
      return this.inFlight;
    }
    this.inFlight = this.doEnsureConnected().finally(() => {
      this.inFlight = null;
    });
    return this.inFlight;
  }

  async reconnect(): Promise<HostConnectionInfo> {
    this.clearRestartTimer();
    this.recentCrashTimestamps = [];
    this.restartAttempt = 0;
    this.connection = null;
    return this.ensureConnected();
  }

  async handleSystemWake(): Promise<HostConnectionInfo | null> {
    if (this.shuttingDown) return null;
    this.clearRestartTimer();
    try {
      const conn = await this.ensureConnected();
      await this.notifySystemWakeFn(conn.port, conn.token).catch(() => false);
      return conn;
    } catch {
      return null;
    }
  }

  private clearRestartTimer(): void {
    if (this.restartTimer) {
      clearTimeout(this.restartTimer);
      this.restartTimer = null;
    }
  }

  private emitStatus(event: DesktopHostStatusEvent): void {
    try {
      this.statusListener?.(event);
    } catch {
      void 0;
    }
  }

  private handleOwnedSidecarCrash(code: number | null, signal: NodeJS.Signals | null): void {
    if (this.shuttingDown) return;
    const now = Date.now();
    try {
      this.crashListener?.({ code, signal, timestamp: now });
    } catch {
      void 0;
    }
    this.recentCrashTimestamps = this.recentCrashTimestamps.filter(
      (ts) => now - ts <= this.crashWindowMs,
    );
    this.recentCrashTimestamps.push(now);
    if (this.recentCrashTimestamps.length >= this.maxCrashesInWindow) {
      this.clearRestartTimer();
      this.emitStatus({
        status: "crashed",
        attempt: this.restartAttempt,
        error: "Host service stopped repeatedly. Click reconnect to try again.",
      });
      return;
    }
    this.restartAttempt += 1;
    const attempt = this.restartAttempt;
    const baseDelay =
      this.restartBackoffMs[Math.min(attempt - 1, this.restartBackoffMs.length - 1)] ?? 1_000;
    const delayMs = this.jitterFn(baseDelay);
    this.emitStatus({ status: "restarting", attempt });
    this.clearRestartTimer();
    this.restartTimer = setTimeout(() => {
      this.restartTimer = null;
      if (this.shuttingDown) return;
      void this.ensureConnected()
        .then((connection) => {
          if (this.shuttingDown) return;
          this.restartAttempt = 0;
          this.emitStatus({ status: "restarted", connection });
        })
        .catch(() => {
          if (!this.shuttingDown) {
            this.handleOwnedSidecarCrash(null, null);
          }
        });
    }, delayMs);
  }

  private async doEnsureConnected(): Promise<HostConnectionInfo> {
    if (this.connection && (await this.probeHealthFn(this.connection.port, this.connection.token))) {
      return this.connection;
    }
    this.connection = null;

    const lockFile = serveLockPath(this.homeDir);
    const existingLock = this.readServeLockFn(lockFile);
    if (existingLock && (await this.probeHealthFn(existingLock.port, existingLock.token))) {
      const isOwned = this.owned && this.child?.pid === existingLock.pid;
      const dto: HostConnectionInfo = {
        baseUrl: `http://127.0.0.1:${existingLock.port}`,
        token: existingLock.token,
        port: existingLock.port,
        pid: existingLock.pid,
        ownedSidecar: isOwned,
        homeDir: this.homeDir,
      };
      this.connection = dto;
      this.owned = isOwned;
      return dto;
    }

    if (this.child && hasChildExited(this.child)) {
      this.child = null;
      this.owned = false;
    }

    if (!this.child) {
      const spec = this.locateLaunchSpecFn
        ? this.locateLaunchSpecFn()
        : locateHostLaunchSpec({
            homeDir: this.homeDir,
            resourceDir: this.resourceDir,
            repoRoot: this.repoRoot,
            envHostBin: readEnv("SORA_HOST_BIN") ?? null,
          });
      if (!spec) {
        throw new Error(
          "Sora runtime was not found. Build :apps:host:installDist for dev or stage sidecar for packaging.",
        );
      }
      this.child = this.spawnHostProcess(spec);
      this.owned = true;
    }

    const spawnedPid = this.child.pid ?? -1;
    const deadline = Date.now() + this.startupTimeoutMs;
    while (Date.now() < deadline) {
      if (this.shuttingDown) {
        throw new Error("Sora Desktop is shutting down.");
      }
      if (!this.child) {
        throw new Error("Sora host exited unexpectedly during startup.");
      }
      if (hasChildExited(this.child)) {
        const reason =
          this.child.exitCode !== null
            ? `code ${this.child.exitCode}`
            : `signal ${this.child.signalCode}`;
        this.child = null;
        this.owned = false;
        throw new Error(`Sora host exited early with ${reason}`);
      }
      const lock = this.readServeLockFn(lockFile);
      if (lock && (await this.probeHealthFn(lock.port, lock.token))) {
        const isOurs = lock.pid === spawnedPid;
        const dto: HostConnectionInfo = {
          baseUrl: `http://127.0.0.1:${lock.port}`,
          token: lock.token,
          port: lock.port,
          pid: lock.pid,
          ownedSidecar: isOurs,
          homeDir: this.homeDir,
        };
        this.connection = dto;
        this.owned = isOurs;
        return dto;
      }
      await sleep(150);
    }

    throw new Error("Timed out waiting for Sora host to start.");
  }

  private extraEnvProvider: (() => Record<string, string>) | null = null;

  setExtraEnvProvider(provider: (() => Record<string, string>) | null): void {
    this.extraEnvProvider = provider;
  }

  private spawnHostProcess(spec: HostLaunchSpec): ChildProcess {
    let child: ChildProcess;
    if (this.spawnProcessFn) {
      child = this.spawnProcessFn(spec);
    } else {
      const logsDir = path.join(this.homeDir, "cache", "logs");
      fs.mkdirSync(logsDir, { recursive: true });
      const logFile = path.join(logsDir, "desktop-sidecar.log");
      rotateLogIfLarge(logFile);
      const outFd = fs.openSync(logFile, "a");

      const useShell = process.platform === "win32" && spec.command.toLowerCase().endsWith(".bat");
      const extraEnv = this.extraEnvProvider ? this.extraEnvProvider() : {};
      try {
        child = spawn(spec.command, spec.args, {
          env: {
            ...process.env,
            ...extraEnv,
            SORA_HOME: normalizePathForJvm(this.homeDir),
          },
          stdio: ["ignore", outFd, outFd],
          windowsHide: true,
          shell: useShell,
        });
      } finally {
        fs.closeSync(outFd);
      }
    }

    child.on("exit", (code, signal) => {
      if (this.child !== child) return;
      const wasOwned = this.owned;
      const hadEstablishedConnection = this.connection !== null;
      this.child = null;
      this.owned = false;
      this.connection = null;
      if (!this.shuttingDown && wasOwned && hadEstablishedConnection) {
        this.handleOwnedSidecarCrash(code, signal);
      }
    });
    return child;
  }

  async queryActiveRunCount(): Promise<number | null> {
    const conn = this.connection ?? this.readServeLockFn(serveLockPath(this.homeDir));
    if (!conn) return 0;
    return fetchActiveRunCount(conn.port, conn.token);
  }

  async shutdownIfOwned(): Promise<void> {
    this.shuttingDown = true;
    this.clearRestartTimer();
    const isOwned = this.owned;
    const conn = this.connection;
    const proc = this.child;
    this.owned = false;
    this.connection = null;
    this.child = null;

    if (!isOwned) return;
    if (conn) {
      await requestShutdown(conn.port, conn.token);
    }
    if (!proc || hasChildExited(proc)) return;

    const deadline = Date.now() + SHUTDOWN_WAIT_MS;
    while (Date.now() < deadline) {
      if (hasChildExited(proc)) return;
      await sleep(100);
    }
    await killChildTree(proc);
  }
}
