# Khan Kiddo ChatGPT Plugin

遵循 **Agent Plugins 1.0.0** 规范 + `extensions["com.openai"]` 扩展，打包远程 **Streamable HTTP MCP** 配置与口语复盘 Skill。

## 压缩包结构

```text
khan-kiddo-chatgpt-plugin.zip
├── plugin.json                              # 插件清单（封闭 Schema）
├── mcp.json                                 # 远程 Streamable HTTP MCP + OAuth 2.1 配置
├── assets/
│   └── logo.png                             # 插件图标
└── skills/
    └── conversation-review/
        └── SKILL.md                         # 对话提交分析与报告复盘工作流
```

## 构建 ZIP

默认指向生产域名 `https://khankiddo.top`：

```bash
./chatgpt-plugin/build.sh
# 产物：chatgpt-plugin/dist/khan-kiddo-chatgpt-plugin.zip
```

本地联调或临时域名（例如 ngrok / staging），不会修改仓库源文件：

```bash
./chatgpt-plugin/build.sh --base-url https://your-tunnel.example.com --output /tmp/kk-plugin-dev.zip
```

构建脚本会自动校验 `plugin.json` / `mcp.json` 的封闭 Schema 字段、所有 `./` 引用路径是否存在以及是否存在 `..` 路径穿越。

## 上传到 ChatGPT

1. 确保后端已部署并可公网 HTTPS 访问：
   - MCP 端点：`POST {base_url}/api/mcp`
   - OAuth 2.1 元数据：`GET {base_url}/api/mcp/.well-known/oauth-protected-resource`、`GET {base_url}/api/mcp/oauth/.well-known/oauth-authorization-server`
   - OAuth 授权与换票：`GET/POST {base_url}/api/mcp/oauth/authorize`、`POST {base_url}/api/mcp/oauth/token`
2. 环境变量（可选覆盖，见 `.env.example`）：
   - `MCP_ENABLED=true`
   - `MCP_PUBLIC_BASE_URL=https://khankiddo.top`
   - `MCP_OAUTH_CLIENT_ID=khankiddo-chatgpt-plugin`
3. 在 ChatGPT 插件管理入口上传 `khan-kiddo-chatgpt-plugin.zip`（**首次上传必须保留 `mcp.json`**）。
4. 首次调用工具时，ChatGPT 会跳转到 Khan Kiddo OAuth 登录授权页；输入账号密码授权后即可使用：
   - `submit_conversation_analysis`：原样提交英语口语对话（`sourceType=chatgpt_mcp`）
   - `get_analysis_task_status`：轮询异步任务状态，完成后自动带回紧凑 `reportSummary`
   - `get_analysis_report`：按 `analysisId` 获取诊断报告摘要
   - `list_recent_analyses`：查看最近分析记录与得分变化

> 现有 Nginx 若已将 `/api/*` 反代至 Spring Boot `:8080`，无需额外修改 Nginx 即可工作。若希望支持根路径发现，可同时把 `/.well-known/oauth-*` 反代至后端。

## 本地验证示例

```bash
# 未带 Token：应返回 401 且包含 WWW-Authenticate
curl -i -X POST http://localhost:8080/api/mcp \
  -H 'Content-Type: application/json' \
  -d '{"jsonrpc":"2.0","id":1,"method":"tools/list"}'

# 带 JWT 或 kk_ext_* Token：列出 4 个工具
curl -X POST http://localhost:8080/api/mcp \
  -H 'Authorization: Bearer <YOUR_TOKEN>' \
  -H 'Content-Type: application/json' \
  -d '{"jsonrpc":"2.0","id":1,"method":"tools/list"}'

# 可选：使用 MCP Inspector 可视化调试
npx @modelcontextprotocol/inspector
```
