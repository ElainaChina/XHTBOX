import { describe, expect, it } from "vitest";
import { parseStructuredUserContent } from "../api/mappers";

describe("parseStructuredUserContent", () => {
  it("parses <browser_comments> with trailing user message", () => {
    const raw = `<browser_comments url="https://www.google.com/" title="Google">
Selection:
>[Element: div > a:nth-of-type(1)] 关于 Google
>Image: 0
Comment: "这个是啥"
</browser_comments>

帮我看一下这个链接`;

    const parsed = parseStructuredUserContent(raw);
    expect(parsed.browserComments).toEqual({
      url: "https://www.google.com/",
      title: "Google",
      items: [
        {
          selector: "div > a:nth-of-type(1)",
          text: "关于 Google",
          imageIndex: 0,
          comment: "这个是啥",
        },
      ],
    });
    expect(parsed.userText).toBe("帮我看一下这个链接");
  });

  it("parses legacy untagged Comments on page blocks", () => {
    const raw = `Comments on page: https://www.google.com/ (page title: "Google")

Selection:
>[Element: div > a:nth-of-type(1)] 关于 Google
>Image: 0

Comment: "这个是啥"`;

    const parsed = parseStructuredUserContent(raw);
    expect(parsed.browserComments?.title).toBe("Google");
    expect(parsed.browserComments?.items).toHaveLength(1);
    expect(parsed.browserComments?.items[0].comment).toBe("这个是啥");
    expect(parsed.userText).toBe("");
  });

  it("parses <goal_round> prompts", () => {
    const raw = `<goal_round>
Objective: 完成桌面端浏览器改版
Round: 2/10
Continue working toward the objective.
</goal_round>`;

    const parsed = parseStructuredUserContent(raw);
    expect(parsed.goalRound).toEqual({
      objective: "完成桌面端浏览器改版",
      round: "2/10",
    });
    expect(parsed.userText).toBe("");
  });

  it("parses [Reminder] timer prompts", () => {
    const raw = `[Reminder] 每日站会汇总
This is a reminder you set; it is due now.

汇总今天的代码提交和待办事项`;

    const parsed = parseStructuredUserContent(raw);
    expect(parsed.timerReminder).toEqual({
      title: "每日站会汇总",
      items: [{ prompt: "汇总今天的代码提交和待办事项" }],
    });
  });

  it("parses background job finished wakeup prompts", () => {
    const raw =
      "background job job-42 (pnpm test) finished [status: done exit=0]; read its output with job (action=output).";

    const parsed = parseStructuredUserContent(raw);
    expect(parsed.jobFinished).toEqual({
      jobId: "job-42",
      label: "pnpm test",
      status: "done exit=0",
    });
  });
});
