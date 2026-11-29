import { useState } from "react";
import type { HostPendingToolApprovalDto, ToolApprovalDecision } from "../../api/types";
import { useI18n } from "../../i18n";
import { Button, NoticeBar, StatusDot } from "../../ui";

export function ToolApprovalCard({
  approval,
  onResolve,
}: {
  approval: HostPendingToolApprovalDto;
  onResolve: (approvalId: string, decision: ToolApprovalDecision) => Promise<void>;
}) {
  const { t } = useI18n();
  const [submitting, setSubmitting] = useState<ToolApprovalDecision | null>(null);
  const [error, setError] = useState<string | null>(null);

  const isDestructive = approval.riskLevel === "destructive";
  const isOutsideWorkspace = approval.riskLevel === "outside_workspace";

  const titleKey = isDestructive
    ? "approval.titleDestructive"
    : isOutsideWorkspace
      ? "approval.titleOutsideWorkspace"
      : "approval.titleCommand";

  const reasonKey = isDestructive
    ? "approval.reasonDestructive"
    : isOutsideWorkspace
      ? "approval.reasonOutsideWorkspace"
      : "approval.reasonCommand";

  const dotTone = isDestructive ? "danger" : isOutsideWorkspace ? "warning" : "neutral";
  const previewTarget = approval.command || approval.path || approval.detail;

  const submit = async (decision: ToolApprovalDecision) => {
    if (submitting) return;
    setSubmitting(decision);
    setError(null);
    try {
      await onResolve(approval.id, decision);
    } catch (err) {
      setError(err instanceof Error ? err.message : t("approval.submitError"));
    } finally {
      setSubmitting(null);
    }
  };

  return (
    <div
      className="my-3.5 rounded-[12px] px-4 py-3.5"
      style={{
        background: "var(--pi-surface)",
        boxShadow: "0 2px 14px -6px rgba(15, 23, 42, 0.1), 0 0 0 1px var(--pi-canvas-border)",
      }}
    >
      <div className="flex flex-wrap items-baseline justify-between gap-x-3 gap-y-1">
        <div className="flex items-center gap-2">
          <StatusDot tone={dotTone} />
          <span className="text-[13px] font-medium" style={{ color: "var(--pi-ink)" }}>
            {t(titleKey)}
          </span>
        </div>
        <span
          className="font-mono text-[11.5px]"
          style={{ color: "var(--pi-ink-tertiary)" }}
        >
          {approval.toolName}
        </span>
      </div>

      {previewTarget && (
        <pre
          className="mt-2.5 max-h-[140px] overflow-x-auto overflow-y-auto rounded-[8px] px-3 py-2 font-mono text-[12px] leading-[1.5] whitespace-pre-wrap break-all"
          style={{
            background: "var(--pi-paper)",
            color: "var(--pi-ink)",
          }}
        >
          {previewTarget}
        </pre>
      )}

      {isOutsideWorkspace && approval.workspaceRoot && (
        <div className="mt-1.5 truncate text-[11.5px]" style={{ color: "var(--pi-ink-tertiary)" }}>
          {t("approval.workspaceRoot", { path: approval.workspaceRoot })}
        </div>
      )}

      {error && (
        <div className="mt-2">
          <NoticeBar tone="danger" message={error} />
        </div>
      )}

      <div className="mt-3 flex flex-wrap items-center justify-between gap-2">
        <span className="text-[11.5px]" style={{ color: "var(--pi-ink-tertiary)" }}>
          {t(reasonKey)}
        </span>
        <div className="flex flex-wrap items-center gap-1.5">
          <Button
            variant="ghost"
            size="sm"
            disabled={submitting !== null}
            onClick={() => void submit("deny")}
          >
            {t("approval.deny")}
          </Button>
          {!isDestructive && (
            <Button
              variant="secondary"
              size="sm"
              disabled={submitting !== null}
              onClick={() => void submit("allow_session")}
            >
              {t("approval.allowSession")}
            </Button>
          )}
          <Button
            variant={isDestructive ? "danger" : "primary"}
            size="sm"
            disabled={submitting !== null}
            onClick={() => void submit("allow_once")}
          >
            {t("approval.allowOnce")}
          </Button>
        </div>
      </div>
    </div>
  );
}
