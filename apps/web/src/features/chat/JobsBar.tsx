import { useCallback, useEffect, useRef, useState } from "react";
import { formatJobStatus } from "../../api/formatters";
import type { HostJobOutputDto, HostJobSnapshotDto } from "../../api/types";
import { useI18n } from "../../i18n";
import { useConnectionStore } from "../../stores/connectionStore";
import { useSessionStore } from "../../stores/sessionStore";
import { useSuperStore } from "../../stores/superStore";
import { Button, Dialog, IconButton, StatusDot } from "../../ui";
import { BrandIcon } from "../shared/BrandAssets";

export function JobsBar({ sessionId }: { sessionId: string }) {
  const { t } = useI18n();
  const client = useConnectionStore((s) => s.client);
  const jobsVersion = useSuperStore((s) => s.jobsVersion);

  const [jobs, setJobs] = useState<HostJobSnapshotDto[]>([]);
  const [expanded, setExpanded] = useState(false);
  const [busyId, setBusyId] = useState<string | null>(null);
  const [confirmKillId, setConfirmKillId] = useState<string | null>(null);
  const [jobOutput, setJobOutput] = useState<{
    jobId: string;
    label: string;
    detail: HostJobOutputDto;
  } | null>(null);
  const lastSessionIdRef = useRef(sessionId);

  const refresh = useCallback(
    async (isCancelled?: () => boolean) => {
      if (!client || !sessionId) {
        if (!isCancelled?.()) setJobs([]);
        return;
      }
      try {
        const list = await client.listSessionJobs(sessionId);
        if (!isCancelled?.()) setJobs(list);
      } catch {
        // Stale-while-revalidate: keep existing list on transient poll failure.
      }
    },
    [client, sessionId],
  );

  useEffect(() => {
    let cancelled = false;
    // Clear immediately only when switching to a different session; avoid flicker on same-session updates.
    if (lastSessionIdRef.current !== sessionId) {
      lastSessionIdRef.current = sessionId;
      setJobs([]);
      setJobOutput(null);
      setConfirmKillId(null);
    }
    void refresh(() => cancelled);
    return () => {
      cancelled = true;
    };
  }, [jobsVersion, refresh, sessionId]);

  useEffect(() => {
    if (!confirmKillId) return undefined;
    const timer = setTimeout(() => setConfirmKillId(null), 3000);
    return () => clearTimeout(timer);
  }, [confirmKillId]);

  // Live refresh output dialog while the inspected job is still running.
  const inspectedJobId = jobOutput?.jobId ?? null;
  const inspectedRunning = jobOutput?.detail.status === "running";
  useEffect(() => {
    if (!client || !sessionId || !inspectedJobId || !inspectedRunning) return undefined;
    let cancelled = false;
    const timer = setInterval(() => {
      void client
        .getSessionJobOutput(sessionId, inspectedJobId)
        .then((detail) => {
          if (!cancelled) {
            setJobOutput((prev) => (prev && prev.jobId === inspectedJobId ? { ...prev, detail } : prev));
          }
        })
        .catch(() => {});
    }, 1000);
    return () => {
      cancelled = true;
      clearInterval(timer);
    };
  }, [client, inspectedJobId, inspectedRunning, sessionId]);

  if (jobs.length === 0) return null;

  const runningCount = jobs.filter((j) => j.status === "running").length;

  return (
    <>
      <div className="mx-auto mb-2 w-full max-w-[760px]">
        <div
          className="rounded-[12px] px-3 py-1.5"
          style={{
            background: "var(--pi-chrome)",
            border: "1px solid var(--pi-canvas-border)",
          }}
        >
          <div className="flex items-center justify-between gap-2">
            <button
              type="button"
              aria-expanded={expanded}
              onClick={() => setExpanded((v) => !v)}
              className="flex min-w-0 flex-1 items-center gap-2 text-left"
            >
              <BrandIcon
                name={expanded ? "navigation/chevron_down" : "navigation/chevron_right"}
                size={12}
                style={{ color: "var(--pi-ink-tertiary)" }}
              />
              <BrandIcon name="system/terminal" size={14} style={{ color: "var(--pi-accent)" }} />
              <span className="truncate text-[12.5px] font-medium" style={{ color: "var(--pi-ink)" }}>
                {t("inspector.jobsTitle")}
              </span>
              <span
                className="text-[11.5px] font-medium tabular-nums"
                style={{ color: runningCount > 0 ? "var(--pi-accent)" : "var(--pi-ink-tertiary)" }}
              >
                {jobs.length}
              </span>
            </button>

            {jobs.some((j) => j.status !== "running") && (
              <Button
                variant="ghost"
                size="sm"
                onClick={() => {
                  if (!client) return;
                  void client
                    .clearSettledSessionJobs(sessionId)
                    .then(() => refresh())
                    .catch((err) => {
                      useSessionStore.setState({
                        actionError: err instanceof Error ? err.message : "Failed to clear jobs",
                      });
                    });
                }}
              >
                {t("inspector.jobsClearSettled")}
              </Button>
            )}
          </div>

          {expanded && (
            <div className="mt-2 space-y-1.5 border-t pt-2" style={{ borderColor: "var(--pi-canvas-border)" }}>
              {jobs.map((job) => {
                const armedKill = confirmKillId === job.id;
                return (
                  <div
                    key={job.id}
                    className="flex items-center justify-between gap-2 rounded-[9px] px-2.5 py-1.5 text-[12px]"
                    style={{
                      background: "var(--pi-canvas)",
                      border: "1px solid var(--pi-canvas-border)",
                    }}
                  >
                    <div className="flex min-w-0 flex-1 items-center gap-2">
                      <span className="truncate font-medium" style={{ color: "var(--pi-ink)" }}>
                        {job.label || job.command}
                      </span>
                      <span
                        className="inline-flex shrink-0 items-center gap-1.5 text-[11.5px] font-medium"
                        style={{
                          color:
                            job.status === "running"
                              ? "var(--pi-accent)"
                              : job.status === "failed"
                                ? "var(--pi-danger)"
                                : "var(--pi-ink-tertiary)",
                        }}
                      >
                        <StatusDot
                          tone={
                            job.status === "running"
                              ? "accent"
                              : job.status === "failed"
                                ? "danger"
                                : "neutral"
                          }
                        />
                        <span>{formatJobStatus(job.status, t)}</span>
                        {job.exitCode !== null && job.exitCode !== undefined && job.status !== "running" && (
                          <span className="tabular-nums opacity-75">({job.exitCode})</span>
                        )}
                      </span>
                    </div>
                    <div className="flex shrink-0 items-center gap-1">
                      <Button
                        variant="ghost"
                        size="sm"
                        onClick={() => {
                          if (!client) return;
                          void client
                            .getSessionJobOutput(sessionId, job.id)
                            .then((detail) =>
                              setJobOutput({
                                jobId: job.id,
                                label: job.label || job.command,
                                detail,
                              }),
                            )
                            .catch((err) => {
                              useSessionStore.setState({
                                actionError:
                                  err instanceof Error ? err.message : "Failed to load job output",
                              });
                            });
                        }}
                      >
                        {t("inspector.jobOutput")}
                      </Button>
                      {job.status === "running" && (
                        armedKill ? (
                          <Button
                            variant="danger"
                            size="sm"
                            disabled={busyId === job.id}
                            onClick={() => {
                              if (!client) return;
                              setConfirmKillId(null);
                              setBusyId(job.id);
                              void client
                                .killSessionJob(sessionId, job.id)
                                .then(() => refresh())
                                .catch((err) => {
                                  useSessionStore.setState({
                                    actionError:
                                      err instanceof Error ? err.message : "Failed to stop job",
                                  });
                                })
                                .finally(() => setBusyId(null));
                            }}
                          >
                            {t("inspector.jobKill")}
                          </Button>
                        ) : (
                          <IconButton
                            size="sm"
                            label={t("inspector.jobKill")}
                            disabled={busyId === job.id}
                            onClick={() => setConfirmKillId(job.id)}
                          >
                            <BrandIcon name="action/stop" size={13} />
                          </IconButton>
                        )
                      )}
                    </div>
                  </div>
                );
              })}
            </div>
          )}
        </div>
      </div>

      <Dialog
        open={Boolean(jobOutput)}
        onOpenChange={(v) => {
          if (!v) setJobOutput(null);
        }}
        title={jobOutput?.label}
        maxWidthClass="max-w-[640px]"
      >
        {jobOutput && (
          <div className="space-y-2">
            <div className="flex flex-wrap items-center justify-between gap-2 text-[12px]" style={{ color: "var(--pi-ink-tertiary)" }}>
              <span className="inline-flex items-center gap-1.5">
                <StatusDot
                  tone={
                    jobOutput.detail.status === "running"
                      ? "accent"
                      : jobOutput.detail.status === "failed"
                        ? "danger"
                        : "neutral"
                  }
                />
                <span>{formatJobStatus(jobOutput.detail.status, t)}</span>
                {jobOutput.detail.exitCode !== null && jobOutput.detail.exitCode !== undefined && (
                  <span className="tabular-nums">· exit {jobOutput.detail.exitCode}</span>
                )}
              </span>
              {jobOutput.detail.truncated && (
                <span className="text-[11.5px]" style={{ color: "var(--pi-warning)" }}>
                  {jobOutput.detail.logPath || "…"}
                </span>
              )}
            </div>
            <pre
              data-scrollable
              className="max-h-[60vh] overflow-auto rounded-[10px] p-3 text-[12px] whitespace-pre-wrap break-words"
              style={{
                background: "var(--pi-paper)",
                color: "var(--pi-ink)",
                fontFamily: "var(--pi-font-mono)",
              }}
            >
              {jobOutput.detail.output || "(empty)"}
            </pre>
          </div>
        )}
      </Dialog>
    </>
  );
}
