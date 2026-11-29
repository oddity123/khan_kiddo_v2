Ran inspect swarm plugin files
Ran query user analysis cohort summary from MySQL
Ran export all other users' analyses and items from MySQL · Exited with code 1
Ran export all other users' analyses and items from MySQL
Ran check built-in demo sample text in repo
Ran inspect all 17 other users' analyses, previews, and Top 3
Analyzed output.txt:L1-247
Ran compare user 58 vs 7 real control users and demo baselines
Analyzed output.txt:L60-310

我排查了排除测试账号 **`1 (admin)`、`2 (kehan)`** 之后的全部 **18 个用户**（共 20 个有分析记录的用户，剔除 1、2 后剩 18 个），先做了严格的样本清洗，再把**其他真实口语用户**与 **User 58**、以及**内置示例/书面测试**做了三组横向对照。

---

## 一、全库样本盘点与筛选（排除 `user_id = 1, 2`）

| 分组 | 用户（`user_id`） | 有效场次 / 错误数 | 说明 |
|---|---|---:|---|
| **样本本人** | `58 (liukehan)` | 11 场 / 345 错 | 真实连续语音对话（`qwen3.8-max` ×9 + `doubao-seed` ×2） |
| **对照组 A：其他真实口语用户（核心对照）** | `15 (jerrick)` · `30 (shell)` · `28 (aaaaaa)` · `29 (Eee)` · `36 (Nani)` · `39 (zhlsdac)` · `18 (a2499908981)` | **7 人 · 9 场 / 249 错** | 均为真实语音转写/口语独白，覆盖医疗角色扮演、雅思口语、ChatGPT 闲聊、学术讨论，横跨 4 种模型（`doubao-seed-1-8`、`qwen3.8-max`、`glm-5.2`、`deepseek-v4-flash-0731`） |
| **对照组 B：干净书面/内置示例基线** | `13 (soho55)` · `54 (周嘉璐)` · `56 (a123456)` · `62 (grokbot_ux_1012)` · `53 (WS01)` | 5 场 / 61 错 | 前 3 人直接跑了前端内置示例（`"Yesterday I go to the park..."`），`62` 为 UX 测试脚本，`53` 为人工造错的书面 A/B 对照 |
| **剔除的无效/极短样本** | `7 (free)` · `9 (Lexie)` · `26 (Annine)` · `33` · `55` | 8 场 / 6 错 | 1 句话试水（`"I want to be rich"`、`"hi,how are you"`）、正式英文邮件（0错）、1 次失败、以及 `Annine` 5 次单句/教材段落粘贴 |

> 客观说明：除 `58` 外，全库目前有持续多场数据的真实用户确实不多（最多的是 `jerrick` 2 场 81 错、`shell` 2 场 92 错），但合并 7 位不同英语水平、不同话题、不同模型的真实口语用户共 **9 场 / 249 条错误**，已经足够验证到底是“个人样本偏差”还是“系统性机制问题”。

---

## 二、三组核心指标横向对照

| 指标 | User 58<br>（11 场 / 345 错） | **对照组 A：7 名真实口语用户**<br>（9 场 / 249 错） | 对照组 B：干净书面/示例<br>（5 场 / 61 错） | 对照结论 |
|---|---:|---:|---:|---|
| **非语法通道（词汇 + 流利度）占 Top 1 比例** | **81.8%** (9/11) | **44.4%** (4/9) | **0.0%** (0/5) | **证实是系统性问题**：只要进入真实语音对话，非语法通道就抢占近半数以上 Top 1 |
| **非语法通道占 Top 3 全部席位比例** | **51.5%** (17/33) | **54.2%** (13/24) | **23.1%** (3/13) | **高度一致**：对照组 A 的非语法霸榜比例（54.2%）甚至略高于 User 58 |
| **全局最高频前 2 个 `pointId`** | `LEXICAL_GAP` (66)<br>`FLUENCY_REDUNDANCY` (55) | `FLUENCY_REDUNDANCY` (37)<br>`LEXICAL_GAP` (34) | `PAST_SIMPLE_DONE` (17)<br>`LEXICAL_GAP` (8) | 真实语音下，全员最高频前二都变成了**口头重复**和**词汇缺口** |
| **`FAM_ARTICLE`（冠词）进 Top 3 次数** | 25 次命中 → **0/11** | 21 次命中 → **1/9** | 4 次命中 → 0/5 | **全员一致被压死**：对照组 A 仅在几乎无断句的书面化独白 `Eee` 进过 1 次 |
| **`COLLOCATION + PREP_FIXED` 被 `rare` 隐藏占比** | **11.9%** (41/345) | **20.1%** (50/249) | **1.6%** (1/61) | **新发现**：对其他真实用户而言，被一刀切隐藏的搭配/介词错误占比高达 1/5 |
| **综合分 `performanceScore` 区间（均值）** | `88 ~ 93`（90.5） | `84 ~ 92`（88.8） | `89 ~ 94`（91.8） | **全员通胀**：27 句错 79 处的对话仍给 84 分 |

---

## 三、对照组 A（7 名真实用户 · 9 场）逐场表现

| 用户 / 场次 / 模型 | 句 / 错 / 分 | 实际 Top 3 | 被挤出 Top 3 的真实高发错 | 复盘判断 |
|---|---|---|---|---|
| `15 jerrick` · `#42` · doubao-1.8 | 18 / 31 / 88 | 1. 句式结构(11)<br>2. 词汇缺口(9)<br>3. 主谓一致(2) | `PREP_FIXED`(2)、`FLUENCY_REDUNDANCY`(3) | ⚠️ **Top 1 含 10 条 `STRUCTURE_OTHER` 兜底润色**；Top 2 混了 ASR 错（`feet → feedback`、`trauma → child`） |
| `15 jerrick` · `#44` · **glm-5.2** | 22 / 50 / 85 | 1. **口头重复(10)**<br>2. **句子中断(5)**<br>3. 句式结构(5) | **`FAM_ARTICLE`(6)**、`COLLOCATION`(10)、`PREP_FIXED`(3) | ❌ **复现双流利度双杀 Top 1+2**：挤掉了 6 条冠词和 13 条搭配/介词错；中断里混了单个词 `Follow-up.` |
| `30 shell` · `#145` · qwen3.8 | 17 / 13 / 92 | 1. **词汇缺口(2)**<br>（无 Top 2/3） | **`COLLOCATION`(6)**、`PREP_FIXED`(1) | ❌ **54% 的错误被 `rare` 隐藏**，Top 3 只剩 1 张勉强凑满 2 条的词汇卡（`be like`、`the whole day`） |
| `30 shell` · `#149` · **deepseek-v4** | 27 / 79 / 84 | 1. 时态(9)<br>2. **句子中断(6)**<br>3. 句式结构(7) | **`FAM_AGREEMENT`(5 FATAL)**、**`FAM_WORD_FORM`(8)**、`COLLOCATION`(10)、`PREP_FIXED`(7) | ❌ **权重失衡教科书案例**：6 条中断（含 `We are going to`、`missed the local food. forever` ASR 截断）靠 `2.30/条` = 13.80 分，硬压过 **5 条 FATAL 主谓一致(13.35)** 和 **8 条词性错(13.25)**；同时标出 10 条纯口语重复（`taste taste`、`local local local`、`grow grow`） |
| `28 aaaaaa` · `#48` · doubao-1.8 | 17 / 22 / 92 | 1. **词汇缺口(5)**<br>2. **句子中断(3)**<br>3. 句式结构(4) / 主谓一致(2) | **`FAM_ARTICLE`(4)**、`FLUENCY_REDUNDANCY`(4) | ❌ **ASR 听错主导 Top 1**：5 条词汇里 3 条是 ASR 乱码（`Firit Book`、`lau-lau-thes`、`my → mimic`），联手 3 条中断挤掉 4 条冠词错 |
| `29 Eee` · `#49` · doubao-1.8 | 5 / 17 / 87 | 1. 冠词(5)<br>2. 词汇缺口(4)<br>3. 动词句型(2) | `FLUENCY_REDUNDANCY`(3) | ✅ **较准**：偏雅思独白、几乎无 ASR 断句，冠词顺利拿到 Top 1 |
| `36 Nani` · `#50` · doubao-1.8 | 6 / 18 / 88 | 1. 单复数(3)<br>2. **口头重复(3)**<br>3. 词汇缺口(2) | `PREP_FIXED`(3)、`FAM_STRUCTURE`(2) | ⚠️ Top 1 准；Top 2/3 把 `me, myself`、`fail tired`（ASR 听错 feel）抬上榜 |
| `39 zhlsdac` · `#52` · doubao-1.8 | 9 / 10 / 91 | 1. **句子中断(2)**<br>2. **词汇缺口(2)** | `COLLOCATION`(2)、`PREP_FIXED`(1) | ❌ **0 语法卡**：中断把单字 `"From"` 算 1 次，词汇把 ASR 听错的 `little of Legends`（英雄联盟）算 1 次 |
| `18 a2499908981` · `#41` · doubao-1.8 | 7 / 9 / 92 | 1. 词形(2)<br>2. 句式结构(2)<br>3. 口头重复(2) | `COLLOCATION`(1) | ⚠️ 样本偏短，结构 2 条均为 `STRUCTURE_OTHER` |

---

## 四、加入对照组后的 4 个关键修正与新发现

把对照组 A、B 和 User 58 放在一起看，原本单样本里拿不准的结论现在全部落锤，并且多暴露出 **2 个之前没看到的问题**：

1. **彻底证实：这不是 User 58 的个人说话风格问题，而是「干净示例调参 → 真实语音崩盘」的结构性断层**
    - 对照组 B（内置示例 + 书面造错）里，非语法通道 **0% 占 Top 1**，Top 3 非常准；
    - 一旦换成真实语音（无论是 User 58 还是其他 7 位完全不同的用户），`LEXICAL` + `FLUENCY_*` 在两边都稳定吃掉 **51.5% ~ 54.2%** 的 Top 3 席位，且冠词（`FAM_ARTICLE`）在两组里总共 **46 次命中只进了 1 次 Top 3**。
2. **修正先前判断：口语卡顿霸榜不是 `doubao-seed` 单个模型的锅，而是跨模型共性**
    - 在对照组 A 里，`glm-5.2`（`jerrick #44`）和 `deepseek-v4-flash-0731`（`shell #149`）同样大量标记 `taste taste`、`local local local`、`I just I just`、`usually is usually` 这种口语重复，同样触发 `FLUENCY_REDUNDANCY` + `FLUENCY_INCOMPLETE` 霸榜。
    - 根因在系统侧：**Stage 1 没清干净口语卡顿 + Stage 2 字典把 `FLUENCY_REDUNDANCY` 留给模型当口袋 + [HabitCardScorer.java](file:///Users/oddity/workspace/khan_kiddo_v2/backend/src/main/java/com/khankiddo/learning/knowledge/HabitCardScorer.java#L130-L141) 给 `FLUENCY_*` 过高单条分（2.30）且没有名额上限**。
3. **新发现 1：`STRUCTURE_OTHER` 在其他用户里成了新的“兜底刷分桶”**
    - User 58 里 `STRUCTURE_OTHER` 仅 2 条，但在对照组 A 里高达 **23 条**（占整个 `FAM_STRUCTURE` 的 **62%**，尤其在 `jerrick #42` 一场就打了 10 条 `STRUCTURE_OTHER`，其中多条只是书面语改口语化的整句润色）。
    - 目前 [point-dictionary-v1.json](file:///Users/oddity/workspace/khan_kiddo_v2/backend/src/main/resources/knowledge/point-dictionary-v1.json#L596-L607) 给 `STRUCTURE_OTHER` 的单条分是 `1.30`，与真正具体可教的细叶子（如 `ARTICLE_FIRST_MENTION` 1.30）同分，建议对所有 `*_OTHER` 兜底叶子在 `HabitCardScorer` 中额外打折（例如 `× 0.6`），防止兜底项靠堆量挤掉明确语法规则。
4. **新发现 2：`COLLOCATION` 一刀切设为 `rare` 对中高阶用户负面影响显著**
    - 在 User 58 中 `COLLOCATION + PREP_FIXED` 占 11.9%，但在其他真实用户中占 **20.1%**（`shell #145` 更是占到 54%，直接导致 Top 3 几乎空掉；`jerrick #44` 和 `shell #149` 各有 10 条 `COLLOCATION` 被完全隐藏）。
    - 相比把 10 个毫无关联的 ASR 错词塞进 `LEXICAL_GAP` 霸榜，`COLLOCATION`（中式直译搭配）反而更符合中高阶口语用户的真实痛点。建议重新评估策略：**要么保留 `PREP_FIXED` 为 `rare` 但放开 `COLLOCATION`（给适中权重），要么在“高命中搭配且规则卡不足 3 张”时允许 `COLLOCATION` 补位**。

---

## 五、收敛后的调整优先级（基于 8 名真实用户 · 20 场 · 594 条错误）

基于这 20 场真实口语数据，调整方向已经非常笃定，不再依赖单人手感：

1. **P0 — 校准 `HabitCardScorer`（立竿见影，全模型通用）**：
    - `FLUENCY_*` 单场最多占 **1 个席位**，且下调 `FLUENCY_INCOMPLETE` / `FLUENCY_OTHER` 单条权重（例如从 `2.30` 降到 `~1.1~1.3`），避免 2~6 条中断压过 5 条 `FATAL` 主谓一致或 6 条冠词。
    - `LEXICAL_GAP` 降权或改为**仅兜底/不占 Top 1**（与 [application.yml](file:///Users/oddity/workspace/khan_kiddo_v2/backend/src/main/resources/application.yml#L91-L104) 中 `weakness-memory` 已落地的防霸榜思路对齐）。
    - 同一句内同一 `habitKey` **按句去重计分**（修正“同句连环卡顿双倍刷分”与文案“命中 X 句”不一致）。
    - 对 `*_OTHER` 兜底叶子做轻量衰减（治 `jerrick #42` 10 条 `STRUCTURE_OTHER` 刷 Top 1）；同时评估放开高命中 `COLLOCATION` 补位。
2. **P1 — 加固 `GrammarAnalysisSanitizer`（零 LLM 成本拦截脏数据）**：
    - 拦截无 `→` 或含“无需修改/用法正确”的伪错误；
    - 拦截确定性的词/短语直接重复（如 `taste taste`、`local local local`、`and and`、`I just I just`）和过短孤立碎片（如 `B S`、`From`、`Follow-up.`）的 `FLUENCY_*` 误报。
3. **P2 — 收紧 Stage 2 Prompt 边界 & 校准 `performanceScore` 区分度**：
    - Prompt 明确 `FLUENCY_REDUNDANCY` 仅抓语义叠词（`repeat again`）、禁抓口语卡顿；`FLUENCY_INCOMPLETE` 禁抓 ASR 断句/单词；
    - 单独审视 [performance-scoring.yml](file:///Users/oddity/workspace/khan_kiddo_v2/backend/src/main/resources/scoring/performance-scoring.yml)，拉开“27 句 79 错（当前 84 分）”与“17 句 13 错（当前 92 分）”的分数区分度。

如果你认可这组对照结论，下一步我可以用这 **8 名真实用户的 20 场数据（594 条真实错误）** 离线跑一版 `HabitCardScorer` + `Sanitizer` 新旧参数回放对照表，让你一眼看到调整前后每一场 Top 3 的变化，确认满意后再改代码。需要现在跑这版回放对比吗？