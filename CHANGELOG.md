# Changelog

## 2026-11-27

- 扩展 B 站链接解析（[BilibiliApi](src/main/java/com/kami/qqbot/BilibiliRelated/BilibiliApi.java)、[MessageHandler](src/main/java/com/kami/qqbot/MessageHandler.java)）：
  - 新增支持直接发送 B 站视频链接（`www.bilibili.com/video/BV...` / `av...`、`m.bilibili.com/...`、`bilibili.com/...`，保留 `?p=` 分 P 并忽略 `share_source`/`vd_source` 等分享追踪参数）。
  - 新增支持番剧 / 国创 / 剧集链接解析（包括 `https://b23.tv/ep...`、`b23.tv/ss...` 短链跳转以及直链 `/bangumi/play/ep...` / `ss...`），对接 `pgc/view/web/season` 与 `pgc/season/episode/web/info` 提取分集标题、横版封面、UP 信息（无 `up_info`/`related_up` 时按版权类型降级显示 `出品`）及互动统计；“直接观看”按钮统一打开 B 站外链播放器 `player.bilibili.com/player.html?episodeId=...&seasonId=...&autoplay=1`（支持即开直播）。
  - 将 `deployment/start.sh` 更名为 macOS 可双击启动的 `deployment/start.command`，并同步打包脚本、文档与单元测试。

## 2026-11-26

- 新增 GitHub 仓库链接卡片渲染（[GitHubRelated](src/main/java/com/kami/qqbot/GitHubRelated/GitHubCardRenderer.java)）：
  - 识别消息中的 `https://github.com/owner/repo` 及 `https://github.com/owner`（过滤 GitHub 保留路由、支持 `.git`/子路径），并更新 `命令大全` 列表；对用户主页链接自动查询特殊个人仓库 `owner/owner`，若该仓库尚未创建则渲染特大灰色加粗文案“用户是个萌萌哒还没准备这个仓库呢”。
  - 全卡片统一使用 `raw.ttf`（腾讯体 W7）与 Java2D 自绘矢量图标（无 Emoji 缺字风险）；按北京时间自动切换白天白色（`06:00–17:59`）与夜间深色（`18:00–05:59`）主题。
  - 顶部保留 84px（2x 下 168px）手机看图防遮挡留白（已去掉顶部渐变装饰条）；左侧副标题按可用高度动态截断；展示项目名、副标题、底部加粗所有者名称，右侧展示堆积 Contributors 头像、Stars/Issues、最近 Commit 与 Actions 状态；下方完整渲染仓库 README（取消高度限制，接入 JSVG 与 TwelveMonkeys WebP/GIF 首帧读取，支持相对资源、`prefers-color-scheme` 明暗切换 `<picture>`、右浮动 `<img align="right">`、Markdown 引用链接定义与徽章横排 `IMAGE_ROW`、嵌套加粗链接、GitHub Alert Callout 块 `[!NOTE]`/`[!TIP]` 等、有序列表编号、对齐段落与行内代码标签），并发拉取 20 MiB 内媒体资源（统一 `24s` 总预算，避免大图截断同页徽章），适配空仓库、Archived、Fork、Template、Profile README、关闭 Issues、大型仓库贡献者受限等特殊仓库；支持可选 `githubToken`/`GITHUB_TOKEN`。
- 收到 QQ 群聊/私聊图片附件后异步调用 OpenAI Content Provenance API，仅 SynthID detected 时回复“检测到SynthID水印⚠️”；C2PA、阴性和失败不触发提醒。
- 修复图文混合消息会跳过文本指令的问题，图片检测异步独立执行，不阻断同一条消息附带的指令。
- 添加有界检测队列、消息去重、任务有效期、请求超时、图片大小与 CDN 校验，以及显式 noProxy 网络客户端。
- 配置支持 `openaiApiKey`/`OPENAI_API_KEY`、`githubToken`/`GITHUB_TOKEN`，以及 `QQ_APP_ID`/`QQ_CLIENT_SECRET`；`start.sh`/`start.bat` 支持可选外部配置文件路径参数；更新 `deployment/package.py` 跨平台交付打包脚本。
- 移除 GitHub Actions 自动续期逻辑与 `WORKFLOW_PAT` 依赖，`run.yml` 改为单轮手动测试。
- 补齐 B 站请求防风控能力：更新现代浏览器请求头、通过公开 `/x/frontend/finger/spi` 缓存匿名 `buvid3`/`buvid4` 指纹 Cookie，并通过 `/x/web-interface/nav` 对视频详情与空间动态接口自动计算 WBI 签名（`w_rid`/`wts`）。
- 新增 JUnit 5 单元测试（26 条用例：`mvn -B -o clean verify` 与 `SynthIdSmoke.java` 离线检查通过）并补全 `README.md`；已联网实测 `https://github.com/superwfox` 昼夜卡片（SVG/WebP）及 `https://github.com/anthropics/claude-code` 卡片（shields.io 徽章、10.5 MiB `demo.gif` 首帧、Callout 与有序列表渲染）。
- 真实 OpenAI 密钥鉴权与图片检测、以及完整 QQ 机器人上线消息收发链路需在部署环境中配置密钥并实际启动后端到端确认。
