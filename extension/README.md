# Khan Kiddo 浏览器扩展（P0）

从 **ChatGPT 公开分享页**（含 Voice 字幕）一键导入对话到 v2「对话分析」页。

## 构建

本地调试（默认站点 `http://localhost:5173`，弹窗可改地址）：

```bash
cd extension
npm install
npm run build -- --mode development
# 或监听：npm run dev
```

正式发布（站点写死为 `https://khankiddo.top`，**不向用户暴露地址配置**）：

```bash
npm run build
# 等价于 --mode production
```

Chrome → 扩展程序 → 开发者模式 → **加载已解压的扩展程序** → 选择 `extension/dist`。

正式构建会自动收窄权限：仅保留固定生产站、ChatGPT 分享页、`storage`（隐私同意状态）和
`scripting`（向分析页传递导入内容）。localhost 与动态站点权限只会进入 development 构建。

## 使用

1. 打开任意 `https://chatgpt.com/share/...`，点击右下角 **导入到 Khan Kiddo**。
2. 首次使用时阅读数据说明并确认；也可以随时在 popup 取消同意。
3. 或在扩展 popup 粘贴分享链接 → **导入并打开**。
4. 分析页输入框自动填入字幕后，点「开始分析」。登录后可保存历史，未登录可使用访客额度。

弹窗以「当前对话」一键分析与「今日练习」为主入口：打开 ChatGPT 对话后点击「一键分析」（无需刷新页面），即可自动读取当前对话并提交分析、轮询打开报告；连接账号后也可在「今日练习」卡片将推荐练习填入当前输入框（不覆盖已有草稿）。请核对对话开头，读取结果不保证完整。

分享链接导入位于下方折叠入口；隐私政策与数据使用说明通过链接查看，导入前需勾选同意。开发版的站点地址可在该入口内的「开发设置」修改；正式版站点地址固定为生产站，并自动收窄 `host_permissions`（移除 `localhost` 与泛站点权限）。

## 账号连接与一键分析（P1）

1. 弹窗点击「连接账号」→ 打开站点 `/extension/connect?session=…`（未登录先登录）。
2. 在授权页点「允许」；扩展 background 轮询兑换，将 `kk_ext_*` 凭证存入 `chrome.storage.local`。
3. 打开 ChatGPT 历史对话 →「一键分析」；任务先落库再跑流水线，完成后打开报告页。
4. 「断开」会调用撤销接口并清除本地凭证。凭证不进入 ChatGPT 内容脚本。
5. 库表以 `backend/src/main/resources/sql/DDL.sql` 为准（`IF NOT EXISTS`，可幂等重跑）。

## 说明

- 拉取：`GET https://chatgpt.com/backend-api/share/{id}`（走用户本机网络）。
- Voice 字幕取自 `parts[].content_type === "audio_transcription"`。
- 本阶段不在扩展内跑分析 SSE；分享导入仍打开分析页填入文本。
- 生产域名通过 `extension/.env.production` 的 `VITE_KK_WEB_ORIGIN` 配置。
- 扩展隐私政策：`https://khankiddo.top/privacy/extension`。
