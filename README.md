# 满天星浏览器 (Gypsophila Browser)

一套从零开始写的安卓浏览器，渲染内核固定为满天星 GeckoView。它不复用青枫浏览器的界面、页面代码或资源，包名、主题、会话管理和交互都是新写的，专门按 Gecko 的能力设计。

- 包名：`com.luogen.gypsophila`
- 版本：`0.1.5`
- 仅 `arm64-v8a`
- 最低 Android 8.0（API 26）
- 应用名：满天星浏览器
- 与青枫浏览器、青枫·满天星、旧星轨测试包均可同时安装

## 内核

当前固定使用 `luogen-vip/runner-specs` 最新已发布的安卓 release AAR：

- Gecko：162.0.2
- 构建 run：`52209057313`

- Release：`gypsophila-android-v0.1-20261228-0559`
- 文件：`geckoview-release.aar`（arm64 优化版，不是 debug）
- 原始大小：138,369,124 bytes
- 原始 SHA-256：`611b62b2bd32170c83d22c06d79fff48e32756171ec7437257d866af484e1e62`
- 位置：`app/libs/geckoview-release.aar`
- APK 内 `libxul.so` SHA-256：`da510ed9a1eda84f7e723c3dd58b7254e1794fef35fb9df903e672f2dae54dc1`

官方 AAR 元数据要求 `compileSdk 37`；本工程用 `compileSdk 35`，只把 AAR 内 `aar-metadata.properties` 的 `minCompileSdk` 改为 35，`classes.jar` 与 JNI `.so` 未改动。成品 APK 内 `libxul.so` 已与原始 0559 AAR 比对，SHA-256 完全一致。

`gypsophila-pgo-20261227-1244` 是桌面 x86-64 PGO 引擎包，不是安卓 GeckoView AAR，不能直接塞进安卓浏览器；安卓端当前最新是 0559。等发布 PGO 版安卓 AAR 后，直接替换 `app/libs/geckoview-release.aar` 即可。

## 已接入

- 自定义深色「星轨」界面：墨绿底、薄荷色强调、星点点阵，不使用青枫的白色卡片布局。
- 多标签页：新建、切换、关闭，每个标签独立 `GeckoSession`。
- 网页新窗口：`target=_blank` / `window.open` 自动开新标签，不再卡在原页面。
- 地址栏：网址识别、百度/必应/Google/DuckDuckGo 搜索、自动补全协议。
- 导航：前进、后退、刷新、停止、进度条、页面标题、HTTPS 状态点。
- 首页：独立星轨首页、搜索框、常用站点快捷入口。
- 收藏：地址栏星标、书签列表、取消收藏。
- 历史：自动记录网页标题与地址，可打开、可清空。
- 下载：接管 `onExternalResponse`，系统 `DownloadManager` 下载；下载列表可打开或删除文件。
- 页内查找、分享链接、系统浏览器打开、电脑模式 UA。
- 权限：相机、麦克风、定位、通知走 Android 运行时授权，再回传 Gecko；网页权限请求由 `PermissionDelegate` 处理。
- 文件上传：`FilePrompt` 接系统文件选择器，支持单选/多选。
- 长按菜单：链接可新标签打开或复制，文字可复制。
- 视频全屏：`ContentDelegate.onFullScreen` 接管，隐藏上下栏与系统栏，可退出全屏。
- 设置：搜索引擎、JavaScript、电脑模式、深色网页配色、跟踪保护、HTTPS 优先、Cookie 策略、安全浏览、GPC、双击缩放、指纹保护、DoH 自动选择、自动字体缩放。
- 隐私标签：可新建无痕 `GeckoSession`，关闭标签即丢弃会话数据。
- 数据清理：清除缓存、Cookie、图片缓存与网站存储。
- 页面工具：打印/另存 PDF、整页截图、复制当前链接。
- 网页通知：网站通知权限通过后，真实投递到 Android 通知栏，点击可回传网页。
- 后台恢复：Activity 前后台切换时管理 `GeckoSession` 的 active/focused 状态，并在恢复时申请新 Surface，修复切回后假死、不能滑动、搜索空白。
- 新图标：应用图标和首页标识改为五瓣星花，不再使用旧的轨道图标。
- 内核 prefs：扩展签名、WebGPU、PaymentRequest、8 个内容进程、HTTP/3、RCWN、连接数、预连接、预测、缓存、自动播放等，在 runtime 启动前写入 YAML。
- 网页弹窗：`alert` 自动关闭并 Toast 提示，`confirm`/`prompt` 有兜底，避免网页卡死。

## 仍有限制

- 没有做密码保存/自动填充的完整 UI，`loginAutofillEnabled` 只打开了内核侧能力。
- 没有做扩展商店、用户脚本管理器、独立广告拦截规则订阅；当前只有 Gecko 跟踪保护。
- 没有做网页打包 APK、视频嗅探、后台播放控制。
- 扩展商店、翻译、AI 功能、完整密码自动填充、IP 保护、Web Push、画中画还没有接；这些需要额外模型、签名、服务端或交互界面，不能只靠一个开关假装完成。
- 没有做真正的账号同步。
- 当前环境没有连接安卓真机或 arm64 模拟器，构建与内核文件一致性已验证，但启动、首屏加载、权限弹窗、文件选择、全屏视频需要在真机上验收。

这些不是假实现，是后续版本逐项接入。

## 构建

内核 AAR 有 138 MB，超过 GitHub 单文件限制，因此不放进仓库；构建前先下载并校验：

```bash
bash scripts/fetch-kernel.sh
./gradlew assembleRelease
```

脚本会从 `gypsophila-android-v0.1-20261228-0559` Release 下载，校验官方 SHA-256，并只修改 AAR 元数据里的 `minCompileSdk=35`，不动 `classes.jar` 和 JNI `.so`。GitHub Actions 已自动执行这一步。

签名通过环境变量注入：`MTX_STORE_FILE`、`MTX_STORE_PASSWORD`、`MTX_KEY_ALIAS`、`MTX_KEY_PASSWORD`。GitHub Actions 见 `.github/workflows/build.yml`，推送 `v*` 标签会自动构建并发布 Release。

## 许可证

MIT，见 [LICENSE](LICENSE)。
