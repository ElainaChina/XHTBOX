import fs from "node:fs";
import os from "node:os";
import path from "node:path";
import type { DesktopAutoStartState } from "../shared/bridge.js";

const LINUX_DESKTOP_FILENAME = "sora-desktop.desktop";

export interface LinuxAutoStartEnv {
  execPath: string;
  appImage?: string;
  xdgConfigHome?: string;
  homeDir?: string;
  isPackaged: boolean;
}

export function resolveLinuxAutostartDir(env: Pick<LinuxAutoStartEnv, "xdgConfigHome" | "homeDir">): string {
  const xdg = env.xdgConfigHome?.trim();
  if (xdg) return path.join(xdg, "autostart");
  const home = env.homeDir?.trim() || os.homedir();
  return path.join(home, ".config", "autostart");
}

export function resolveLinuxAutostartFile(env: Pick<LinuxAutoStartEnv, "xdgConfigHome" | "homeDir">): string {
  return path.join(resolveLinuxAutostartDir(env), LINUX_DESKTOP_FILENAME);
}

export function resolveLinuxAutoStartExec(
  env: Pick<LinuxAutoStartEnv, "execPath" | "appImage" | "isPackaged">,
): { ok: true; execPath: string } | { ok: false; reason: string } {
  if (!env.isPackaged) {
    return { ok: false, reason: "Available in installed desktop builds only." };
  }
  const appImage = env.appImage?.trim();
  if (appImage) {
    return { ok: true, execPath: appImage };
  }
  const raw = env.execPath.trim();
  if (!raw || raw.startsWith("/tmp/.mount_")) {
    return { ok: false, reason: "Cannot register autostart for an ephemeral mount path." };
  }
  return { ok: true, execPath: raw };
}

function escapeDesktopExecArg(arg: string): string {
  const escaped = arg
    .replace(/\\/g, "\\\\")
    .replace(/"/g, '\\"')
    .replace(/\$/g, "\\$")
    .replace(/`/g, "\\`")
    .replace(/%/g, "%%");
  if (/^[A-Za-z0-9._/@:+-]+$/.test(escaped)) {
    return escaped;
  }
  return `"${escaped}"`;
}

export function renderLinuxAutostartDesktopEntry(execPath: string): string {
  const execLine = `${escapeDesktopExecArg(execPath)} --background`;
  return [
    "[Desktop Entry]",
    "Type=Application",
    "Version=1.0",
    "Name=Sora",
    "Comment=Start Sora silently in the system tray",
    `Exec=${execLine}`,
    "Terminal=false",
    "StartupNotify=false",
    "X-GNOME-Autostart-enabled=true",
    "",
  ].join("\n");
}

export function getLinuxAutoStartState(env: LinuxAutoStartEnv): DesktopAutoStartState {
  const resolved = resolveLinuxAutoStartExec(env);
  if (!resolved.ok) {
    return { supported: false, enabled: false, reason: resolved.reason };
  }
  const desktopFile = resolveLinuxAutostartFile(env);
  return {
    supported: true,
    enabled: fs.existsSync(desktopFile),
  };
}

export function setLinuxAutoStartEnabled(
  enabled: boolean,
  env: LinuxAutoStartEnv,
): DesktopAutoStartState {
  const resolved = resolveLinuxAutoStartExec(env);
  if (!resolved.ok) {
    return { supported: false, enabled: false, reason: resolved.reason };
  }
  const dir = resolveLinuxAutostartDir(env);
  const desktopFile = resolveLinuxAutostartFile(env);
  if (enabled) {
    fs.mkdirSync(dir, { recursive: true });
    const tmp = `${desktopFile}.${process.pid}.tmp`;
    fs.writeFileSync(tmp, renderLinuxAutostartDesktopEntry(resolved.execPath), {
      encoding: "utf8",
      mode: 0o644,
    });
    fs.renameSync(tmp, desktopFile);
    return { supported: true, enabled: true };
  }
  try {
    if (fs.existsSync(desktopFile)) {
      fs.unlinkSync(desktopFile);
    }
  } catch {
    return { supported: true, enabled: fs.existsSync(desktopFile) };
  }
  return { supported: true, enabled: false };
}

export interface ElectronAutoStartAdapter {
  platform: NodeJS.Platform;
  isPackaged: boolean;
  execPath: string;
  env: NodeJS.ProcessEnv;
  getLoginItemSettings: () => { openAtLogin: boolean };
  setLoginItemSettings: (settings: {
    openAtLogin: boolean;
    openAsHidden?: boolean;
    args?: string[];
  }) => void;
}

export function getDesktopAutoStartState(adapter: ElectronAutoStartAdapter): DesktopAutoStartState {
  if (!adapter.isPackaged) {
    return { supported: false, enabled: false, reason: "Available in installed desktop builds only." };
  }
  if (adapter.platform === "linux") {
    return getLinuxAutoStartState({
      execPath: adapter.execPath,
      appImage: adapter.env.APPIMAGE,
      xdgConfigHome: adapter.env.XDG_CONFIG_HOME,
      homeDir: adapter.env.HOME,
      isPackaged: adapter.isPackaged,
    });
  }
  if (adapter.platform === "darwin" || adapter.platform === "win32") {
    try {
      const settings = adapter.getLoginItemSettings();
      return { supported: true, enabled: Boolean(settings.openAtLogin) };
    } catch {
      return { supported: false, enabled: false };
    }
  }
  return { supported: false, enabled: false };
}

export function setDesktopAutoStartEnabled(
  enabled: boolean,
  adapter: ElectronAutoStartAdapter,
): DesktopAutoStartState {
  if (!adapter.isPackaged) {
    return { supported: false, enabled: false, reason: "Available in installed desktop builds only." };
  }
  if (adapter.platform === "linux") {
    return setLinuxAutoStartEnabled(enabled, {
      execPath: adapter.execPath,
      appImage: adapter.env.APPIMAGE,
      xdgConfigHome: adapter.env.XDG_CONFIG_HOME,
      homeDir: adapter.env.HOME,
      isPackaged: adapter.isPackaged,
    });
  }
  if (adapter.platform === "darwin" || adapter.platform === "win32") {
    adapter.setLoginItemSettings({
      openAtLogin: Boolean(enabled),
      ...(adapter.platform === "darwin" ? { openAsHidden: true } : {}),
      args: ["--background"],
    });
    return getDesktopAutoStartState(adapter);
  }
  return { supported: false, enabled: false };
}
