# KAMI QQ Bot

基于 QQ 官方机器人 WebSocket 接口（群聊 `@` / 群消息与单聊 C2C）开发的 Java 机器人。

## 功能概览

- **泰坦陨落（TTDM / ATT）战绩与榜单**（对接 `ttdmApiBase`，默认 `https://ttdm.space`）
  - `查查 <玩家名>`：回复 Markdown 战绩总览（泰坦使用时长、近期表现、平均命均）
  - `ttdm <玩家名>` / `att <玩家名>`：Java2D 本地渲染最近一局 TDM / ATT 对局战绩卡 PNG
  - `<泰坦中文>排行榜`（军团 / 浪人 / 北极星 / 烈焰 / 强力 / 帝王 / 离子，支持繁体别名）：展示站点榜单图与跳转按钮
  <img width="522" height="864" alt="image" src="https://github.com/user-attachments/assets/69996f72-62e4-4c41-8006-fe1091698037" />

- **GitHub 仓库链接渲染**
  - 消息含 `https://github.com/<owner>/<repo>` 或 `https://github.com/<owner>`：本地渲染高分辨率仓库卡片 PNG（全卡片统一使用 `raw.ttf` 腾讯体 W7 与矢量图标），按北京时间自动切换白天白色（`06:00–17:59`）与夜间深色（`18:00–05:59`）主题
  - 若访问 `https://github.com/<owner>` 且其特殊个人仓库 `<owner>/<owner>` 不存在，卡片主体会展示特大灰色加粗提示「用户是个萌萌哒还没准备这个仓库呢」；顶部均预留手机看图安全留白区，正常仓库展示项目名、按高度自适应截断的副标题、加粗所有者名称、右侧堆积 Contributors 头像、Stars/Issues、最近 Commit 与 Actions 工作流状态，并在下方完整渲染 README（无高度截断限制，支持 `<picture>` 明暗双图、矢量 SVG、WebP/PNG/JPEG/GIF、右浮动图文混排与行内代码标签），适配归档、Fork、空仓库、关闭 Issues、大型仓库等特殊情况
  <img width="1760" height="1500" alt="8791e4c9407b08607ce5016666c32642" src="https://github.com/user-attachments/assets/12eb9597-be52-4215-a721-ae9f4206dd06" />
  > 为保证阅读 图片已截断

- **B 站链接解析**（见 [BilibiliRelated/README.md](src/main/java/com/kami/qqbot/BilibiliRelated/README.md)）
  - 消息含 `b23.tv/...`、`bilibili.com/video/BV...|av...` 或 `bilibili.com/bangumi/play/ep...|ss...`：解析视频/番剧封面、标题、UP/出品与统计，并附带“直接观看”按钮
  - 消息含 `https://space.bilibili.com/<UID>`：解析头像、昵称、粉丝数、投稿数与最新公开动态链接
  <img width="531" height="637" alt="image" src="https://github.com/user-attachments/assets/1cec730a-4b0c-47bc-b1cf-1f3712ce6c5e" />

- **QQ 图片 SynthID 水印检测**（可选，需配置 OpenAI Key）
  - 收到 PNG/JPEG/WebP/GIF 图片附件后异步下载并调用 OpenAI Content Provenance API（`POST /v1/content_provenance_checks`）
  - 仅在 `type=synthid` 且 `outcome=detected` 时回复 `检测到SynthID水印⚠️`；不会阻断同一条消息附带的文本指令
  <img width="615" height="509" alt="image" src="https://github.com/user-attachments/assets/cb4f35c3-5ba7-407f-ac08-13c14d7d2550" />

- **基础指令**
  - `报时`：回复北京时间（UTC+8）与 Unix 时间戳
  - `logo`：发送配置中的 `logoUrl` 图片
  - `官网`：常用站点导航卡片
  - `命令大全` / `命令` / `帮助` / `help`：查看功能列表
  <img width="614" height="225" alt="image" src="https://github.com/user-attachments/assets/242ff49c-bb99-4a80-b889-e232f2c25d19" />

## 环境要求

- 运行环境：**Java 17 或更高版本**
- 本地构建：Maven 3.8+、Python 3（打包脚本 `deployment/package.py`）

## 配置说明

配置文件模板见 [deployment/config.example.yml](deployment/config.example.yml)（或仓库根目录的 `config.yml` 模板）。支持以下环境变量覆盖配置文件中的同名密钥（环境变量优先）：

| 配置项 (`config.yml`) | 环境变量 | 必填 | 说明 |
| --- | --- | --- | --- |
| `appId` | `QQ_APP_ID` | 是 | QQ 机器人 AppID |
| `clientSecret` | `QQ_CLIENT_SECRET` | 是 | QQ 机器人 AppSecret |
| `openaiApiKey` | `OPENAI_API_KEY` | 否 | 用于图片 SynthID 检测；留空则关闭检测，其它功能不受影响 |
| `githubToken` | `GITHUB_TOKEN` | 否 | 可选 GitHub Token，将仓库接口速率限制从 60/h 提升至 5000/h |
| `sandbox` | — | 否 | 是否连接 QQ 沙箱环境（默认 `false`） |
| `logoUrl` | — | 否 | `logo` 指令发送的图片直链 |
| `ttdmApiBase` | — | 否 | TTDM 查询站点域名（默认 `https://ttdm.space`） |
| `assetDir` | — | 否 | 本地静态资源回退目录（默认 `public`，打包时已内置进 JAR） |
| `renderScale` | — | 否 | 卡片超采样倍率（默认 `2`） |

## 构建、测试与打包交付

```sh
# 编译、运行 JUnit 单元测试并生成 fat-jar（target/kami-qqbot.jar）
mvn -B clean verify

# 可选：运行无网络 SynthID 冒烟检查
java --class-path target/kami-qqbot.jar deployment/verify/SynthIdSmoke.java

# 生成干净的跨平台交付压缩包（dist/Kami-Official-deploy-<timestamp>.zip）
python3 deployment/package.py
```

交付包中包含 `kami-qqbot.jar`、空白 `config.yml` 模板、`start.command`、`start.bat`、`README.txt`、`BUILD-INFO.txt` 与 `SHA256SUMS.txt`（绝不打包开发机真实密钥）。

## 运行方式

解压交付包后，填写同目录下的 `config.yml`（或配置环境变量），再直接启动：

- macOS / Linux：双击 `start.command` 或执行 `sh start.command`（也可传入外部配置路径：`sh start.command /path/to/config.yml`）
- Windows：`start.bat`（也可传入外部配置路径：`start.bat D:\path\to\config.yml`）
- 通用命令：`java -Djava.awt.headless=true -Xmx512m -jar kami-qqbot.jar config.yml`

## GitHub Actions

- `.github/workflows/build.yml`：Push / PR 自动编译与运行测试，并上传 `kami-qqbot.jar` 产物。
- `.github/workflows/run.yml`：支持手动触发的单轮临时测试运行（已移除自动续期与 `WORKFLOW_PAT` 逻辑）。
