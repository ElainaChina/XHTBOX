import { afterEach, describe, expect, it, vi } from "vitest";
import type { HostClient } from "../api/hostClient";
import type { HostBotDto, HostSessionDetailDto } from "../api/types";
import { useSessionStore } from "../stores/sessionStore";
import { useStreamStore } from "../stores/streamStore";

function makeAssistantMessage(id: number, runId: string, text: string) {
  return {
    id,
    role: "assistant",
    text,
    streaming: false,
    status: "done",
    startedAt: 1000,
    finishedAt: 2000,
    runId,
    error: null,
    reminder: null,
    retrying: false,
    notice: null,
    summary: null,
    customType: null,
    customPayload: null,
    injectedSource: null,
    steps: [{ kind: "text", id: id * 10, text, tool: null, customType: null, payload: null }],
  };
}

function makeUserMessage(id: number, runId: string, text: string) {
  return {
    id,
    role: "user",
    text,
    streaming: false,
    status: "done",
    startedAt: 900,
    finishedAt: 900,
    runId,
    error: null,
    reminder: null,
    retrying: false,
    notice: null,
    summary: null,
    customType: null,
    customPayload: null,
    injectedSource: null,
    steps: [],
  };
}

describe("sessionStore resilience", () => {
  it("coalesces concurrent loadSession calls without discarding final transcript", async () => {
    useStreamStore.getState().resetAll();
    useSessionStore.getState().reset();
    useSessionStore.setState({
      summariesById: {
        s1: {
          id: "s1",
          botId: "home",
          title: "Test",
          updatedAtMs: 1000,
          cwd: "/tmp",
          pinned: false,
          archived: false,
          memoryExcluded: false,
          busy: false,
        },
      },
      sessionIdsByBot: { home: ["s1"] },
      activeSessionId: "s1",
    });

    let callCount = 0;
    let resolveFirst!: (val: HostSessionDetailDto) => void;
    let resolveSecond!: (val: HostSessionDetailDto) => void;

    const fakeClient = {
      getSession: vi.fn(() => {
        callCount++;
        if (callCount === 1) {
          return new Promise<HostSessionDetailDto>((res) => {
            resolveFirst = res;
          });
        }
        return new Promise<HostSessionDetailDto>((res) => {
          resolveSecond = res;
        });
      }),
    } as unknown as HostClient;

    const p1 = useSessionStore.getState().loadSession(fakeClient, "s1", "zh-CN");
    const p2 = useSessionStore.getState().loadSession(fakeClient, "s1", "zh-CN");

    resolveFirst({
      sessionId: "s1",
      busy: false,
      messages: [makeUserMessage(1, "r1", "hi"), makeAssistantMessage(2, "r1", "first")],
      queuedInputs: [],
    });

    await Promise.resolve();
    await Promise.resolve();

    resolveSecond({
      sessionId: "s1",
      busy: false,
      messages: [
        makeUserMessage(1, "r1", "hi"),
        makeAssistantMessage(2, "r1", "first"),
        makeUserMessage(3, "r2", "next"),
        makeAssistantMessage(4, "r2", "second"),
      ],
      queuedInputs: [],
    });

    await Promise.all([p1, p2]);
    const turns = useSessionStore.getState().transcriptsById["s1"]?.turns ?? [];
    expect(turns.map((t) => `${t.role}:${t.rawText}`)).toEqual([
      "user:hi",
      "assistant:first",
      "user:next",
      "assistant:second",
    ]);
  });

  it("carries finished liveRun forward before starting next run if host transcript lags", async () => {
    useStreamStore.getState().resetAll();
    useSessionStore.getState().reset();
    useSessionStore.setState({
      summariesById: {
        s2: {
          id: "s2",
          botId: "home",
          title: "Chat",
          updatedAtMs: 1000,
          cwd: "/tmp",
          pinned: false,
          archived: false,
          memoryExcluded: false,
          busy: false,
        },
      },
      sessionIdsByBot: { home: ["s2"] },
      transcriptsById: {
        s2: {
          sessionId: "s2",
          turns: [],
          usage: null,
          contextPercent: 0,
          queuedInputs: [],
          pendingQuestion: null,
          loadedAt: 1000,
        },
      },
      activeSessionId: "s2",
    });

    const fakeClient = {
      sendPrompt: vi.fn(async () => ({ ok: true })),
    } as unknown as HostClient;

    for (let i = 1; i <= 5; i++) {
      await useSessionStore.getState().sendMessage(fakeClient, {
        sessionId: "s2",
        botId: "home",
        locale: "zh-CN",
        sendWhileRunning: "steer",
        overrideText: `msg-${i}`,
      });
      const live = useStreamStore.getState().activeBySession["s2"];
      expect(live).toBeDefined();
      useStreamStore.getState().finishRun("s2", live!.runId, "done", `reply-${i}`);
      useSessionStore.getState().setSessionBusy("s2", false);
    }

    const committed = useSessionStore.getState().transcriptsById["s2"]?.turns ?? [];
    const latestLive = useStreamStore.getState().activeBySession["s2"];
    const committedReplies = committed.filter((t) => t.role === "assistant").map((t) => t.rawText);
    expect(committedReplies).toEqual(["reply-1", "reply-2", "reply-3", "reply-4"]);
    expect(latestLive?.blocks.some((b) => b.kind === "text" && b.text === "reply-5")).toBe(true);
  });

  it("defers session creation until first message is sent in draft mode", async () => {
    useStreamStore.getState().resetAll();
    useSessionStore.getState().reset();
    useSessionStore.getState().startDraftSession("home");
    useSessionStore.getState().setDraftModel("home", "openai/gpt-5", "high");

    expect(useSessionStore.getState().activeSessionId).toBe("");
    expect(useSessionStore.getState().draftBotId).toBe("home");

    const fakeClient = {
      createSession: vi.fn(async () => ({ sessionId: "s-lazy-1", cwd: "/tmp" })),
      getSession: vi.fn(async () => ({
        sessionId: "s-lazy-1",
        busy: false,
        messages: [],
        queuedInputs: [],
      })),
      setSessionModel: vi.fn(async () => ({ ok: true })),
      sendPrompt: vi.fn(async () => ({ ok: true })),
    } as unknown as HostClient;

    await useSessionStore.getState().sendMessage(fakeClient, {
      sessionId: "",
      botId: "home",
      locale: "zh-CN",
      sendWhileRunning: "steer",
      overrideText: "hello lazy session",
    });

    expect(fakeClient.createSession).toHaveBeenCalledTimes(1);
    expect(fakeClient.setSessionModel).toHaveBeenCalledWith("s-lazy-1", "openai", "gpt-5", "HIGH");
    expect(fakeClient.sendPrompt).toHaveBeenCalledWith(
      "s-lazy-1",
      expect.objectContaining({ text: "hello lazy session", steer: false }),
    );
    expect(useSessionStore.getState().activeSessionId).toBe("s-lazy-1");
    expect(useSessionStore.getState().draftBotId).toBeNull();
  });

  it("reports instant running and completion feedback for /compact and /goal", async () => {
    useStreamStore.getState().resetAll();
    useSessionStore.getState().reset();
    useSessionStore.setState({
      summariesById: {
        s3: {
          id: "s3",
          botId: "home",
          title: "Slash",
          updatedAtMs: 1000,
          cwd: "/tmp",
          pinned: false,
          archived: false,
          memoryExcluded: false,
          busy: false,
        },
      },
      sessionIdsByBot: { home: ["s3"] },
      activeSessionId: "s3",
    });

    let resolveCompact!: (val: { ok: boolean; message?: string }) => void;
    const fakeClient = {
      compactSession: vi.fn(
        () =>
          new Promise<{ ok: boolean; message?: string }>((res) => {
            resolveCompact = res;
          }),
      ),
      getSession: vi.fn(async () => ({
        sessionId: "s3",
        busy: false,
        messages: [],
        queuedInputs: [],
      })),
      createSessionGoal: vi.fn(async () => ({ ok: true })),
      pauseSessionGoal: vi.fn(async () => ({ ok: true })),
      resumeSessionGoal: vi.fn(async () => ({ ok: true })),
      deleteSessionGoal: vi.fn(async () => ({ ok: true })),
      sendPrompt: vi.fn(async () => ({ ok: true })),
    } as unknown as HostClient;

    const compactPromise = useSessionStore.getState().sendMessage(fakeClient, {
      sessionId: "s3",
      botId: "home",
      locale: "zh-CN",
      sendWhileRunning: "steer",
      overrideText: "/compact",
    });

    expect(useSessionStore.getState().slashStatusBySession["s3"]?.phase).toBe("running");
    resolveCompact({ ok: true });
    await compactPromise;
    expect(useSessionStore.getState().slashStatusBySession["s3"]?.phase).toBe("done");

    await useSessionStore.getState().sendMessage(fakeClient, {
      sessionId: "s3",
      botId: "home",
      locale: "zh-CN",
      sendWhileRunning: "steer",
      overrideText: "/goal Ship desktop polish",
    });

    expect(fakeClient.createSessionGoal).toHaveBeenCalledWith("s3", {
      objective: "Ship desktop polish",
    });
    expect(fakeClient.sendPrompt).toHaveBeenCalledWith(
      "s3",
      expect.objectContaining({ text: "Ship desktop polish" }),
    );

    await useSessionStore.getState().sendMessage(fakeClient, {
      sessionId: "s3",
      botId: "home",
      locale: "zh-CN",
      sendWhileRunning: "steer",
      overrideText: "/goal pause",
    });
    expect(fakeClient.pauseSessionGoal).toHaveBeenCalledWith("s3");
  });

  it("clears cached transcript pendingQuestion on answer, dismiss, and refreshQuestions", async () => {
    useStreamStore.getState().resetAll();
    useSessionStore.getState().reset();
    const q1 = {
      requestId: "q-req-1",
      sessionId: "sq1",
      toolCallId: "tc-1",
      questions: [
        {
          id: "q1",
          question: "Pick one?",
          options: [{ label: "A" }],
          multiSelect: false,
        },
      ],
    };
    useSessionStore.setState({
      activeSessionId: "sq1",
      pendingQuestions: [q1],
      transcriptsById: {
        sq1: {
          sessionId: "sq1",
          turns: [],
          usage: null,
          contextPercent: 0,
          queuedInputs: [],
          pendingQuestion: q1,
          loadedAt: 1000,
        },
      },
    });

    const listSpy = vi.fn(async () => []);
    const fakeClient = {
      answerQuestion: vi.fn(async () => ({ ok: true })),
      dismissQuestion: vi.fn(async () => ({ ok: true })),
      listQuestions: listSpy,
    } as unknown as HostClient;

    await useSessionStore.getState().answerQuestion(fakeClient, "q-req-1", [
      { questionId: "q1", selected: ["A"], skipped: false },
    ]);
    expect(useSessionStore.getState().pendingQuestions).toEqual([]);
    expect(useSessionStore.getState().transcriptsById["sq1"]?.pendingQuestion).toBeNull();

    const q2 = { ...q1, requestId: "q-req-2" };
    useSessionStore.setState({
      pendingQuestions: [q2],
      transcriptsById: {
        sq1: {
          ...useSessionStore.getState().transcriptsById["sq1"]!,
          pendingQuestion: q2,
        },
      },
    });
    await useSessionStore.getState().dismissQuestion(fakeClient, "q-req-2");
    expect(useSessionStore.getState().transcriptsById["sq1"]?.pendingQuestion).toBeNull();

    const q3 = { ...q1, requestId: "q-req-3" };
    useSessionStore.setState({
      pendingQuestions: [q3],
      transcriptsById: {
        sq1: {
          ...useSessionStore.getState().transcriptsById["sq1"]!,
          pendingQuestion: q3,
        },
      },
    });
    await useSessionStore.getState().refreshQuestions(fakeClient);
    expect(useSessionStore.getState().transcriptsById["sq1"]?.pendingQuestion).toBeNull();
  });
});

describe("sessionStore reliability", () => {
  afterEach(() => {
    vi.useRealTimers();
    useSessionStore.getState().reset();
    useStreamStore.getState().resetAll();
  });

  it("prevents concurrent double-send and preserves draft and quote on failure", async () => {
    useSessionStore.getState().reset();
    useStreamStore.getState().resetAll();
    useSessionStore.setState({
      activeSessionId: "s-send",
      summariesById: {
        "s-send": {
          id: "s-send",
          botId: "home",
          title: "Send Test",
          updatedAtMs: 1000,
          cwd: "/tmp",
          pinned: false,
          archived: false,
          memoryExcluded: false,
          busy: false,
        },
      },
      sessionIdsByBot: { home: ["s-send"] },
      composerTextBySession: { "s-send": "Keep my draft" },
      quotedTextBySession: { "s-send": "Important quote" },
    });

    let rejectFirst!: (err: Error) => void;
    const sendPrompt = vi
      .fn()
      .mockImplementationOnce(
        () =>
          new Promise<void>((_res, rej) => {
            rejectFirst = rej;
          }),
      )
      .mockResolvedValueOnce(undefined);
    const fakeClient = { sendPrompt } as unknown as HostClient;

    const p1 = useSessionStore.getState().sendMessage(fakeClient, {
      sessionId: "s-send",
      botId: "home",
      locale: "en",
      sendWhileRunning: "steer",
    });
    const p2 = useSessionStore.getState().sendMessage(fakeClient, {
      sessionId: "s-send",
      botId: "home",
      locale: "en",
      sendWhileRunning: "steer",
    });

    expect(await p2).toBe(false);
    expect(sendPrompt).toHaveBeenCalledTimes(1);

    rejectFirst(new Error("Network offline"));
    expect(await p1).toBe(false);
    expect(useSessionStore.getState().composerTextBySession["s-send"]).toBe("Keep my draft");
    expect(useSessionStore.getState().quotedTextBySession["s-send"]).toBe("Important quote");
    expect(useSessionStore.getState().actionError).toBe("Network offline");

    const ok = await useSessionStore.getState().sendMessage(fakeClient, {
      sessionId: "s-send",
      botId: "home",
      locale: "en",
      sendWhileRunning: "steer",
    });
    expect(ok).toBe(true);
    expect(useSessionStore.getState().composerTextBySession["s-send"]).toBe("");
    expect(useSessionStore.getState().quotedTextBySession["s-send"]).toBeNull();
  });

  it("supports 5s undo delete and rolls back on API failure", async () => {
    vi.useFakeTimers();
    useSessionStore.getState().reset();
    useSessionStore.setState({
      activeSessionId: "s-del-1",
      summariesById: {
        "s-del-1": {
          id: "s-del-1",
          botId: "home",
          title: "First",
          updatedAtMs: 2000,
          cwd: "/tmp",
          pinned: false,
          archived: false,
          memoryExcluded: false,
          busy: false,
        },
        "s-del-2": {
          id: "s-del-2",
          botId: "home",
          title: "Second",
          updatedAtMs: 1000,
          cwd: "/tmp",
          pinned: false,
          archived: false,
          memoryExcluded: false,
          busy: false,
        },
      },
      sessionIdsByBot: { home: ["s-del-1", "s-del-2"] },
    });

    const deleteSession = vi.fn().mockRejectedValueOnce(new Error("Host busy"));
    const fakeClient = { deleteSession } as unknown as HostClient;

    useSessionStore.getState().scheduleDeleteSession(fakeClient, "s-del-1");
    expect(useSessionStore.getState().summariesById["s-del-1"]).toBeUndefined();
    expect(useSessionStore.getState().activeSessionId).toBe("s-del-2");
    expect(useSessionStore.getState().pendingDeletes.map((d) => d.id)).toEqual(["s-del-1"]);

    useSessionStore.getState().undoDeleteSession("s-del-1");
    expect(useSessionStore.getState().summariesById["s-del-1"]?.title).toBe("First");
    expect(useSessionStore.getState().activeSessionId).toBe("s-del-1");
    expect(useSessionStore.getState().pendingDeletes).toEqual([]);
    await vi.advanceTimersByTimeAsync(6000);
    expect(deleteSession).not.toHaveBeenCalled();

    useSessionStore.getState().scheduleDeleteSession(fakeClient, "s-del-1");
    await vi.advanceTimersByTimeAsync(5001);
    expect(deleteSession).toHaveBeenCalledWith("s-del-1");
    await vi.waitFor(() => {
      expect(useSessionStore.getState().summariesById["s-del-1"]).toBeDefined();
    });
    expect(useSessionStore.getState().actionError).toBe("Host busy");
  });

  it("preserves existing bot sessions on partial refreshSessionLists failure", async () => {
    useSessionStore.getState().reset();
    useSessionStore.setState({
      activeSessionId: "s-a",
      summariesById: {
        "s-a": {
          id: "s-a",
          botId: "bot-a",
          title: "Keep Me",
          updatedAtMs: 500,
          cwd: "/tmp/a",
          pinned: false,
          archived: false,
          memoryExcluded: false,
          busy: false,
        },
      },
      sessionIdsByBot: { "bot-a": ["s-a"], "bot-b": [] },
    });

    const bots = [
      { id: "bot-a", name: "Bot A", cwd: "/tmp/a", permissionMode: "workspace_auto", isHome: true },
      { id: "bot-b", name: "Bot B", cwd: "/tmp/b", permissionMode: "workspace_auto", isHome: false },
    ] as HostBotDto[];

    const fakeClient = {
      listSessions: vi.fn(async (botId: string) => {
        if (botId === "bot-a") throw new Error("Bot A unreachable");
        return [
          {
            id: "s-b",
            title: "Updated B",
            updatedAt: 900,
            cwd: "/tmp/b",
            pinned: false,
            archived: false,
            memoryExcluded: false,
            busy: false,
          },
        ];
      }),
    } as unknown as HostClient;

    await useSessionStore.getState().refreshSessionLists(fakeClient, bots);
    expect(useSessionStore.getState().summariesById["s-a"]?.title).toBe("Keep Me");
    expect(useSessionStore.getState().sessionIdsByBot["bot-a"]).toEqual(["s-a"]);
    expect(useSessionStore.getState().summariesById["s-b"]?.title).toBe("Updated B");
    expect(useSessionStore.getState().sessionIdsByBot["bot-b"]).toEqual(["s-b"]);
  });

  it("loads paginated sessions, prepends earlier messages without duplicates, and preserves depth on reload", async () => {
    useSessionStore.getState().reset();

    const makeMsg = (id: number, role: "user" | "assistant") => ({
      id,
      role,
      text: `${role}-${id}`,
      streaming: false,
      status: "done",
      startedAt: 1000 + id,
      runId: `r-${id}`,
      steps: [{ kind: "text", id: id * 10, text: `${role}-${id}` }],
    });

    const getSession = vi.fn(async (_sid: string, opts?: { limit?: number; before?: number }) => {
      if (opts?.before === 50) {
        return {
          sessionId: "s-page",
          busy: false,
          messages: [makeMsg(10, "user"), makeMsg(20, "assistant"), makeMsg(30, "user")],
          totalMessages: 45,
          hasMore: true,
          nextBefore: 10,
          userTurnOffset: 5,
          queuedInputs: [],
        };
      }
      return {
        sessionId: "s-page",
        busy: false,
        messages: [makeMsg(30, "user"), makeMsg(40, "assistant"), makeMsg(50, "user"), makeMsg(60, "assistant")],
        totalMessages: 45,
        hasMore: true,
        nextBefore: 50,
        userTurnOffset: 21,
        queuedInputs: [],
      };
    });

    const fakeClient = { getSession } as unknown as HostClient;

    await useSessionStore.getState().loadSession(fakeClient, "s-page", "zh-CN");
    expect(getSession).toHaveBeenCalledWith("s-page", { limit: 40 });
    let tr = useSessionStore.getState().transcriptsById["s-page"];
    expect(tr?.hasMore).toBe(true);
    expect(tr?.nextBefore).toBe(50);
    expect(tr?.userTurnOffset).toBe(21);
    expect(tr?.turns.map((t) => t.rawText)).toEqual(["user-30", "assistant-40", "user-50", "assistant-60"]);

    const added = await useSessionStore.getState().loadEarlierMessages(fakeClient, "s-page", "zh-CN");
    expect(getSession).toHaveBeenCalledWith("s-page", { limit: 40, before: 50 });
    expect(added).toBe(2); // user-30 already existed and must be deduplicated
    tr = useSessionStore.getState().transcriptsById["s-page"];
    expect(tr?.turns.map((t) => t.rawText)).toEqual([
      "user-10",
      "assistant-20",
      "user-30",
      "assistant-40",
      "user-50",
      "assistant-60",
    ]);
    expect(tr?.userTurnOffset).toBe(5);
    expect(tr?.nextBefore).toBe(10);
  });

  it("clears deleted draftBotId and activeSessionId when refreshSessionLists removes a bot", async () => {
    useStreamStore.getState().resetAll();
    useSessionStore.getState().reset();
    const homeBot = { id: "home", name: "Home", cwd: "/tmp/home", isHome: true } as unknown as HostBotDto;
    const deletedBot = { id: "bot-2", name: "Bot 2", cwd: "/tmp/b2", isHome: false } as unknown as HostBotDto;

    // 1. Draft mode on a bot that was deleted remotely -> falls back to remaining bot
    useSessionStore.setState({
      activeSessionId: "",
      draftBotId: deletedBot.id,
      summariesById: {},
      sessionIdsByBot: {},
    });
    const fakeClientEmpty = {
      listSessions: vi.fn(async () => []),
    } as unknown as HostClient;
    await useSessionStore.getState().refreshSessionLists(fakeClientEmpty, [homeBot]);
    expect(useSessionStore.getState().draftBotId).toBe("home");
    expect(useSessionStore.getState().activeSessionId).toBe("");

    // 2. Active session belonging to a deleted bot -> clears activeSessionId to draft on remaining bot when no sessions exist
    useSessionStore.setState({
      activeSessionId: "s-deleted",
      draftBotId: null,
      summariesById: {
        "s-deleted": {
          id: "s-deleted",
          botId: deletedBot.id,
          title: "Gone",
          updatedAtMs: 1000,
          cwd: "/tmp/b2",
          pinned: false,
          archived: false,
          memoryExcluded: false,
          busy: false,
        },
      },
      sessionIdsByBot: { [deletedBot.id]: ["s-deleted"] },
    });
    await useSessionStore.getState().refreshSessionLists(fakeClientEmpty, [homeBot]);
    expect(useSessionStore.getState().activeSessionId).toBe("");
    expect(useSessionStore.getState().draftBotId).toBe("home");

    // 3. Active session removed while another bot has a session -> switches to remaining session
    useSessionStore.setState({
      activeSessionId: "s-deleted",
      draftBotId: null,
      summariesById: {
        "s-deleted": {
          id: "s-deleted",
          botId: deletedBot.id,
          title: "Gone",
          updatedAtMs: 1000,
          cwd: "/tmp/b2",
          pinned: false,
          archived: false,
          memoryExcluded: false,
          busy: false,
        },
      },
      sessionIdsByBot: { [deletedBot.id]: ["s-deleted"] },
    });
    const fakeClientWithHome = {
      listSessions: vi.fn(async (botId: string) =>
        botId === "home"
          ? [{ id: "s-home", title: "Home Chat", updatedAt: 2000, cwd: "/tmp/home", pinned: false, archived: false, memoryExcluded: false, busy: false }]
          : [],
      ),
    } as unknown as HostClient;
    await useSessionStore.getState().refreshSessionLists(fakeClientWithHome, [homeBot]);
    expect(useSessionStore.getState().activeSessionId).toBe("s-home");
    expect(useSessionStore.getState().draftBotId).toBeNull();
  });

  it("preserves pendingQuestions/Approvals on network error and does not clear streaming on failed abortSession", async () => {
    useStreamStore.getState().resetAll();
    useSessionStore.getState().reset();
    useStreamStore.getState().beginRun("s-keep", "run-1");
    useSessionStore.setState({
      activeSessionId: "s-keep",
      summariesById: {
        "s-keep": {
          id: "s-keep",
          botId: "home",
          title: "Active",
          updatedAtMs: 1000,
          cwd: "/tmp/home",
          pinned: false,
          archived: false,
          memoryExcluded: false,
          busy: true,
        },
      },
      transcriptsById: {
        "s-keep": {
          sessionId: "s-keep",
          turns: [],
          usage: null,
          contextPercent: 0,
          queuedInputs: [],
          pendingQuestion: {
            requestId: "q-keep",
            sessionId: "s-keep",
            toolCallId: "tc-1",
            questions: [],
          },
          loadedAt: 1000,
        },
      },
      pendingQuestions: [
        {
          requestId: "q-keep",
          sessionId: "s-keep",
          toolCallId: "tc-1",
          questions: [],
        },
      ],
      pendingApprovals: [
        {
          id: "a-keep",
          sessionId: "s-keep",
          toolCallId: "tc-2",
          toolName: "bash",
          riskLevel: "destructive",
          reason: "command_execution",
          detail: "rm -rf /tmp/x",
          createdAt: 1000,
        },
      ],
    });

    const failingClient = {
      listQuestions: vi.fn(async () => {
        throw new Error("timeout");
      }),
      listApprovals: vi.fn(async () => {
        throw new Error("timeout");
      }),
      abortSession: vi.fn(async () => {
        throw new Error("abort failed");
      }),
    } as unknown as HostClient;

    await useSessionStore.getState().refreshQuestions(failingClient);
    await useSessionStore.getState().refreshApprovals(failingClient);
    expect(useSessionStore.getState().pendingQuestions).toHaveLength(1);
    expect(useSessionStore.getState().transcriptsById["s-keep"]?.pendingQuestion?.requestId).toBe("q-keep");
    expect(useSessionStore.getState().pendingApprovals).toHaveLength(1);

    await useSessionStore.getState().stopSession(failingClient, "s-keep");
    expect(useSessionStore.getState().actionError).toBe("abort failed");
    expect(useStreamStore.getState().activeBySession["s-keep"]?.streaming).toBe(true);
    expect(useSessionStore.getState().summariesById["s-keep"]?.busy).toBe(true);
  });

  it("preserves recently created active session when refreshSessionLists lags", async () => {
    useSessionStore.getState().reset();
    const homeBot = { id: "home", name: "Home", cwd: "/tmp/home", isHome: true } as unknown as HostBotDto;
    const client = {
      createSession: vi.fn(async () => ({ sessionId: "s-new-lag", filePath: "", cwd: "/tmp/home" })),
      getSession: vi.fn(async () => ({ sessionId: "s-new-lag", busy: false, messages: [], queuedInputs: [] })),
      listSessions: vi.fn(async () => []),
    } as unknown as HostClient;

    const id = await useSessionStore.getState().createSession(client, "home", "zh-CN");
    expect(id).toBe("s-new-lag");
    await useSessionStore.getState().refreshSessionLists(client, [homeBot]);
    expect(useSessionStore.getState().activeSessionId).toBe("s-new-lag");
    expect(useSessionStore.getState().summariesById["s-new-lag"]).toBeDefined();
  });

  it("keeps first optimistic user bubble visible when loadSession races with draft sendMessage", async () => {
    useStreamStore.getState().resetAll();
    useSessionStore.getState().reset();
    useSessionStore.getState().startDraftSession("home");
    useSessionStore.getState().setDraftModel("home", "openai/gpt-5", "medium");

    let resolvePrompt!: () => void;
    const promptPending = new Promise<void>((r) => {
      resolvePrompt = r;
    });
    const client = {
      createSession: vi.fn(async () => ({ sessionId: "s-first", filePath: "", cwd: "/tmp/home" })),
      setSessionModel: vi.fn(async () => ({ ok: true })),
      getSession: vi.fn(async () => ({
        sessionId: "s-first",
        title: "First hello",
        cwd: "/tmp/home",
        busy: true,
        messages: [],
        queuedInputs: [],
      })),
      sendPrompt: vi.fn(async () => {
        await promptPending;
      }),
    } as unknown as HostClient;

    const sendPromise = useSessionStore.getState().sendMessage(client, {
      sessionId: "",
      botId: "home",
      locale: "zh-CN",
      sendWhileRunning: "steer",
      overrideText: "First hello",
    });

    // Wait for createSession + setSessionModel + optimistic turn append
    await new Promise((r) => setTimeout(r, 10));
    expect(useSessionStore.getState().transcriptsById["s-first"]?.turns).toHaveLength(1);
    expect(useSessionStore.getState().transcriptsById["s-first"]?.turns[0]?.rawText).toBe("First hello");
    // createSession/updateSessionModel should not have fired premature getSession loads
    expect(client.getSession).not.toHaveBeenCalled();

    // Even if a concurrent SSE event (e.g. session_updated) triggers loadSession returning messages: [],
    // the optimistic user bubble must remain visible until persisted!
    await useSessionStore.getState().loadSession(client, "s-first", "zh-CN");
    expect(useSessionStore.getState().transcriptsById["s-first"]?.turns).toHaveLength(1);
    expect(useSessionStore.getState().transcriptsById["s-first"]?.turns[0]?.rawText).toBe("First hello");

    resolvePrompt();
    await sendPromise;

    // Once persisted on server and run finishes, reconcile replaces optimistic turn with zero duplicates
    (client.getSession as ReturnType<typeof vi.fn>).mockResolvedValueOnce({
      sessionId: "s-first",
      title: "First hello",
      cwd: "/tmp/home",
      busy: false,
      messages: [
        makeUserMessage(1, "run-1", "First hello"),
        makeAssistantMessage(2, "run-1", "Hi!"),
      ],
      queuedInputs: [],
    });
    await useSessionStore.getState().loadSession(client, "s-first", "zh-CN", "run-1");
    expect(useSessionStore.getState().transcriptsById["s-first"]?.turns).toHaveLength(2);
    expect(useSessionStore.getState().transcriptsById["s-first"]?.turns[0]?.id).toBe("m-1-run-1");
  });

  it("clears stale streaming spinner when loadSession reports session is no longer busy", async () => {
    useStreamStore.getState().resetAll();
    useSessionStore.getState().reset();
    useStreamStore.getState().beginRun("s-stuck", "r-old");
    useStreamStore.getState().enqueueTextDelta("s-stuck", "r-old", "partial before drop");
    useStreamStore.getState().flushPending();
    expect(useStreamStore.getState().activeBySession["s-stuck"]?.streaming).toBe(true);

    const client = {
      getSession: vi.fn(async () => ({
        sessionId: "s-stuck",
        busy: false,
        messages: [
          makeUserMessage(1, "r-old", "hi"),
          makeAssistantMessage(2, "r-old", "final persisted answer"),
        ],
        queuedInputs: [],
      })),
    } as unknown as HostClient;

    await useSessionStore.getState().loadSession(client, "s-stuck", "zh-CN");
    expect(useStreamStore.getState().activeBySession["s-stuck"]).toBeUndefined();
    const turns = useSessionStore.getState().transcriptsById["s-stuck"]?.turns ?? [];
    expect(turns.map((t) => t.rawText)).toEqual(["hi", "final persisted answer"]);
  });

  it("hydrates live stream snapshot on page reload while session is still busy", async () => {
    useStreamStore.getState().resetAll();
    useSessionStore.getState().reset();

    const client = {
      getSession: vi.fn(async () => ({
        sessionId: "s-live",
        busy: true,
        messages: [makeUserMessage(1, "r-live", "build project")],
        queuedInputs: [],
        activeRunSnapshot: {
          runId: "r-live",
          startedAt: 5000,
          text: "Running build...",
          reasoning: "Checking scripts",
          activityKind: "tool",
          activityToolName: "bash",
          tools: [
            {
              callId: "c1",
              name: "bash",
              status: "running",
              startedAt: 5100,
              arguments: { command: "pnpm build" },
            },
          ],
        },
      })),
    } as unknown as HostClient;

    await useSessionStore.getState().loadSession(client, "s-live", "zh-CN");
    const live = useStreamStore.getState().activeBySession["s-live"];
    expect(live).toBeDefined();
    expect(live?.runId).toBe("r-live");
    expect(live?.streaming).toBe(true);
    const textBlock = live?.blocks.find((b) => b.kind === "text");
    expect(textBlock && textBlock.kind === "text" ? textBlock.text : "").toBe("Running build...");
    const actBlock = live?.blocks.find((b) => b.kind === "activity");
    expect(actBlock && actBlock.kind === "activity" ? actBlock.steps.some((s) => s.kind === "tool" && s.tool.name === "bash") : false).toBe(true);
  });

  it("stores interruptedRun from session detail and clears it on dismiss", async () => {
    useStreamStore.getState().resetAll();
    useSessionStore.getState().reset();

    const client = {
      getSession: vi.fn(async () => ({
        sessionId: "s-int",
        busy: false,
        messages: [makeUserMessage(1, "r-crashed", "deploy")],
        queuedInputs: [],
        interruptedRun: {
          runId: "r-crashed",
          sessionId: "s-int",
          startedAt: 1000,
          promptPreview: "deploy",
          lastPhase: "tool",
          lastToolName: "bash",
          interruptedAt: 2000,
        },
        interruptedApprovals: [],
      })),
      dismissInterruptedRun: vi.fn(async () => ({ ok: true })),
    } as unknown as HostClient;

    await useSessionStore.getState().loadSession(client, "s-int", "zh-CN");
    expect(useSessionStore.getState().transcriptsById["s-int"]?.interruptedRun?.lastToolName).toBe("bash");

    await useSessionStore.getState().dismissInterruptedRun(client, "s-int");
    expect(client.dismissInterruptedRun).toHaveBeenCalledWith("s-int");
    expect(useSessionStore.getState().transcriptsById["s-int"]?.interruptedRun).toBeNull();
  });

  it("shows mid-turn steer bubble immediately, restores draft on withdraw, and admits seamlessly", async () => {
    useStreamStore.getState().resetAll();
    useSessionStore.getState().reset();
    useStreamStore.getState().beginRun("s-steer", "run-1");
    useSessionStore.setState({
      activeSessionId: "s-steer",
      summariesById: {
        "s-steer": {
          id: "s-steer",
          botId: "home",
          title: "Steer Test",
          updatedAtMs: 1000,
          cwd: "/tmp",
          pinned: false,
          archived: false,
          memoryExcluded: false,
          busy: true,
        },
      },
      transcriptsById: {
        "s-steer": {
          sessionId: "s-steer",
          turns: [],
          usage: null,
          contextPercent: 0,
          queuedInputs: [],
          pendingQuestion: null,
          loadedAt: 1000,
        },
      },
      composerTextBySession: { "s-steer": "Switch to dark theme" },
    });

    const client = {
      sendPrompt: vi.fn(async () => undefined),
      removeQueuedInput: vi.fn(async () => []),
    } as unknown as HostClient;

    const ok = await useSessionStore.getState().sendMessage(client, {
      sessionId: "s-steer",
      botId: "home",
      locale: "zh-CN",
      sendWhileRunning: "steer",
    });
    expect(ok).toBe(true);
    expect(useSessionStore.getState().transcriptsById["s-steer"]?.queuedInputs).toEqual([
      { kind: "steer", text: "Switch to dark theme" },
    ]);
    expect(useSessionStore.getState().composerTextBySession["s-steer"]).toBe("");

    await useSessionStore.getState().removeQueuedInput(client, "s-steer", "steer", "Switch to dark theme");
    expect(useSessionStore.getState().transcriptsById["s-steer"]?.queuedInputs).toEqual([]);
    expect(useSessionStore.getState().composerTextBySession["s-steer"]).toBe("Switch to dark theme");

    useSessionStore.getState().setQueueForSession("s-steer", [{ kind: "steer", text: "Use light border" }]);
    useSessionStore.getState().admitOptimisticUserInput("s-steer", "Use light border", "zh-CN");
    const tr = useSessionStore.getState().transcriptsById["s-steer"];
    expect(tr?.queuedInputs).toEqual([]);
    expect(tr?.turns.at(-1)?.role).toBe("user");
    expect(tr?.turns.at(-1)?.rawText).toBe("Use light border");
  });
});

