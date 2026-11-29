import { useEffect, useRef, useState } from "react";
import { useI18n } from "../../i18n";
import { resizeImageToDataUrl } from "../../lib/avatar";
import { useConnectionStore } from "../../stores/connectionStore";
import { useSettingsStore } from "../../stores/settingsStore";
import { Button, InfoTip, Input, NoticeBar, Textarea } from "../../ui";
import { PiBrandMark } from "../shared/BrandAssets";

export function PersonalizationSettings() {
  const { t } = useI18n();
  const client = useConnectionStore((s) => s.client);
  const dark = useSettingsStore((s) => s.dark);
  const hostSettings = useSettingsStore((s) => s.hostSettings);
  const patchHostSettings = useSettingsStore((s) => s.patchHostSettings);

  const [nicknameDraft, setNicknameDraft] = useState(hostSettings?.userNickname ?? "");
  const [instructionDraft, setInstructionDraft] = useState(
    hostSettings?.customSystemInstruction ?? "",
  );
  const [nicknameSaved, setNicknameSaved] = useState(false);
  const [instructionSaved, setInstructionSaved] = useState(false);
  const [savingNickname, setSavingNickname] = useState(false);
  const [savingInstruction, setSavingInstruction] = useState(false);
  const [savingAvatar, setSavingAvatar] = useState(false);
  const [avatarError, setAvatarError] = useState<string | null>(null);
  const avatarInputRef = useRef<HTMLInputElement | null>(null);
  const timersRef = useRef<ReturnType<typeof setTimeout>[]>([]);

  useEffect(() => {
    return () => {
      for (const id of timersRef.current) clearTimeout(id);
      timersRef.current = [];
    };
  }, []);

  useEffect(() => {
    if (hostSettings) {
      setNicknameDraft(hostSettings.userNickname ?? "");
      setInstructionDraft(hostSettings.customSystemInstruction ?? "");
    }
  }, [hostSettings]);

  if (!hostSettings) {
    return (
      <div className="py-10 text-center text-[13px]" style={{ color: "var(--pi-ink-tertiary)" }}>
        {t("common.loading")}
      </div>
    );
  }

  const nicknameDirty = nicknameDraft.trim() !== (hostSettings.userNickname ?? "").trim();
  const instructionDirty =
    instructionDraft.trim() !== (hostSettings.customSystemInstruction ?? "").trim();
  const avatarUrl = hostSettings.userAvatar?.trim() || "";
  const fallbackInitial = (hostSettings.userNickname || hostSettings.deviceName || "")
    .trim()
    .slice(0, 1)
    .toUpperCase();

  return (
    <div className="space-y-3">
      <div className="space-y-2 py-4">
        <div className="flex flex-col justify-between gap-3 sm:flex-row sm:items-center">
          <div className="flex min-w-0 items-center gap-3.5">
            <div
              className="flex h-12 w-12 shrink-0 items-center justify-center overflow-hidden rounded-full"
              style={{
                background: "var(--pi-wash)",
                border: "0.5px solid var(--pi-hairline)",
                color: "var(--pi-ink-secondary)",
              }}
            >
              {avatarUrl ? (
                <img src={avatarUrl} alt="" className="h-full w-full object-cover" />
              ) : fallbackInitial ? (
                <span className="text-[16px] font-semibold">{fallbackInitial}</span>
              ) : (
                <PiBrandMark size={26} dark={dark} />
              )}
            </div>
            <div className="min-w-0">
              <div className="text-[13.5px] font-medium" style={{ color: "var(--pi-ink)" }}>
                {t("settings.avatarLabel")}
              </div>
            </div>
          </div>

          <div className="flex shrink-0 items-center gap-2">
            <input
              ref={avatarInputRef}
              type="file"
              accept="image/png,image/jpeg,image/webp"
              className="hidden"
              onChange={async (e) => {
                const file = e.target.files?.[0];
                e.target.value = "";
                if (!file || !client || savingAvatar) return;
                setAvatarError(null);
                setSavingAvatar(true);
                try {
                  const dataUrl = await resizeImageToDataUrl(file);
                  if (!dataUrl) {
                    setAvatarError(t("settings.avatarInvalid"));
                    return;
                  }
                  const ok = await patchHostSettings(client, { userAvatar: dataUrl });
                  if (!ok) {
                    setAvatarError(t("settings.avatarSaveFailed"));
                  }
                } finally {
                  setSavingAvatar(false);
                }
              }}
            />
            <Button
              variant="secondary"
              size="sm"
              disabled={!client || savingAvatar}
              onClick={() => avatarInputRef.current?.click()}
            >
              {avatarUrl ? t("settings.avatarChange") : t("settings.avatarUpload")}
            </Button>
            {avatarUrl && (
              <Button
                variant="ghost"
                size="sm"
                disabled={!client || savingAvatar}
                onClick={() => {
                  if (!client || savingAvatar) return;
                  setAvatarError(null);
                  setSavingAvatar(true);
                  void patchHostSettings(client, { clearUserAvatar: true })
                    .then((ok) => {
                      if (!ok) setAvatarError(t("settings.avatarSaveFailed"));
                    })
                    .finally(() => setSavingAvatar(false));
                }}
              >
                {t("settings.avatarRemove")}
              </Button>
            )}
          </div>
        </div>
        {avatarError && <NoticeBar tone="danger" message={avatarError} />}
      </div>

      <div className="flex flex-col justify-between gap-3 py-3.5 sm:flex-row sm:items-center">
        <div className="text-[13.5px] font-medium" style={{ color: "var(--pi-ink)" }}>
          {t("settings.nicknameLabel")}
        </div>

        <div className="flex items-center gap-2 sm:w-[290px]">
          <Input
            value={nicknameDraft}
            maxLength={64}
            placeholder={t("settings.nicknamePlaceholder")}
            onChange={(e) => {
              setNicknameDraft(e.target.value);
              setNicknameSaved(false);
            }}
          />
          <Button
            variant="secondary"
            size="sm"
            disabled={!client || !nicknameDirty || savingNickname}
            onClick={() => {
              if (!client || savingNickname) return;
              setSavingNickname(true);
              void patchHostSettings(client, { userNickname: nicknameDraft.trim() })
                .then((ok) => {
                  if (!ok) return;
                  setNicknameSaved(true);
                  const id = setTimeout(() => setNicknameSaved(false), 1600);
                  timersRef.current.push(id);
                })
                .finally(() => setSavingNickname(false));
            }}
          >
            {nicknameSaved ? t("bot.saved") : t("common.save")}
          </Button>
        </div>
      </div>

      <div className="space-y-3 py-4">
        <div className="flex items-center gap-1.5">
          <span className="text-[13.5px] font-medium" style={{ color: "var(--pi-ink)" }}>
            {t("settings.customInstructionLabel")}
          </span>
          <InfoTip
            text={t("settings.customInstructionDesc")}
            label={t("settings.customInstructionLabel")}
          />
        </div>

        <Textarea
          rows={5}
          value={instructionDraft}
          placeholder={t("settings.customInstructionPlaceholder")}
          onChange={(e) => {
            setInstructionDraft(e.target.value);
            setInstructionSaved(false);
          }}
        />

        <div className="flex justify-end">
          <Button
            variant="primary"
            size="sm"
            disabled={!client || !instructionDirty || savingInstruction}
            onClick={() => {
              if (!client || savingInstruction) return;
              setSavingInstruction(true);
              void patchHostSettings(client, {
                customSystemInstruction: instructionDraft.trim(),
              })
                .then((ok) => {
                  if (!ok) return;
                  setInstructionSaved(true);
                  const id = setTimeout(() => setInstructionSaved(false), 1600);
                  timersRef.current.push(id);
                })
                .finally(() => setSavingInstruction(false));
            }}
          >
            {instructionSaved ? t("bot.saved") : t("common.save")}
          </Button>
        </div>
      </div>
    </div>
  );
}
