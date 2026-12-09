# Khan Kiddo v2

> 把你和 ChatGPT 的**英语口语对话**，变成一份可量化、可复盘、能持续追踪进步的学习闭环。

线上体验：[khankiddo.top](https://khankiddo.top) ｜ 浏览器扩展：[Chrome Web Store](https://chromewebstore.google.com/detail/khan-kiddo/clgpfpccbjceihdjcpacihfmgenhaggj) · [Edge 扩展商店](https://microsoftedge.microsoft.com/addons/detail/khan-kiddo/pmbinepmifhmejifegcdmnjcdojpmoao)

和 ChatGPT 练完口语后，只需要粘贴对话字幕或通过浏览器扩展一键导入，Khan Kiddo 会逐句诊断语法与表达问题、针对中文卡壳句给出地道英文说法、按确定性规则给出自然度得分，并把错句、表达卡与薄弱点沉淀为可检索、可复练的个人学习系统。

<img width="1536" alt="khan-kiddo-product-infographic-fog-desk-v5-landscape-locked" src="./pictures/homepage2.png" />

---

## 学习闭环一览

```mermaid
flowchart LR
    A[ChatGPT 口语对话] --> B[浏览器扩展一键导入 / 粘贴字幕]
    B --> C[多维诊断报告与逐句改写]
    C --> D[成长卡沉淀]
    C --> E[薄弱点记忆归并]
    E --> F[今日复练推荐 & Prompt]
    F -->|回到 ChatGPT 开练| A
    C -->|再次导入分析| G[自动回检掌握度变化]
```

---

## 核心特性

### 1. 多维口语诊断与确定性评分

- **中英双轨诊断**：自动识别对话角色与语种——英文句逐句排查语法与地道表达问题并给出流式改写建议；中文卡壳句区分「不会这个词」与「不会这句话」，补全地道表达。
- **客观可复现的评分**：大模型只负责发现问题和给出建议，综合得分与「表达自然 / 语法准确 / 文本流畅 / 词汇表达」四维评分由本地确定性规则计算，不随大模型波动，方便长期横向对比进步。
- **多模型可选**：支持在分析前切换不同大模型进行诊断（同时支持未登录访客直接体验）。


![分析诊断报告](./pictures/detail.png)

---

### 2. 薄弱点记忆与「今日复练」闭环

单次纠正很容易转头就忘，Khan Kiddo 会跨对话持续追踪你的真实短板：

- **自动归并沉淀**：每次分析结束后，系统会自动将反复出现的语法/表达问题归并为个人「薄弱点记忆」，记录命中频次与掌握进度。
- **每日推荐 & 防泄题 Prompt**：每天根据遗忘曲线与近期频率推荐最值得练的薄弱点，一键生成可直接发给 ChatGPT 的英语陪练 Prompt，引导你在真实对话中自然练到目标表达而不提前泄题。
- **自动回检**：在 ChatGPT 练完并再次导入分析后，系统自动回检本次对话是否命中并正确使用了目标薄弱点，动态更新掌握状态。

---

### 3. 成长卡与间隔复习

- **自动铸卡 + 手动收藏**：每次诊断会自动将高价值的地道表达与高频坏习惯铸造为「成长卡」（也支持在报告页一键收藏任意句子建议）。
- **轻量闪卡复习**：在「成长卡复习」页按「今日到期」或「随机 5 张」翻面巩固，根据掌握程度评分，自动安排下一次复习时间。


![分析诊断报告](./pictures/card.png)

---

### 4. 复盘中心与个人错句 AI 助手

- **学习数据全景**：在「复盘中心」一页查看累计练习句数、近 7 天变化趋势、活跃热力图、高频优化类型分布与薄弱点进度。
- **个人错句 AI 复盘助手**：内置结合数据库统计与历史错句向量检索的流式 AI 助手，你可以直接用自然语言提问（例如「我最近最常犯的时态错误是什么」「帮我总结最近几周的介词问题」），获得基于真实练习记录的复盘回答。

![分析诊断报告](./pictures/review.png)

---

### 5. 浏览器扩展无缝衔接 ChatGPT

提供官方 Chrome / Edge 扩展，把采集对话与回看报告连成一线：

- **账号授权与一键分析**：通过安全配对页连接 Khan Kiddo 账号后，可在 ChatGPT 对话页直接读取历史对话并一键发起后台异步分析，任务完成后直达诊断报告。
- **公开分享页零凭证导入**：在 ChatGPT 公开分享页点击浮动按钮或弹窗粘贴链接，即可自动抓取 Voice 转写字幕并填入分析页，无需扩展持有任何凭证。

<img src="./pictures/extension.png" width="300" alt="分析诊断报告">

---

## 主要页面一览

| 页面 | 路径 | 说明 | 需登录 |
| --- | --- | --- | --- |
| 首页 | `/` | 产品介绍；登录后展示近期练习概览与核心指标 | – |
| **对话分析** | `/conversation/analyze` | 粘贴或扩展导入字幕、选择模型、SSE 实时流式预览 | 访客可体验 |
| **分析报告** | `/conversation/analyses/:id` | 综合得分、四维评分、错误分布、中文表达卡片与逐句改写 | 是 |
| 历史记录 | `/conversation/analyses` | 关键词搜索、分页浏览、得分概览与删除 | 是 |
| **复盘中心** | `/review` | 学习趋势、高频错误分布、热力图、薄弱点管理与 AI 复盘助手 | 是 |
| **成长卡复习** | `/review/cards` | 今日到期 / 随机抽卡翻面巩固与间隔评分 | 是 |
| 扩展授权 | `/extension/connect` | 浏览器扩展账号连接与凭证授权页 | 是 |
| 留言反馈 | `/feedback` | 产品体验建议与问题反馈 | – |

---

## 技术栈

**Java 21 + Spring Boot 3.5 + LangChain4j + MyBatis-Plus + MySQL 8 + Qdrant** ｜ **Vue 3 + Vite + TypeScript + Element Plus** ｜ **Chrome MV3 扩展**

---

## 开发、部署与相关文档

本地搭建、环境变量说明、架构细节、质量评测与一键部署脚本使用方式已拆分为独立文档：

- [DEVELOPMENT.md](DEVELOPMENT.md) — 本地开发、环境配置、架构概要、测试评测与部署指南
- [extension/README.md](extension/README.md) — 浏览器扩展构建与使用说明
- [.env.example](.env.example) — 全量环境变量模板（含详细注释）
- [AGENTS.md](AGENTS.md) — AI 编码助手的项目约定
