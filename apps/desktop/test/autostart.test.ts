import fs from "node:fs";
import os from "node:os";
import path from "node:path";
import { afterEach, describe, expect, it } from "vitest";
import {
  getDesktopAutoStartState,
  getLinuxAutoStartState,
  renderLinuxAutostartDesktopEntry,
  resolveLinuxAutostartFile,
  resolveLinuxAutoStartExec,
  setDesktopAutoStartEnabled,
  setLinuxAutoStartEnabled,
} from "../src/main/autostart.js";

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

describe("desktop autostart", () => {
  it("prefers $APPIMAGE on Linux and rejects ephemeral /tmp/.mount_ paths", () => {
    const fromAppImage = resolveLinuxAutoStartExec({
      isPackaged: true,
      execPath: "/tmp/.mount_Sora123/sora-desktop",
      appImage: "/home/user/Apps/Sora.AppImage",
    });
    expect(fromAppImage).toEqual({ ok: true, execPath: "/home/user/Apps/Sora.AppImage" });

    const ephemeral = resolveLinuxAutoStartExec({
      isPackaged: true,
      execPath: "/tmp/.mount_Sora123/sora-desktop",
    });
    expect(ephemeral.ok).toBe(false);

    const unpacked = resolveLinuxAutoStartExec({
      isPackaged: false,
      execPath: "/usr/bin/sora-desktop",
    });
    expect(unpacked.ok).toBe(false);
  });

  it("renders a valid XDG desktop entry with --background and quotes paths with spaces", () => {
    const simple = renderLinuxAutostartDesktopEntry("/opt/Sora/sora-desktop");
    expect(simple).toContain("[Desktop Entry]");
    expect(simple).toContain("Exec=/opt/Sora/sora-desktop --background");
    expect(simple).toContain("X-GNOME-Autostart-enabled=true");

    const spaced = renderLinuxAutostartDesktopEntry("/home/user/My Apps/Sora.AppImage");
    expect(spaced).toContain('Exec="/home/user/My Apps/Sora.AppImage" --background');
  });

  it("writes and removes the Linux XDG autostart desktop file atomically", () => {
    const configHome = makeTempDir("sora-xdg-");
    const env = {
      isPackaged: true,
      execPath: "/opt/Sora/sora-desktop",
      xdgConfigHome: configHome,
    };

    expect(getLinuxAutoStartState(env)).toEqual({ supported: true, enabled: false });

    const enabled = setLinuxAutoStartEnabled(true, env);
    expect(enabled).toEqual({ supported: true, enabled: true });

    const desktopFile = resolveLinuxAutostartFile(env);
    expect(fs.existsSync(desktopFile)).toBe(true);
    expect(fs.readFileSync(desktopFile, "utf8")).toContain("Exec=/opt/Sora/sora-desktop --background");

    const disabled = setLinuxAutoStartEnabled(false, env);
    expect(disabled).toEqual({ supported: true, enabled: false });
    expect(fs.existsSync(desktopFile)).toBe(false);
  });

  it("passes --background and openAsHidden on macOS login items", () => {
    let loginItem = { openAtLogin: false, args: [] as string[], openAsHidden: false };
    const adapter = {
      platform: "darwin" as const,
      isPackaged: true,
      execPath: "/Applications/Sora.app/Contents/MacOS/Sora",
      env: {},
      getLoginItemSettings: () => ({ openAtLogin: loginItem.openAtLogin }),
      setLoginItemSettings: (next: { openAtLogin: boolean; openAsHidden?: boolean; args?: string[] }) => {
        loginItem = {
          openAtLogin: next.openAtLogin,
          openAsHidden: Boolean(next.openAsHidden),
          args: next.args ?? [],
        };
      },
    };

    expect(getDesktopAutoStartState(adapter)).toEqual({ supported: true, enabled: false });
    const afterEnable = setDesktopAutoStartEnabled(true, adapter);
    expect(afterEnable).toEqual({ supported: true, enabled: true });
    expect(loginItem.openAsHidden).toBe(true);
    expect(loginItem.args).toEqual(["--background"]);
  });
});
