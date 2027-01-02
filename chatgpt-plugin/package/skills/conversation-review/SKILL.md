---
name: conversation-review
description: Submit English speaking conversations to Khan Kiddo for asynchronous diagnosis, poll until complete, and present structured Chinese review reports or browse past analysis history.
---

# Khan Kiddo 对话复盘与诊断技能

当用户希望**分析刚才/当前这段英语口语对话**、**查看某次 Khan Kiddo 诊断报告**，或**回顾最近的口语分析记录**时，按以下步骤使用 `khankiddo` MCP 工具。

## 一、提交当前口语对话并获取报告

1. **原样提取对话（严禁预先修改错误）**：
   - 从当前会话上下文中按顺序提取完整的英语口语对话（如用户粘贴了字幕或转写文本，则原样使用粘贴文本）。
   - 使用明确的说话人标签格式化：
     ```text
     User: <用户原话，保留所有语法错误、卡壳和中文夹杂>

     Assistant: <助手回复>
     ```
   - **必须保留用户的原始表达**，包括语法错误、用词不当、未完成句和中文表达缺口；切勿在提交前替用户润色或纠错，否则 Khan Kiddo 无法准确诊断。
   - 若对话过短或不清楚要分析哪一段，先向用户确认。

2. **提交异步分析任务**：
   - 调用 `submit_conversation_analysis`，传入：
     - `conversationContent`: 完整原样对话文本。
     - `sourceConversationId`（可选）：如有稳定会话标识可传入，便于幂等去重。
     - `modelId`（可选）：仅在用户指定模型时传入。
   - 若返回 `status: "SUCCEEDED"` 且已包含 `analysisId`，说明命中幂等结果，直接调用 `get_analysis_report` 获取详情。

3. **轮询任务状态**：
   - 否则记录返回的 `taskId` 与 `pollIntervalMs`，调用 `get_analysis_task_status`（`includeReportSummary: true`）轮询，直到 `status` 变为 `SUCCEEDED` 或 `FAILED`。
   - 每次轮询之间遵循 `pollIntervalMs` 节奏，避免高频刷接口；若长时间仍为 `QUEUED` 或 `RUNNING`，向用户汇报当前状态和 `taskId`，稍后再查。
   - 若返回 `FAILED`，如实告知 `errorMessage`，不要编造分析结果。

4. **用结构化中文呈现复盘报告**：
   依据 `reportSummary`（或 `get_analysis_report` 返回内容）输出清晰易读的复盘：
   - **评分概览**：综合得分（`performanceScore`）+ 四维得分（表达自然 `naturalness`、语法准确 `accuracy`、文本流畅 `fluency`、词汇表达 `lexical`）、统计句数/问题数、主要挑战类别（`mainCategory`）与整体总结（`levelSummary`）。
   - **本场行动卡（Top 1–3）**：按 `rank` 顺序展示 `headlineZh` / `titleZh`、`diagnosisZh` 或 `whyZh`、`actionHintZh` 及代表性原句改写例句。
   - **中文卡壳表达补全**：如有 `chineseExpressions`，列出中文线索（`front`）→ 地道英文表达（`back`）及原因（`reason`）。
   - **关键逐句改写**：挑出最有价值的 `sentenceFeedback`，对比 `originalSentence` → `suggestion` 并简述 `errors` 要点。
   - **报告直达链接**：文末附上可点击的 `reportUrl`，方便用户回到 Khan Kiddo 网页查看完整报告、收藏成长卡或触发薄弱点记忆追踪。

## 二、回顾历史分析报告

- 当用户询问“最近几次分析”“历史分数变化”或按关键词查找某场对话时：
  1. 调用 `list_recent_analyses`（可按需传入 `limit` 与 `keyword`）。
  2. 汇总日期、综合得分、四维分数（如有）、摘要预览及 `reportUrl`。
- 当用户要细看某条记录时，调用 `get_analysis_report` 传入对应 `analysisId`，再按第一部分第 4 步结构化展示。

## 三、拉取长期微习惯记忆并开启针对性练习

- 当用户询问“我有哪些长期薄弱点 / 微习惯”“接下来该重点练什么”，或想带着个人历史弱点开练时：
  1. 调用 `get_weakness_memories`（默认返回 `ACTIVE` / `NEW` 及 `recommendedFocus`）。
  2. 用简明中文列出微习惯短名（`title`）、开口自检口诀（`triggerCue`）、代表错例对比（`canonicalBad` → `canonicalGood`）、命中次数与掌握度，并结合 `recommendedFocus` 直接开启一轮简短口语对练。

## 注意事项

- 遇到未授权或登录失效提示时，引导用户重新连接 Khan Kiddo 账号。
- 所有得分与诊断均以 MCP 返回数据为准，不要自行捏造分数或错误项。
