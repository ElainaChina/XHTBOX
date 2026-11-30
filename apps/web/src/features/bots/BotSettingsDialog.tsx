import { useEffect, useMemo, useState } from "react";
import type { HostBotDto, HostBotPolicyDto, PermissionMode } from "../../api/types";
import { useI18n } from "../../i18n";
import { useBotStore } from "../../stores/botStore";
import { useConnectionStore } from "../../stores/connectionStore";
import { useSessionStore } from "../../stores/sessionStore";
import { useSettingsStore } from "../../stores/settingsStore";
import {
  Button,
  ConfirmDialog,
  Dialog,
  Input,
  NoticeBar,
  Select,
  Switch,
  Tabs,
  TabsContent,
  TabsList,
  TabsTrigger,
  Textarea,
} from "../../ui";
import { BotAvatarPicker } from "./BotAvatarPicker";
import { BrandIcon } from "../shared/BrandAssets";
import {
  convertSelectionForMode,
  resolveEnabledCapabilities,
  toggleCapabilitySelection,
} from "./botPolicyHelpers";

const BASE_TOOL_GROUP_ORDER = ["web", "planning", "delivery", "platform"] as const;

export function BotSettingsDialog({
  bot,
  onClose,
}: {
  bot: HostBotDto | null;
  onClose: () => void;
}) {
  const { t } = useI18n();
  const client = useConnectionStore((s) => s.client);
  const dark = useSettingsStore((s) => s.dark);
  const providers = useSettingsStore((s) => s.providers);
  const loadBotDetails = useBotStore((s) => s.loadBotDetails);
  const updateBotProfile = useBotStore((s) => s.updateBotProfile);
  const saveAgentsDoc = useBotStore((s) => s.saveAgentsDoc);
  const updateBotPolicy = useBotStore((s) => s.updateBotPolicy);
  const setPermissionMode = useBotStore((s) => s.setPermissionMode);
  const deleteBot = useBotStore((s) => s.deleteBot);

  const [tab, setTab] = useState("identity");
  const [name, setName] = useState("");
  const [intro, setIntro] = useState("");
  const [avatarDraft, setAvatarDraft] = useState<string>("");
  const [clearAvatarFlag, setClearAvatarFlag] = useState(false);
  const [defaultModel, setDefaultModel] = useState("");
  const [permissionMode, setPermMode] = useState<PermissionMode>("workspace_auto");
  const [agentsDoc, setAgentsDoc] = useState("");
  const [policy, setPolicy] = useState<HostBotPolicyDto | null>(null);
  const [detailsStatus, setDetailsStatus] = useState<"loading" | "ready" | "error">("loading");
  const [busy, setBusy] = useState(false);
  const [saveError, setSaveError] = useState<string | null>(null);
  const [confirmDelete, setConfirmDelete] = useState(false);
  const [baseToolsOpen, setBaseToolsOpen] = useState(false);

  const fetchDetails = (targetBot: HostBotDto) => {
    if (!client) return;
    setDetailsStatus("loading");
    void loadBotDetails(client, targetBot.id)
      .then((res) => {
        setAgentsDoc(res.doc.content ?? "");
        setPolicy(res.policy);
        setDetailsStatus("ready");
      })
      .catch(() => {
        setDetailsStatus("error");
      });
  };

  useEffect(() => {
    if (!bot || !client) return;
    setTab("identity");
    setName(bot.name);
    setIntro(bot.intro ?? "");
    setAvatarDraft(bot.avatar ?? "");
    setClearAvatarFlag(false);
    setDefaultModel(bot.defaultModel ?? "");
    setPermMode((bot.permissionMode as PermissionMode) || "workspace_auto");
    setSaveError(null);
    setBaseToolsOpen(false);
    setPolicy(null);
    fetchDetails(bot);
  }, [bot, client, loadBotDetails]);

  const modelOptions = useMemo(() => {
    const opts = [{ value: "__inherit__", label: t("bot.modelInherit") }];
    for (const p of providers.filter((x) => x.configured)) {
      for (const m of p.models) {
        opts.push({ value: `${p.id}/${m.id}`, label: `${p.name} · ${m.displayName || m.id}` });
      }
    }
    return opts;
  }, [providers, t]);

  const permissionOptions = useMemo(
    () => [
      { value: "read_only", label: t("perm.read_only") },
      { value: "ask_commands", label: t("perm.ask_commands") },
      { value: "workspace_auto", label: t("perm.workspace_auto") },
      { value: "full_auto", label: t("perm.full_auto") },
    ],
    [t],
  );

  const scopeOptions = useMemo(
    () => [
      { value: "personal", label: t("bot.scopePersonal") },
      { value: "work_only", label: t("bot.scopeWorkOnly") },
      { value: "off", label: t("bot.scopeOff") },
    ],
    [t],
  );

  if (!bot) return null;

  const handleSave = async () => {
    if (!client || detailsStatus !== "ready") return;
    setBusy(true);
    setSaveError(null);
    try {
      await updateBotProfile(client, bot.id, {
        name: name.trim() || bot.name,
        intro: intro.trim(),
        clearIntro: !intro.trim(),
        ...(avatarDraft && avatarDraft !== (bot.avatar ?? "") ? { avatar: avatarDraft } : {}),
        ...(clearAvatarFlag ? { clearAvatar: true } : {}),
        defaultModel: defaultModel || undefined,
        updateDefaultModel: !bot.isRemote,
      });
      if (!bot.isRemote) {
        await setPermissionMode(client, bot.id, permissionMode);
      }
      await saveAgentsDoc(client, bot.id, agentsDoc);
      if (policy) {
        const hasPlugins =
          bot.isRemote ||
          (policy.availablePlugins?.length ?? 0) > 0 ||
          (policy.plugins?.length ?? 0) > 0;
        await updateBotPolicy(client, bot.id, {
          allCapabilities: bot.isHome ? true : policy.allCapabilities,
          skills: policy.skills,
          ...(hasPlugins ? { plugins: policy.plugins ?? [] } : {}),
          mcpServers: policy.mcpServers,
          ...(policy.screenToolsSupported ? { screenTools: Boolean(policy.screenTools) } : {}),
          ...(policy.miniappToolsSupported ? { miniappTools: Boolean(policy.miniappTools) } : {}),
          ...(policy.browserToolsSupported ? { browserTools: Boolean(policy.browserTools) } : {}),
          memoryScope: policy.memoryScope,
          memoryDispatch: policy.memoryDispatch,
          disabledBaseTools: policy.disabledBaseTools ?? [],
        });
      }
      onClose();
    } catch (err) {
      setSaveError(err instanceof Error ? err.message : "Failed to save settings");
    } finally {
      setBusy(false);
    }
  };

  return (
    <>
      <Dialog
        open={Boolean(bot)}
        onOpenChange={(v) => {
          if (!v) onClose();
        }}
        title={bot.name}
        maxWidthClass="max-w-[560px]"
      >
        <Tabs value={tab} onValueChange={setTab} className="space-y-4">
          <TabsList>
            <TabsTrigger value="identity">{t("bot.tabIdentity")}</TabsTrigger>
            <TabsTrigger value="instructions">{t("bot.tabInstructions")}</TabsTrigger>
            <TabsTrigger value="capabilities">{t("bot.tabCapabilities")}</TabsTrigger>
          </TabsList>

          <TabsContent value="identity" className="space-y-3.5">
            <div className="pb-1">
              <BotAvatarPicker
                value={clearAvatarFlag ? null : avatarDraft || bot.avatar || null}
                fallbackName={name || bot.name}
                isHome={bot.isHome}
                isRemote={bot.isRemote}
                dark={dark}
                hasExplicitAvatar={Boolean((avatarDraft || bot.avatar) && !clearAvatarFlag)}
                onChange={(next) => {
                  setAvatarDraft(next);
                  setClearAvatarFlag(false);
                }}
                onReset={() => {
                  setAvatarDraft("");
                  setClearAvatarFlag(true);
                }}
              />
            </div>

            <div className="space-y-1">
              <label className="block text-[12.5px] font-medium" style={{ color: "var(--pi-ink-secondary)" }}>
                {t("bot.nameLabel")}
              </label>
              <Input value={name} onChange={(e) => setName(e.target.value)} />
            </div>

            <div className="space-y-1">
              <label className="block text-[12.5px] font-medium" style={{ color: "var(--pi-ink-secondary)" }}>
                {t("bot.introLabel")}
              </label>
              <Input value={intro} onChange={(e) => setIntro(e.target.value)} />
            </div>

            {!bot.isRemote && (
              <>
                <div className="space-y-1">
                  <label className="block text-[12.5px] font-medium" style={{ color: "var(--pi-ink-secondary)" }}>
                    {t("wb.model")}
                  </label>
                  <Select
                    value={defaultModel || "__inherit__"}
                    onValueChange={(v) => setDefaultModel(v === "__inherit__" ? "" : v)}
                    options={modelOptions}
                    className="w-full"
                  />
                </div>

                <div className="space-y-1">
                  <label className="block text-[12.5px] font-medium" style={{ color: "var(--pi-ink-secondary)" }}>
                    {t("wb.permission")}
                  </label>
                  <Select
                    value={permissionMode}
                    onValueChange={(v) => setPermMode(v as PermissionMode)}
                    options={permissionOptions}
                    className="w-full"
                  />
                </div>
              </>
            )}
          </TabsContent>

          <TabsContent value="instructions" className="space-y-2">
            {detailsStatus === "error" ? (
              <NoticeBar
                tone="danger"
                message={t("bot.detailsLoadFailed")}
                action={
                  <Button variant="secondary" size="sm" onClick={() => fetchDetails(bot)}>
                    {t("conn.retry")}
                  </Button>
                }
              />
            ) : detailsStatus === "loading" ? (
              <div className="py-6 text-center text-[13px]" style={{ color: "var(--pi-ink-tertiary)" }}>
                {t("common.loading")}
              </div>
            ) : (
              <Textarea
                rows={10}
                value={agentsDoc}
                onChange={(e) => setAgentsDoc(e.target.value)}
                placeholder={t("bot.instructionsPlaceholder")}
                style={{ fontFamily: "var(--pi-font-mono)" }}
              />
            )}
          </TabsContent>

          <TabsContent value="capabilities" className="space-y-4">
            {policy ? (
              <>
                <div className="space-y-1.5">
                  <label className="block text-[12.5px] font-medium" style={{ color: "var(--pi-ink-secondary)" }}>
                    {t("bot.memoryScope")}
                  </label>
                  <Select
                    value={policy.memoryScope}
                    onValueChange={(v) => setPolicy({ ...policy, memoryScope: v })}
                    options={scopeOptions}
                    className="w-full"
                  />
                </div>

                <div className="flex items-center justify-between gap-3">
                  <span className="text-[13.5px]" style={{ color: "var(--pi-ink)" }}>
                    {t("bot.memoryDispatch")}
                  </span>
                  <Switch
                    checked={policy.memoryDispatch}
                    disabled={policy.memoryScope === "off"}
                    onCheckedChange={(checked) => setPolicy({ ...policy, memoryDispatch: checked })}
                  />
                </div>

                <div className="flex items-center justify-between gap-3">
                  <span className="text-[13.5px]" style={{ color: "var(--pi-ink)" }}>
                    {t("bot.allCapabilities")}
                  </span>
                  <Switch
                    checked={bot.isHome ? true : policy.allCapabilities}
                    disabled={bot.isHome}
                    onCheckedChange={(checked) => {
                      const prevAll = bot.isHome ? true : policy.allCapabilities;
                      const pluginIds = (policy.availablePlugins ?? []).map((p) => p.id);
                      setPolicy({
                        ...policy,
                        allCapabilities: checked,
                        skills: convertSelectionForMode(
                          prevAll,
                          checked,
                          policy.availableSkills,
                          policy.skills,
                        ),
                        plugins: convertSelectionForMode(
                          prevAll,
                          checked,
                          pluginIds,
                          policy.plugins,
                        ),
                        mcpServers: convertSelectionForMode(
                          prevAll,
                          checked,
                          policy.availableMcpServers,
                          policy.mcpServers,
                        ),
                      });
                    }}
                  />
                </div>

                {((policy.availablePlugins?.length ?? 0) > 0 ||
                  policy.availableSkills.length > 0 ||
                  policy.availableMcpServers.length > 0) && (() => {
                  const effectiveAll = bot.isHome ? true : policy.allCapabilities;
                  const availablePlugins = policy.availablePlugins ?? [];
                  const pluginIds = availablePlugins.map((p) => p.id);
                  const enabledPlugins = resolveEnabledCapabilities(
                    effectiveAll,
                    pluginIds,
                    policy.plugins,
                  );
                  const enabledSkills = resolveEnabledCapabilities(
                    effectiveAll,
                    policy.availableSkills,
                    policy.skills,
                  );
                  const enabledMcp = resolveEnabledCapabilities(
                    effectiveAll,
                    policy.availableMcpServers,
                    policy.mcpServers,
                  );
                  return (
                    <div className="space-y-3 pt-1">
                      {availablePlugins.length > 0 && (
                        <div className="space-y-1.5">
                          <div className="text-[12px] font-medium" style={{ color: "var(--pi-ink-secondary)" }}>
                            {t("bot.allowedPlugins")}
                          </div>
                          <div className="flex flex-wrap gap-1.5">
                            {availablePlugins.map((plg) => {
                              const selected = enabledPlugins.has(plg.id);
                              return (
                                <button
                                  key={plg.id}
                                  type="button"
                                  onClick={() => {
                                    const next = toggleCapabilitySelection(
                                      effectiveAll,
                                      pluginIds,
                                      policy.plugins,
                                      plg.id,
                                    );
                                    setPolicy({ ...policy, plugins: next });
                                  }}
                                  className="rounded-[7px] px-2.5 py-1 text-[12px] transition-colors"
                                  style={{
                                    background: selected ? "var(--pi-accent-soft)" : "var(--pi-paper)",
                                    color: selected ? "var(--pi-accent)" : "var(--pi-ink-secondary)",
                                    border: "0.5px solid var(--pi-hairline)",
                                  }}
                                >
                                  {plg.name}
                                </button>
                              );
                            })}
                          </div>
                        </div>
                      )}

                      {policy.availableSkills.length > 0 && (
                        <div className="space-y-1.5">
                          <div className="text-[12px] font-medium" style={{ color: "var(--pi-ink-secondary)" }}>
                            {t("bot.allowedSkills")}
                          </div>
                          <div className="flex flex-wrap gap-1.5">
                            {policy.availableSkills.map((sk) => {
                              const selected = enabledSkills.has(sk);
                              return (
                                <button
                                  key={sk}
                                  type="button"
                                  onClick={() => {
                                    const next = toggleCapabilitySelection(
                                      effectiveAll,
                                      policy.availableSkills,
                                      policy.skills,
                                      sk,
                                    );
                                    setPolicy({ ...policy, skills: next });
                                  }}
                                  className="rounded-[7px] px-2.5 py-1 text-[12px] transition-colors"
                                  style={{
                                    background: selected ? "var(--pi-accent-soft)" : "var(--pi-paper)",
                                    color: selected ? "var(--pi-accent)" : "var(--pi-ink-secondary)",
                                    border: "0.5px solid var(--pi-hairline)",
                                  }}
                                >
                                  {sk}
                                </button>
                              );
                            })}
                          </div>
                        </div>
                      )}

                      {policy.availableMcpServers.length > 0 && (
                        <div className="space-y-1.5">
                          <div className="text-[12px] font-medium" style={{ color: "var(--pi-ink-secondary)" }}>
                            {t("bot.allowedMcp")}
                          </div>
                          <div className="flex flex-wrap gap-1.5">
                            {policy.availableMcpServers.map((srv) => {
                              const selected = enabledMcp.has(srv);
                              return (
                                <button
                                  key={srv}
                                  type="button"
                                  onClick={() => {
                                    const next = toggleCapabilitySelection(
                                      effectiveAll,
                                      policy.availableMcpServers,
                                      policy.mcpServers,
                                      srv,
                                    );
                                    setPolicy({ ...policy, mcpServers: next });
                                  }}
                                  className="rounded-[7px] px-2.5 py-1 text-[12px] transition-colors"
                                  style={{
                                    background: selected ? "var(--pi-accent-soft)" : "var(--pi-paper)",
                                    color: selected ? "var(--pi-accent)" : "var(--pi-ink-secondary)",
                                    border: "0.5px solid var(--pi-hairline)",
                                  }}
                                >
                                  {srv}
                                </button>
                              );
                            })}
                          </div>
                        </div>
                      )}
                    </div>
                  );
                })()}

                {((policy.availableBaseTools?.length ?? 0) > 0 ||
                  policy.browserToolsSupported ||
                  policy.screenToolsSupported ||
                  policy.miniappToolsSupported) && (
                  <div className="space-y-2.5 pt-2">
                    <div className="text-[12px] font-medium" style={{ color: "var(--pi-ink-tertiary)" }}>
                      {t("bot.toolsSection")}
                    </div>

                    {(policy.availableBaseTools?.length ?? 0) > 0 && (() => {
                      const available = (policy.availableBaseTools ?? []).filter((item) => item.available);
                      const disabledSet = new Set(policy.disabledBaseTools ?? []);
                      const enabledCount = available.filter((item) => !disabledSet.has(item.id)).length;
                      const summary =
                        available.length === 0 || enabledCount >= available.length
                          ? t("bot.baseToolsAllOn")
                          : t("bot.baseToolsRatio", { enabled: enabledCount, total: available.length });
                      return (
                        <button
                          type="button"
                          onClick={() => setBaseToolsOpen(true)}
                          className="flex min-h-[44px] w-full items-center justify-between gap-3 rounded-[10px] px-3 py-2 text-left transition-colors"
                          style={{
                            background: "var(--pi-paper)",
                            border: "0.5px solid var(--pi-hairline)",
                          }}
                        >
                          <span className="text-[13.5px] font-medium" style={{ color: "var(--pi-ink)" }}>
                            {t("bot.toolsBase")}
                          </span>
                          <span
                            className="flex items-center gap-1.5 text-[12.5px]"
                            style={{ color: "var(--pi-ink-tertiary)" }}
                          >
                            <span>{summary}</span>
                            <BrandIcon name="navigation/chevron_right" size={12} />
                          </span>
                        </button>
                      );
                    })()}

                    {policy.browserToolsSupported && (
                      <div className="space-y-1">
                        <div className="flex items-center justify-between gap-3">
                          <span className="text-[13.5px]" style={{ color: "var(--pi-ink)" }}>
                            {t("bot.toolsBrowser")}
                          </span>
                          <Switch
                            checked={Boolean(policy.browserTools)}
                            onCheckedChange={(checked) => setPolicy({ ...policy, browserTools: checked })}
                          />
                        </div>
                        {policy.browserTools && policy.browserToolsReady === false && (
                          <p className="text-[12px]" style={{ color: "var(--pi-ink-tertiary)" }}>
                            {t("bot.toolsBrowserNotReady")}
                          </p>
                        )}
                      </div>
                    )}

                    {policy.screenToolsSupported && (
                      <div className="space-y-1">
                        <div className="flex items-center justify-between gap-3">
                          <span className="text-[13.5px]" style={{ color: "var(--pi-ink)" }}>
                            {t("bot.toolsScreen")}
                          </span>
                          <Switch
                            checked={Boolean(policy.screenTools)}
                            onCheckedChange={(checked) => setPolicy({ ...policy, screenTools: checked })}
                          />
                        </div>
                        {policy.screenTools && policy.screenToolsReady === false && (
                          <p className="text-[12px]" style={{ color: "var(--pi-danger)" }}>
                            {t("bot.toolsScreenPermission")}
                          </p>
                        )}
                      </div>
                    )}

                    {policy.miniappToolsSupported && (
                      <div className="flex items-center justify-between gap-3">
                        <span className="text-[13.5px]" style={{ color: "var(--pi-ink)" }}>
                          {t("bot.toolsMiniapp")}
                        </span>
                        <Switch
                          checked={Boolean(policy.miniappTools)}
                          onCheckedChange={(checked) => setPolicy({ ...policy, miniappTools: checked })}
                        />
                      </div>
                    )}
                  </div>
                )}
              </>
            ) : detailsStatus === "error" ? (
              <NoticeBar
                tone="danger"
                message={t("bot.detailsLoadFailed")}
                action={
                  <Button variant="secondary" size="sm" onClick={() => fetchDetails(bot)}>
                    {t("conn.retry")}
                  </Button>
                }
              />
            ) : (
              <div className="py-6 text-center text-[13px]" style={{ color: "var(--pi-ink-tertiary)" }}>
                {t("common.loading")}
              </div>
            )}
          </TabsContent>
        </Tabs>

        {detailsStatus === "error" && tab === "identity" && (
          <div className="mt-3">
            <NoticeBar
              tone="danger"
              message={t("bot.detailsLoadFailed")}
              action={
                <Button variant="secondary" size="sm" onClick={() => fetchDetails(bot)}>
                  {t("conn.retry")}
                </Button>
              }
            />
          </div>
        )}

        {saveError && (
          <div className="mt-3 text-[12.5px]" style={{ color: "var(--pi-danger)" }}>
            {saveError}
          </div>
        )}

        <div
          className="mt-5 flex items-center justify-between gap-2 pt-4"
          style={{ borderTop: "1px solid var(--pi-canvas-border)" }}
        >
          <div>
            {!bot.isHome && (
              <Button
                variant="danger"
                size="sm"
                disabled={busy}
                onClick={() => setConfirmDelete(true)}
              >
                {t("bot.deleteBot")}
              </Button>
            )}
          </div>
          <div className="flex items-center gap-2">
            <Button variant="ghost" onClick={onClose}>
              {t("common.cancel")}
            </Button>
            <Button
              variant="primary"
              disabled={busy || detailsStatus !== "ready"}
              onClick={() => void handleSave()}
            >
              {t("bot.save")}
            </Button>
          </div>
        </div>
      </Dialog>

      <Dialog
        open={baseToolsOpen && Boolean(policy)}
        onOpenChange={(v) => {
          if (!v) setBaseToolsOpen(false);
        }}
        title={t("bot.toolsBase")}
        maxWidthClass="max-w-[500px]"
      >
        {policy && (() => {
          const allItems = policy.availableBaseTools ?? [];
          const disabledSet = new Set(policy.disabledBaseTools ?? []);
          const hasDisabled = allItems.some((item) => item.available && disabledSet.has(item.id));
          const groups = BASE_TOOL_GROUP_ORDER.map((group) => ({
            group,
            items: allItems.filter((item) => item.group === group),
          })).filter((entry) => entry.items.length > 0);
          return (
            <div className="space-y-4">
              <div className="flex items-start justify-between gap-3">
                <p className="text-[12.5px] leading-relaxed" style={{ color: "var(--pi-ink-secondary)" }}>
                  {t("bot.baseToolsCoreNote")}
                </p>
                {hasDisabled && (
                  <Button
                    variant="ghost"
                    size="sm"
                    onClick={() => setPolicy({ ...policy, disabledBaseTools: [] })}
                  >
                    {t("bot.baseToolsEnableAll")}
                  </Button>
                )}
              </div>

              <div className="max-h-[55vh] space-y-4 overflow-y-auto pr-1">
                {groups.map(({ group, items }) => (
                  <div key={group} className="space-y-2">
                    <div className="text-[12px] font-medium" style={{ color: "var(--pi-ink-tertiary)" }}>
                      {t(`bot.baseToolsGroup.${group}` as Parameters<typeof t>[0])}
                    </div>
                    <div
                      className="divide-y rounded-[12px]"
                      style={{
                        background: "var(--pi-paper)",
                        border: "0.5px solid var(--pi-hairline)",
                        borderColor: "var(--pi-hairline)",
                      }}
                    >
                      {items.map((item) => {
                        const checked = item.available && !disabledSet.has(item.id);
                        const subtitle =
                          !item.available && item.id === "system_shell"
                            ? t("bot.toolsScreenPermission")
                            : t(`bot.baseTool.${item.id}.desc` as Parameters<typeof t>[0]);
                        return (
                          <div
                            key={item.id}
                            className="flex min-h-[48px] items-center justify-between gap-3 px-3.5 py-2.5"
                            style={{ borderColor: "var(--pi-hairline)" }}
                          >
                            <div className="min-w-0 flex-1">
                              <div
                                className="text-[13.5px] font-medium"
                                style={{
                                  color: item.available ? "var(--pi-ink)" : "var(--pi-ink-tertiary)",
                                }}
                              >
                                {t(`bot.baseTool.${item.id}.title` as Parameters<typeof t>[0])}
                              </div>
                              <div className="text-[12px]" style={{ color: "var(--pi-ink-tertiary)" }}>
                                {subtitle}
                              </div>
                            </div>
                            <Switch
                              checked={checked}
                              disabled={!item.available}
                              onCheckedChange={(nextChecked) => {
                                const next = new Set(policy.disabledBaseTools ?? []);
                                if (nextChecked) {
                                  next.delete(item.id);
                                } else {
                                  next.add(item.id);
                                }
                                setPolicy({
                                  ...policy,
                                  disabledBaseTools: Array.from(next).sort(),
                                });
                              }}
                            />
                          </div>
                        );
                      })}
                    </div>
                  </div>
                ))}
              </div>

              <div className="flex justify-end pt-2">
                <Button variant="primary" size="sm" onClick={() => setBaseToolsOpen(false)}>
                  {t("common.done")}
                </Button>
              </div>
            </div>
          );
        })()}
      </Dialog>

      <ConfirmDialog
        open={confirmDelete}
        onOpenChange={setConfirmDelete}
        title={t("bot.deleteBot")}
        description={t("bot.deleteBotDesc")}
        confirmLabel={t("common.delete")}
        cancelLabel={t("common.cancel")}
        onConfirm={() => {
          if (!client) return;
          void deleteBot(client, bot.id)
            .then(async () => {
              const nextBots = useBotStore.getState().bots;
              await useSessionStore.getState().refreshSessionLists(client, nextBots);
              setConfirmDelete(false);
              onClose();
            })
            .catch((err) => {
              setSaveError(err instanceof Error ? err.message : "Failed to delete bot");
              setConfirmDelete(false);
            });
        }}
      />
    </>
  );
}
