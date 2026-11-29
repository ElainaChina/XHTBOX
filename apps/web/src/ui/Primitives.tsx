import type { MouseEvent, ReactNode } from "react";

export function Card({
  children,
  className = "",
}: {
  children: ReactNode;
  className?: string;
}) {
  return <div className={`pi-card pi-section-panel ${className}`}>{children}</div>;
}

export function StatusDot({
  tone = "neutral",
  pulse = false,
  className = "",
}: {
  tone?: "neutral" | "accent" | "success" | "warning" | "danger";
  pulse?: boolean;
  className?: string;
}) {
  const color =
    tone === "success"
      ? "var(--pi-success)"
      : tone === "warning"
        ? "var(--pi-warning)"
        : tone === "danger"
          ? "var(--pi-danger)"
          : tone === "accent"
            ? "var(--pi-accent)"
            : "var(--pi-ink-tertiary)";

  return (
    <span
      aria-hidden="true"
      className={`inline-block h-[6px] w-[6px] shrink-0 rounded-full ${pulse ? "motion-safe:animate-pulse" : ""} ${className}`}
      style={{ background: color }}
    />
  );
}

export function MetaLine({
  items,
  className = "",
}: {
  items: Array<string | null | undefined | false>;
  className?: string;
}) {
  const visible = items.filter((item): item is string => Boolean(item && item.trim()));
  if (visible.length === 0) return null;
  return (
    <span
      className={`inline-flex flex-wrap items-center gap-x-1.5 gap-y-0.5 text-[11.5px] leading-[1.45] ${className}`}
      style={{ color: "var(--pi-ink-tertiary)" }}
    >
      {visible.map((item, idx) => (
        <span key={`${item}-${idx}`} className="inline-flex items-center gap-1.5">
          {idx > 0 && <span aria-hidden="true">·</span>}
          <span>{item}</span>
        </span>
      ))}
    </span>
  );
}

export function Badge({
  children,
  tone = "neutral",
  className = "",
}: {
  children: ReactNode;
  tone?: "neutral" | "accent" | "success" | "warning" | "danger";
  className?: string;
}) {
  const color =
    tone === "accent"
      ? "var(--pi-accent)"
      : tone === "success"
        ? "var(--pi-success)"
        : tone === "warning"
          ? "var(--pi-warning)"
          : tone === "danger"
            ? "var(--pi-danger)"
            : "var(--pi-ink-tertiary)";

  return (
    <span
      className={`pi-badge inline-flex items-center gap-1 text-[11.5px] leading-[1.35] font-medium ${className}`}
      style={{ color }}
    >
      {children}
    </span>
  );
}

export function NoticeBar({
  tone = "info",
  message,
  action,
  className = "",
}: {
  tone?: "info" | "danger" | "warning";
  message: string;
  action?: ReactNode;
  className?: string;
}) {
  const color =
    tone === "danger"
      ? "var(--pi-danger)"
      : tone === "warning"
        ? "var(--pi-warning)"
        : "var(--pi-ink-secondary)";

  return (
    <div
      className={`pi-notice-bar flex items-center justify-between gap-3 px-3.5 py-2 text-[12.5px] leading-[1.5] ${className}`}
      style={{
        background: "var(--pi-wash)",
        border: "1px solid var(--pi-canvas-border)",
        color,
      }}
    >
      <span className="min-w-0 truncate">{message}</span>
      {action && <div className="shrink-0">{action}</div>}
    </div>
  );
}

export function EmptyState({
  icon,
  title,
  description,
  action,
}: {
  icon?: ReactNode;
  title: string;
  description?: string;
  action?: ReactNode;
}) {
  return (
    <div className="flex flex-col items-center justify-center px-6 py-10 text-center">
      {icon && (
        <div
          className="mb-3 flex h-10 w-10 items-center justify-center rounded-lg"
          style={{ background: "var(--pi-wash)", color: "var(--pi-ink-secondary)" }}
        >
          {icon}
        </div>
      )}
      <div className="text-[14.5px] font-semibold" style={{ color: "var(--pi-ink)" }}>
        {title}
      </div>
      {description && (
        <p
          className="mt-1.5 max-w-[360px] text-[12.5px] leading-[1.55]"
          style={{ color: "var(--pi-ink-tertiary)", textWrap: "pretty" }}
        >
          {description}
        </p>
      )}
      {action && <div className="mt-4">{action}</div>}
    </div>
  );
}

export function SplitHandle({
  active = false,
  label,
  onMouseDown,
  onDoubleClick,
}: {
  active?: boolean;
  label: string;
  onMouseDown: (e: MouseEvent) => void;
  onDoubleClick?: () => void;
}) {
  return (
    <div
      onMouseDown={onMouseDown}
      onDoubleClick={onDoubleClick}
      role="separator"
      aria-orientation="vertical"
      aria-label={label}
      className="group/resizer relative flex h-full w-[8px] shrink-0 cursor-col-resize items-center justify-center select-none"
    >
      <span
        aria-hidden="true"
        className={`h-10 w-[3px] rounded-full transition-opacity duration-150 ${
          active ? "opacity-100" : "opacity-0 group-hover/resizer:opacity-100"
        }`}
        style={{ background: "color-mix(in oklab, var(--pi-accent) 45%, transparent)" }}
      />
    </div>
  );
}

export function Skeleton({ className = "" }: { className?: string }) {
  return <div aria-hidden="true" className={`pi-skeleton-pulse rounded-[6px] ${className}`} />;
}

export function ChatLoadingSkeleton() {
  return (
    <div
      aria-busy="true"
      className="mx-auto w-full max-w-[760px] space-y-6 px-4 py-6 sm:px-6"
    >
      <div className="flex justify-end">
        <Skeleton className="h-10 w-[52%] max-w-[320px] rounded-[10px]" />
      </div>
      <div className="space-y-2.5">
        <Skeleton className="h-4 w-32" />
        <Skeleton className="h-4 w-[92%]" />
        <Skeleton className="h-4 w-[78%]" />
        <Skeleton className="h-4 w-[62%]" />
      </div>
      <div className="flex justify-end pt-2">
        <Skeleton className="h-9 w-[38%] max-w-[240px] rounded-[10px]" />
      </div>
      <div className="space-y-2.5">
        <Skeleton className="h-4 w-28" />
        <Skeleton className="h-4 w-[86%]" />
        <Skeleton className="h-4 w-[68%]" />
      </div>
    </div>
  );
}
