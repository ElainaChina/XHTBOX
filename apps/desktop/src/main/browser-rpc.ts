import crypto from "node:crypto";
import fs from "node:fs";
import http from "node:http";
import path from "node:path";
import type { EmbeddedBrowserManager } from "./browser-view.js";

export interface DesktopBrowserBridgeLock {
  pid: number;
  port: number;
  token: string;
  startedAt: number;
}

export function desktopBrowserLockPath(homeDir: string): string {
  return path.join(homeDir, "cache", "desktop-browser.lock");
}

function readBody(req: http.IncomingMessage, maxBytes = 1024 * 1024): Promise<string> {
  return new Promise((resolve, reject) => {
    const chunks: Buffer[] = [];
    let total = 0;
    req.on("data", (chunk: Buffer) => {
      total += chunk.length;
      if (total > maxBytes) {
        reject(new Error("Request body too large"));
        req.destroy();
        return;
      }
      chunks.push(chunk);
    });
    req.on("end", () => resolve(Buffer.concat(chunks).toString("utf8")));
    req.on("error", reject);
  });
}

function sendJson(res: http.ServerResponse, status: number, payload: unknown): void {
  const body = JSON.stringify(payload);
  res.writeHead(status, {
    "Content-Type": "application/json; charset=utf-8",
    "Content-Length": Buffer.byteLength(body),
  });
  res.end(body);
}

export class DesktopBrowserRpcServer {
  private server: http.Server | null = null;
  private port = 0;
  private readonly token = crypto.randomBytes(24).toString("hex");
  private readonly homeDir: string;
  private readonly browserManager: EmbeddedBrowserManager;

  constructor(homeDir: string, browserManager: EmbeddedBrowserManager) {
    this.homeDir = homeDir;
    this.browserManager = browserManager;
  }

  getBridgeEnv(): { url: string; token: string } | null {
    if (!this.server || this.port <= 0) return null;
    return {
      url: `http://127.0.0.1:${this.port}`,
      token: this.token,
    };
  }

  async start(): Promise<void> {
    if (this.server) return;
    const server = http.createServer((req, res) => {
      void this.handleRequest(req, res);
    });

    await new Promise<void>((resolve, reject) => {
      server.once("error", reject);
      server.listen(0, "127.0.0.1", () => {
        server.off("error", reject);
        resolve();
      });
    });

    const address = server.address();
    if (!address || typeof address === "string") {
      server.close();
      throw new Error("Failed to bind desktop browser RPC server");
    }

    this.server = server;
    this.port = address.port;
    this.writeLockFile();
  }

  private writeLockFile(): void {
    const lockFile = desktopBrowserLockPath(this.homeDir);
    try {
      fs.mkdirSync(path.dirname(lockFile), { recursive: true });
      const info: DesktopBrowserBridgeLock = {
        pid: process.pid,
        port: this.port,
        token: this.token,
        startedAt: Date.now(),
      };
      fs.writeFileSync(lockFile, JSON.stringify(info), { encoding: "utf8", mode: 0o600 });
    } catch {
      void 0;
    }
  }

  private removeLockFile(): void {
    const lockFile = desktopBrowserLockPath(this.homeDir);
    try {
      if (fs.existsSync(lockFile)) {
        const parsed = JSON.parse(fs.readFileSync(lockFile, "utf8")) as Partial<DesktopBrowserBridgeLock>;
        if (parsed.pid === process.pid) {
          fs.unlinkSync(lockFile);
        }
      }
    } catch {
      void 0;
    }
  }

  stop(): void {
    this.removeLockFile();
    if (this.server) {
      try {
        this.server.close();
      } catch {
        void 0;
      }
      this.server = null;
      this.port = 0;
    }
  }

  private isAuthorized(req: http.IncomingMessage): boolean {
    const auth = req.headers.authorization ?? "";
    if (!auth.startsWith("Bearer ")) return false;
    const provided = auth.slice(7).trim();
    if (provided.length !== this.token.length) return false;
    return crypto.timingSafeEqual(Buffer.from(provided), Buffer.from(this.token));
  }

  private async handleRequest(req: http.IncomingMessage, res: http.ServerResponse): Promise<void> {
    if (!this.isAuthorized(req)) {
      sendJson(res, 401, { ok: false, error: "Unauthorized" });
      return;
    }

    const url = req.url ?? "/";
    if (req.method === "GET" && url === "/status") {
      const prefs = this.browserManager.getPreferences();
      sendJson(res, 200, {
        ok: true,
        browserUseEnabled: prefs.browserUseEnabled,
        cdpEnabled: prefs.cdpEnabled,
        historyAccessPolicy: prefs.historyAccessPolicy,
      });
      return;
    }

    if (req.method === "POST" && url === "/action") {
      try {
        const raw = await readBody(req);
        const body = (raw ? JSON.parse(raw) : {}) as Record<string, unknown>;
        const result = await this.browserManager.executeAgentAction(body);
        sendJson(res, 200, result);
      } catch (err) {
        sendJson(res, 400, {
          ok: false,
          error: err instanceof Error ? err.message : "Invalid request",
        });
      }
      return;
    }

    sendJson(res, 404, { ok: false, error: "Not found" });
  }
}
