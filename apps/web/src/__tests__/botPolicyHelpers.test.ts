import { describe, expect, it } from "vitest";
import {
  convertSelectionForMode,
  resolveEnabledCapabilities,
  toggleCapabilitySelection,
} from "../features/bots/botPolicyHelpers";

describe("botPolicyHelpers", () => {
  const available = ["notes", "weather", "calendar"];

  it("treats stored selection as denylist when allCapabilities is true (home bot / default-all)", () => {
    expect([...resolveEnabledCapabilities(true, available, [])]).toEqual(available);
    const afterDisable = toggleCapabilitySelection(true, available, [], "weather");
    expect(afterDisable).toEqual(["weather"]);
    expect([...resolveEnabledCapabilities(true, available, afterDisable)]).toEqual([
      "notes",
      "calendar",
    ]);
    const afterReenable = toggleCapabilitySelection(true, available, afterDisable, "weather");
    expect(afterReenable).toEqual([]);
  });

  it("treats stored selection as allowlist when allCapabilities is false", () => {
    expect([...resolveEnabledCapabilities(false, available, ["notes"])]).toEqual(["notes"]);
    const afterEnable = toggleCapabilitySelection(false, available, ["notes"], "calendar");
    expect(afterEnable).toEqual(["notes", "calendar"]);
    const afterDisable = toggleCapabilitySelection(false, available, afterEnable, "notes");
    expect(afterDisable).toEqual(["calendar"]);
  });

  it("preserves enabled items when switching from allCapabilities=true to false, and enables all when switching to true", () => {
    // weather excluded -> notes + calendar enabled
    expect(convertSelectionForMode(true, false, available, ["weather"])).toEqual([
      "notes",
      "calendar",
    ]);
    expect(convertSelectionForMode(false, true, available, ["notes"])).toEqual([]);
  });
});
