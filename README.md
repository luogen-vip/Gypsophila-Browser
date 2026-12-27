# 星轨浏览器 (XingGui Browser)

一套从零开始写的安卓浏览器，渲染内核固定为满天星 GeckoView。它不复用青枫浏览器的界面、页面代码或资源，包名、主题、会话管理和交互都是新写的，专门按 Gecko 的能力设计，避免在旧 WebView 代码上反复打补丁。

- 包名：`com.luogen.xinggui`
- 版本：`0.1.0`
- 仅 `arm64-v8a`
- 最低 Android 8.0（API 26）
- 应用名：星轨浏览器
- 与青枫浏览器、青枫·满天星可同时安装

## 内核

当前固定使用 `luogen-vip/runner-specs` 最新已发布的安卓 release AAR：

- Release：`gypsophila-android-v0.1-20261227-0902`
- 文件：`geckoview-release.aar`（arm64 优化版，不是 debug）
- 原始大小：88,609,535 bytes
- 原始 SHA-256：`88b19c6f08d6461b8a9447a3ed134dc8a808b222ce3903225b3229a62a16676e`
- 位置：`app/libs/geckoview-release.aar`

官方 AAR 元数据要求 `compileSdk 37`；本工程用 `compileSdk 35`，只把 AAR 内 `aar-metadata.properties` 的 `minCompileSdk` 改为 35，`classes.jar` 与 JNI `.so` 未改动。成品 APK 内 `libxul.so` 已与原始 0902 AAR 比对，SHA-256 完全一致。

> `runner-specs` 的 PGO 工作流目前产出的是引擎 tar 和 `pgo-profdata`，还没有发布 PGO 版 GeckoView AAR。等 PGO AAR 发布后，直接替换 `app/libs/geckoview-release.aar` 即可，无需改代码。

## 首版功能

- 自定义深色「星轨」界面：墨绿底、薄荷色强调、星点点阵，不使用青枫的白色卡片布局。
- 多标签页：新建、切换、关闭，每个标签独立 `GeckoSession`。
- 地址栏：网址识别、百度/必应/Google/DuckDuckGo 搜索、自动补全协议。
- 导航：前进、后退、刷新、停止、进度条、页面标题、HTTPS 状态点。
- 首页：独立星轨首页、搜索框、常用站点快捷入口。
- 操作面板：新标签、标签管理、分享链接、系统浏览器打开、电脑模式 UA、页内查找。
- 设置：搜索引擎、JavaScript 开关、电脑模式、深色网页配色。
- 下载：接管 `onExternalResponse`，通过系统 `DownloadManager` 下载并通知。
- 网页弹窗：`alert` 自动关闭并 Toast 提示，`confirm` 默认确认第一项，`prompt` 回填默认值，避免网页卡死。
- 内核 prefs：扩展签名、WebGPU、PaymentRequest、8 个内容进程、HTTP/3、RCWN、连接数、预连接、预测、缓存等，在 runtime 启动前写入 YAML。

## 首版明确没做

- 摄像头/麦克风/定位权限的交互式授权面板；首版先不弹自定义授权，网页权限请求按 Gecko 默认处理。
- 文件上传选择器、网页右键长按菜单、视频全屏按钮接管、PDF 导出、网页打包。
- 账号登录、书签、历史、广告拦截、用户脚本、扩展商店。

这些不是假实现，是这一版尚未接入；后续在 `BrowserTab` / `GeckoSessionAdapters` 上逐项加，不再回到系统 WebView。

## 构建

```bash
./gradlew assembleRelease
```

签名通过环境变量注入：`XG_STORE_FILE`、`XG_STORE_PASSWORD`、`XG_KEY_ALIAS`、`XG_KEY_PASSWORD`。GitHub Actions 见 `.github/workflows/build.yml`，推送 `v*` 标签会自动构建并发布 Release。

## 许可证

MIT，见 [LICENSE](LICENSE)。
