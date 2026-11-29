export function resolveEnabledCapabilities(
  allCapabilities: boolean,
  availableIds: string[],
  storedSelection: string[] | undefined,
): Set<string> {
  const stored = new Set(storedSelection ?? []);
  return new Set(
    availableIds.filter((id) => (allCapabilities ? !stored.has(id) : stored.has(id))),
  );
}

export function toggleCapabilitySelection(
  allCapabilities: boolean,
  availableIds: string[],
  storedSelection: string[] | undefined,
  targetId: string,
): string[] {
  const enabled = resolveEnabledCapabilities(allCapabilities, availableIds, storedSelection);
  if (enabled.has(targetId)) {
    enabled.delete(targetId);
  } else {
    enabled.add(targetId);
  }
  return allCapabilities
    ? availableIds.filter((id) => !enabled.has(id))
    : availableIds.filter((id) => enabled.has(id));
}

export function convertSelectionForMode(
  fromAll: boolean,
  toAll: boolean,
  availableIds: string[],
  storedSelection: string[] | undefined,
): string[] {
  if (fromAll === toAll) return [...(storedSelection ?? [])];
  if (toAll) {
    // Switching to "enable all by default" clears exclusions so all available items become active.
    return [];
  }
  // Switching to explicit allowlist preserves currently enabled items.
  const enabled = resolveEnabledCapabilities(fromAll, availableIds, storedSelection);
  return availableIds.filter((id) => enabled.has(id));
}
