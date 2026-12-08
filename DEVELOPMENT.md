# Khan Kiddo v2 开发与部署指南

本文档面向本地开发、调试、测试评测与生产部署。产品功能介绍见 [README.md](README.md)。

---

## 技术栈与目录结构

- **后端**：Java 21 + Spring Boot 3.5 + LangChain4j + MyBatis-Plus + MySQL 8 + Qdrant
- **前端**：Vue 3 + Vite + TypeScript + Element Plus
- **浏览器扩展**：Chrome MV3 + Vite + TypeScript

```text
khan_kiddo_v2/
├── backend/       # Spring Boot 后端（含 pom.xml、SQL DDL、评测集）
├── frontend/      # Vue 3 前端（Vite dev 代理 /api/* 到 :8080）
├── extension/     # Chrome / Edge 浏览器扩展
├── services/      # 可选辅助服务（如 edge-tts）
├── docs/          # 设计归档与文档资源
├── mvn.sh         # 根级 Maven 包装脚本（锁定 Temurin JDK 21）
├── package.sh     # 前后端一键打包脚本
├── deploy.sh      # 宝塔一键部署脚本
└── .env.example   # 全量环境变量模板（含详细注释）
```

---

## 快速开始

### 前置条件

- **JDK 21**（Temurin，macOS 下 `./mvn.sh` 默认指向 `/Library/Java/JavaVirtualMachines/temurin-21.jdk/Contents/Home`）
- **MySQL 8**
- **Node.js 18+**
- **豆包 API Key**（[火山方舟](https://console.volcengine.com/ark)）

### 1. 初始化数据库

```bash
mysql -u root -p < backend/src/main/resources/sql/DDL.sql
```

DDL 全部使用 `IF NOT EXISTS`，支持幂等重跑。

### 2. 配置环境变量

```bash
cp .env.example .env    # 填写 DB_PASSWORD、DOUBAO_API_KEY、JWT_SECRET 等
```

> **Spring Boot 不会自动读取 `.env`**，启动前需手动加载（注意：若 `.env` 含未加引号的 `&` 字符如 JDBC URL，直接 `source` 在 zsh 下可能报错，建议为含 `&` 的值加上引号，或通过 IDE / 脚本注入环境）：
>
> ```bash
> set -a && source .env && set +a
> ```

### 3. 启动后端（`:8080`）

```bash
./mvn.sh -q compile          # 包装脚本锁定 Java 21 并自动指向 backend/pom.xml
./mvn.sh spring-boot:run
```

验证健康检查：`curl http://localhost:8080/api/health`

`dev` profile 会自动创建默认管理员账号 `admin` / `admin123`（`test` / `prod` 下禁用）。

### 4. 启动前端（`:5173`）

```bash
cd frontend && npm install && npm run dev
```

Vite dev 已将 `/api/*` 代理到 `http://localhost:8080`（见 `frontend/vite.config.ts`）。

### 5. 浏览器扩展（可选）

```bash
cd extension && npm install
npm run build -- --mode development   # 指向 localhost，弹窗可改站点地址
# 或生产构建：npm run build
```

Chrome → 扩展程序 → 开发者模式 → **加载已解压的扩展程序** → 选择 `extension/dist`。完整说明见 [extension/README.md](extension/README.md)。

---

## 必读约定

| 约定 | 原因 |
| --- | --- |
| **macOS 下用 `./mvn.sh`，不要直接 `mvn`** | 包装脚本锁定 Java 21 并自动指向 `backend/pom.xml`；Linux 无 Temurin 路径时可用系统 `mvn -f backend/pom.xml` |
| **`pom.xml` 在 `backend/`，根目录没有 `pom.xml`** | 前后端分离结构，根目录仅提供包装脚本 |
| **启动前确保环境变量已导入** | Spring Boot 不直接解析 `.env` 文件 |
| **`DOUBAO_API_KEY` 是核心硬需求** | Stage 1 对话分离与 LangChain4j 默认 Bean 共用豆包 Key/模型；缺 Key 时模型列表为空且分析会失败 |
| **RAG 需要 `enabled=true` + `QWEN_API_KEY` + `QDRANT_HOST`** | 见 `OnGrammarErrorRagCondition`；未满足时整条向量链路不装配，分析落库不受影响，但错句不写入 Qdrant |
| **Qdrant 使用 gRPC 端口 `6334`** | `6333` 为 REST / Dashboard 端口 |
| **不要设置 `LOGGING_LEVEL=INFO`** | 与 Spring Boot 3 配置绑定冲突会导致启动失败，请使用 `LOGGING_LEVEL_ROOT` |
| **Nginx 反代必须配置 `proxy_buffering off`** | 否则 SSE 流式分析无实时输出，直至超时 |
| **`prod` profile 无敏感默认值兜底** | `ProductionEnvironmentValidator` 强校验 `DB_URL`、`DB_PASSWORD`、`JWT_SECRET`（≥32 字符）、`DOUBAO_API_KEY` |

---

## 架构与实现概要

### 多阶段 LLM 分析流水线（SSE 流式）

对话分析入口由 `conversation/ConversationAnalysisPipeline.java` 编排，按阶段拆分职责：

```mermaid
flowchart LR
    A[原始字幕] --> B["Stage 1 对话分离<br/>Doubao（默认 Bean 同模型）"]
    B --> C{语种路由}
    C -->|中文句| D["Stage 1.5 中文表达建议<br/>词汇缺口 / 整句改写"]
    C -->|英文句| E["Stage 2 语法分析<br/>用户可选模型 · 分批并发"]
    D --> F["Stage 3 教育总结<br/>Markdown 诊断报告"]
    E --> F
    F --> G["本地确定性算分"]
    G --> H["MySQL 持久化 + 成长卡/薄弱点沉淀 + Qdrant 索引"]
```

| 阶段 | 职责 | 模型 | 设计要点 |
| --- | --- | --- | --- |
| Stage 1 | 原始字幕 → 结构化 `user` / `assistant` 消息 | 与 `langchain4j.open-ai.chat-model` 同模型 | 只做结构化不改写原句；`json_schema` + `strict` 保证可解析 |
| Stage 1.5 | 中文句英文表达建议与候选合并 | 用户所选模型 | 区分词汇缺口与整句表达；支持 ASR 短停顿下标合并 |
| Stage 2 | 英文句语法与表达错误检测 | 用户所选模型 | 超过阈值（默认 15 句）自动分批并发处理 |
| Stage 3 | 中文 Markdown 诊断报告 | 用户所选模型 | 文本总结由 LLM 生成，**分数由本地规则计算** |

Stage 2/3 可选模型在 `backend/src/main/resources/application.yml` 的 `app.llm.models` 中配置（当前包含 `doubao-seed`、`deepseek-v4.1-flash-1017`、`qwen3.8-max`）。

### 确定性本地算分

综合得分与四维分项（表达自然 40%、语法准确 25%、文本流畅 20%、词汇表达 15%）由 `WeightedNaturalnessPerformanceScorer` 基于 `backend/src/main/resources/scoring/performance-scoring.yml` 计算。大模型仅负责识别问题和产出建议，数值评分完全确定、可复现、可审计。

### 个人错句 RAG 与薄弱点记忆闭环

- **错句 RAG**：错句异步向量化写入 Qdrant（通义 `text-embedding-v3`，1024 维），按 `userId` 隔离；在复盘中心提供基于个人错句的 Agentic RAG 问答（结合 MySQL 统计工具与向量语义检索，未启用 Qdrant 时自动降级）。
- **薄弱点记忆与复练闭环**：分析完成后自动归并个人薄弱点记忆（`app.weakness-memory`），每日生成推荐练习与复练 Prompt，后续分析导回时自动触发回检与掌握度更新。

### 可选扩展组件

- **ERRANT 操作批注**：配置 `ERRANT_ENABLED=true` 与 `ERRANT_BASE_URL` 后，在 Stage 2 sanitize 后软依赖调用 `POST /v1/annotate`，落库 R/M/U 编辑批注供前端高亮展示；服务不可用时分析流程不受影响。
- **TTS 辅助服务**：位于 `services/edge-tts/`，用于语音朗读相关可选扩展。

---

## 测试与质量评测

### 常规测试与构建

```bash
./mvn.sh -q test                    # 使用 H2 内存库（test profile），不调用真实 LLM
cd frontend && npm run build        # vue-tsc 类型检查 + Vite 生产构建
```

### LLM 质量评测（需显式开关）

核心统计指标（`DriftStatistics` / `GoldenStatistics`）随常规 `./mvn.sh -q test` 执行。真实调用大模型的评测 harness 需手动传参解锁，避免误消耗额度：

- **免标注分析漂移评测**（`ConversationDriftHarness`，见 [drift README](backend/src/test/resources/eval/drift/README.md)）：

```bash
cd backend
export $(grep -E '^[A-Za-z_][A-Za-z0-9_]*=' ../.env | grep -v '&' | xargs)
./mvn.sh -q test -Dspring.profiles.active=test \
    -Ddrift=true -Ddrift.runs=5 -Dtest=ConversationDriftHarness
```

- **Stage 2 黄金集准确性评测**（`ConversationGoldenHarness`，见 [golden README](backend/src/test/resources/eval/golden/README.md)）：

```bash
cd backend
export $(grep -E '^[A-Za-z_][A-Za-z0-9_]*=' ../.env | grep -v '&' | xargs)
./mvn.sh -q test -Dspring.profiles.active=test \
    -Dgolden=true -Dtest=ConversationGoldenHarness
```

---

## 打包与部署

项目提供一键打包与宝塔部署脚本：

### 本地打包

```bash
./package.sh                  # 并行构建 frontend/dist.zip 与 backend/target/khankiddo-v2-*.jar
./package.sh --with-tests     # 打包时执行后端测试
```

### 一键部署

```bash
cp deploy.env.example deploy.env   # 填写服务器 SSH、宝塔项目名与远程目录
./deploy.sh                        # 打包 → 上传产物 → 重启宝塔 Java 服务
```

支持 `--check-deps`、`--skip-build`、`--dry-run` 选项；服务器应用环境变量（DB / JWT / API Key 等）请在宝塔面板「Java 项目 → 环境变量」中配置。

---

## 相关文档

- [README.md](README.md) — 产品介绍与核心特性
- [extension/README.md](extension/README.md) — 浏览器扩展构建与使用
- [.env.example](.env.example) — 全量环境变量说明
- [AGENTS.md](AGENTS.md) — AI 编码助手的项目约定
