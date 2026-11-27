KAMI QQ Bot 部署包（Java 17 或更高版本）

1. 在解压后的 config.yml 中填写 appId、clientSecret 和 openaiApiKey。
   也支持 QQ_APP_ID、QQ_CLIENT_SECRET、OPENAI_API_KEY 环境变量，环境变量优先。
   本包只含空白配置，不复制开发机已有的 config.yml，也不包含实际密钥。
2. 目标机器安装 Java 17+。包内已包含程序依赖、字体和图片资源，不需要 Maven。
3. Linux/macOS：执行 sh start.command（或双击 start.command，可附加外部配置文件路径，如 sh start.command /path/to/config.yml）。
   Windows：执行 start.bat（可附加外部配置文件路径，如 start.bat D:\path\to\config.yml）。
   通用命令：java -Djava.awt.headless=true -Xmx512m -jar kami-qqbot.jar config.yml
4. 保持进程运行；关闭终端会停止机器人，服务器请用自己的服务管理器运行启动脚本。

网络与权限
- 能访问 QQ 机器人接口、网关、QQ 图片 CDN 和 api.openai.com。
- SynthID 模块显式使用 NO_PROXY，图片下载和 OpenAI 请求不使用 JVM 的代理选择器。
  这不改变系统 VPN/TUN；不固定 API IP，不修改系统 DNS。
- QQ AppID/AppSecret 在 QQ 机器人开放平台的开发管理中获取，需开通群聊/私聊权限，
  并按正式/沙箱场景配置测试群及成员。仅处理平台实际投递的图片附件消息；
  普通群消息能否收到取决于机器人权限，不能保证不 @ 机器人也能收到。
- OpenAI API Key 在 https://platform.openai.com/api-keys 创建。
  必须拥有 Content Provenance API 访问权限；401 检查密钥，404 检查组织权限，429 表示限流。
  较高额度或访问申请：https://openai.com/form/content-provenance-api/
- TTDM、GitHub 与 B 站查询功能使用公开接口，不需要额外 API Key（GitHub 可选填 githubToken 提升速率限额）。

图片行为
- 收到 PNG/JPEG/WebP/GIF 图片附件后，下载图片并发送至 OpenAI 的
  POST https://api.openai.com/v1/content_provenance_checks。
- 仅 results 中 type=synthid 且 outcome=detected 时回复：检测到SynthID水印⚠️
- C2PA 命中不会触发。阴性、不支持的格式、接口失败均不向聊天发送提醒；错误只写日志。
- 同条消息多张图逐个检测，发现阳性后停止并只回复一次；同进程内缓存最近 1024 条消息去重。
- 异步单工作线程、32 条等待队列、3 分钟任务有效期；超时、队列满等情况会跳过并记日志。
- 单张图片上限 50 MiB。限制下载至 HTTPS QQ CDN，不把 API 密钥发送给图片 CDN。
- OpenAI 只检测其支持的来源信号，不保证检测出所有 AI 图片；平台压缩也可能影响检测。
- 没有配置 OpenAI Key 时，图片检测关闭，其他功能继续使用。

开发验证：运行 mvn -B test 可执行 JUnit 单元测试；mvn -B clean verify 后也可运行
java --class-path target/kami-qqbot.jar deployment/verify/SynthIdSmoke.java
进行无网络的结果分类与密钥输入保护检查；此检查不需要 API Key。

保留功能：报时、logo、官网、帮助、TTDM/ATT 战绩和排行榜、B 站视频/番剧与主页解析、GitHub 仓库昼夜卡片渲染。
“直接观看”按钮打开 B 站官方嵌入式外链播放器（External Player，自动带 autoplay=1）。
