import { useCallback, useEffect, useRef, useState } from "react";
import { formatGoalPhase } from "../../api/formatters";
import type { HostGoalDto } from "../../api/types";
import { useI18n } from "../../i18n";
import { useConnectionStore } from "../../stores/connectionStore";
import { useSessionStore } from "../../stores/sessionStore";
import { useSuperStore } from "../../stores/superStore";
import { Button, IconButton } from "../../ui";
import { BrandIcon } from "../shared/BrandAssets";

export function GoalBar({ sessionId }: { sessionId: string }) {
  const { t } = useI18n();
  const client = useConnectionStore((s) => s.client);
  const goalVersion = useSuperStore((s) => s.goalVersion);

  const [goal, setGoal] = useState<HostGoalDto | null>(null);
  const [busy, setBusy] = useState(false);
  const lastSessionRef = useRef<string>(sessionId);

  const refresh = useCallback(
    async (isCancelled?: () => boolean) => {
      if (!client || !sessionId) {
        if (!isCancelled?.()) setGoal(null);
        return;
      }
      try {
        const res = await client.getSessionGoal(sessionId);
        if (!isCancelled?.()) setGoal(res.goal ?? null);
      } catch {
        // Keep previous goal visible on transient poll errors
      }
    },
    [client, sessionId],
  );

  useEffect(() => {
    let cancelled = false;
    if (lastSessionRef.current !== sessionId) {
      lastSessionRef.current = sessionId;
      setGoal(null);
    }
    void refresh(() => cancelled);
    return () => {
      cancelled = true;
    };
  }, [goalVersion, refresh, sessionId]);

  if (!goal || goal.phase === "completed" || goal.phase === "complete") {
    return null;
  }

  const isPaused = goal.phase === "paused" || (goal.phase === "active" && !goal.armed);
  const isBlocked = goal.phase === "blocked";
  const isRoundLimit = isBlocked && goal.blockedReason === "round-limit";
  const blockedText = isBlocked
    ? goal.blockedReason === "round-limit"
      ? t("goal.blockedRoundLimit")
      : (goal.blockedReason ?? "")
    : "";
  const hasMaxRounds = goal.maxRounds > 0;
  const pct = hasMaxRounds
    ? Math.min(100, Math.round((goal.roundsStarted / goal.maxRounds) * 100))
    : 0;

  return (
    <div className="mx-auto mb-2 w-full max-w-[760px]">
      <div
        className="flex flex-col gap-1 rounded-[12px] px-3 py-1.5"
        style={{
          background: "var(--pi-chrome)",
          border: "1px solid var(--pi-canvas-border)",
        }}
      >
        <div className="flex flex-wrap items-center justify-between gap-2.5">
          <div className="flex min-w-0 flex-1 items-center gap-2">
            <span
              aria-hidden="true"
              className={`h-2 w-2 shrink-0 rounded-full ${!isPaused && !isBlocked ? "animate-pulse" : ""}`}
              style={{
                background: isPaused
                  ? "var(--pi-ink-tertiary)"
                  : isBlocked
                    ? "var(--pi-warning)"
                    : "var(--pi-accent)",
              }}
            />
            <span
              title={goal.objective}
              className="min-w-0 truncate text-[12.5px] font-medium"
              style={{ color: "var(--pi-ink)" }}
            >
              {goal.objective}
            </span>
            {(isPaused || isBlocked) && (
              <span
                className="shrink-0 text-[11.5px] font-medium"
                style={{ color: isBlocked ? "var(--pi-warning)" : "var(--pi-ink-tertiary)" }}
              >
                · {formatGoalPhase(isPaused ? "paused" : goal.phase, t)}
              </span>
            )}
          </div>

          <div className="flex shrink-0 items-center gap-2.5">
            <div className="flex items-center gap-2">
              {hasMaxRounds && (
                <div
                  className="hidden h-1 w-14 overflow-hidden rounded-full sm:block"
                  style={{ background: "var(--pi-wash)" }}
                >
                  <div
                    className="h-full rounded-full transition-all duration-200"
                    style={{ width: `${pct}%`, background: "var(--pi-accent)" }}
                  />
                </div>
              )}
              <span className="text-[11.5px] tabular-nums" style={{ color: "var(--pi-ink-tertiary)" }}>
                {hasMaxRounds
                  ? t("goal.roundsProgress", { current: goal.roundsStarted, max: goal.maxRounds })
                  : goal.roundsStarted > 0
                    ? t("goal.roundOnly", { current: goal.roundsStarted })
                    : t("goal.starting")}
              </span>
            </div>

            <div className="flex items-center gap-0.5">
              {isPaused || isBlocked ? (
                <Button
                  variant="ghost"
                  size="sm"
                  disabled={busy || !client}
                  onClick={() => {
                    if (!client) return;
                    setBusy(true);
                    void client
                      .resumeSessionGoal(sessionId, isRoundLimit ? { extraRounds: 10 } : undefined)
                      .then((res) => {
                        if (res.goal !== undefined) setGoal(res.goal ?? null);
                      })
                      .catch((err) => {
                        useSessionStore.setState({
                          actionError: err instanceof Error ? err.message : "Failed to resume goal",
                        });
                      })
                      .finally(() => setBusy(false));
                  }}
                >
                  {isRoundLimit ? t("goal.extendResume") : t("goal.resume")}
                </Button>
              ) : (
                <Button
                  variant="ghost"
                  size="sm"
                  disabled={busy || !client}
                  onClick={() => {
                    if (!client) return;
                    setBusy(true);
                    void client
                      .pauseSessionGoal(sessionId)
                      .then((res) => {
                        if (res.goal !== undefined) setGoal(res.goal ?? null);
                      })
                      .catch((err) => {
                        useSessionStore.setState({
                          actionError: err instanceof Error ? err.message : "Failed to pause goal",
                        });
                      })
                      .finally(() => setBusy(false));
                  }}
                >
                  {t("goal.pause")}
                </Button>
              )}
              <IconButton
                size="sm"
                label={t("goal.stop")}
                disabled={busy || !client}
                onClick={() => {
                  if (!client) return;
                  setBusy(true);
                  void client
                    .deleteSessionGoal(sessionId)
                    .then(() => setGoal(null))
                    .catch((err) => {
                      useSessionStore.setState({
                        actionError: err instanceof Error ? err.message : "Failed to stop goal",
                      });
                    })
                    .finally(() => setBusy(false));
                }}
              >
                <BrandIcon name="navigation/close" size={13} />
              </IconButton>
            </div>
          </div>
        </div>
        {blockedText && (
          <div
            className="truncate pl-4 text-[11.5px]"
            title={blockedText}
            style={{ color: "var(--pi-warning)" }}
          >
            {blockedText}
          </div>
        )}
      </div>
    </div>
  );
}
