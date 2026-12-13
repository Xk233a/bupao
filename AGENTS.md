# AGENTS.md

「不跑」（RouteCore）：Android 路线模拟工具。百度地图绘制/记录路线 → 本地 JSON → 模拟引擎逐帧推进 → `ServiceGo` 前台服务注入 Android 测试定位 provider。

详细依据见 `docs/BLUEPRINT.md`；两者冲突时以当前源码为准。本文件只放每次动手前必须知道的规则与导航，其余细节一律指向蓝图。

## 1. 通用约束

1.说中文

2.代码、模块需适当解耦

3.适当、善用commit

4.不要一声不吭的开发，需适当向用户报告开发进度。

## 2. 架构红线

- **坐标双轨制**：`RoutePoint` 同时保存 BD-09 与 WGS；地图显示用 BD-09，定位注入只用 WGS，地图回调须经 `MapUtils.bd2wgs` 补齐 WGS。不得引入单坐标假设。
- **算法层零 Android 依赖**：`RouteSimulationEngine`、`RouteTransitionPath`、`RouteEditUtils`、`mystery/domain`（如 `CheckpointTextParser`、`MysteryAutoSwitchStateMachine` 等）、`backup/domain`（`BackupEnvelope`、`BackupEnvelopeCodec`、`BackupService` 等）是纯 Java 算法，禁止引入 `android.*` 类型；注意兼容 Android `org.json` 与 JVM `org.json` 差异。纯 Java 算法与正则禁止使用 Android ICU 不支持的 `(?U)`，并须兼容 `minSdk 28`（避免无 desugaring 的 API 30+ 集合方法如 `List.copyOf` / `Set.of`）。
- **路线文件只走仓储**：读写一律经 `FileRouteRepository`（原子替换、8 MiB 上限、ID=文件名）；禁止在仓储之外直接读写路线 JSON。
- **JSON 向后兼容**：修改路线 JSON 格式时必须兼容顶层数组旧格式和历史字段名。
- **配置存储不混用**：模拟配置只走 `SimulationPrefsStore`，不要碰设置页的默认 SharedPreferences，两套存储当前未统一。导出/导入经 `backup/data/BackupSettingsStores` 分别桥接 `SimulationPrefsStore` 与设置页默认 `SharedPreferences` 白名单（`DEFAULT_STORE_KEYS`），仍保持两套存储隔离。
- **位置注入单一通道**：引擎帧 → `RouteRunViewModel` → `ServiceGateway` → `ServiceGoBinder`；UI 与引擎不得直接调用 `LocationManager`。
- **线程规则**：跨线程结果回主线程再更新 UI；新增耗时操作不得落在主线程。

## 3. 构建与测试

- 命令（PowerShell）：`.\gradlew.bat :app:assembleDebug` / `:app:assembleRelease` / `:app:testDebugUnitTest`；构建参数以 `app/build.gradle` 为准（只打包 `arm64-v8a`）。
- `local.properties` / `signing.properties` 不入库属正常，不要提交；MAPS_API_KEY 等可从环境变量读取，CI 上留空也能编译（百度 AK 留空只影响编译产物，不影响编译本身）。
- JVM 测试只覆盖引擎、仓储、编辑算法、更新检查、`mystery/domain`、`backup/domain`；`ServiceGo`、两大 Activity、NFC、共享网络、悬浮窗、`MysteryScreenMonitorService`、`SettingsActivity` / `BackupCoordinator`（SAF 读写，已真机验证）均无测试——改这些位置必须真机验证，不能只靠静态检查交付。
- CI（`.github/workflows/ci.yml`）：push/PR 到 main 或手动触发，仅编译+单测、上传 APK artifact，不发布。自动发布流水线尚未创建；将来创建时必须与构建验证分离：仅 `v*` tag 或手动触发，softprops/action-gh-release 挂 APK 到 GitHub Release，签名密钥 base64 存 GitHub Secrets，禁止明文入库。

## 4. 已知风险与未接通能力

改动下列区域前先核实，不要当作可用功能：

- **服务生命周期**：`RouteRunActivity.onDestroy` 未 `stopService`，`ServiceGo` 返回 `START_STICKY`；暂停模拟也不停服务，位置保持注入。改生命周期前先确认是否产品预期。
- **实时编辑不落盘**：`persistRouteEdits` 无调用方，退出运行页后实时编辑不保证保留。
- **只有实现、没有已接通 UI 入口的能力**：`loadSharedRoutes()`、`simulateCampusRunEntry()`、NFC 外部读取链、内部账号登录、使用提示/Word 导入、`RouteFloatingMiniMapView`、旧 `NmeaGenerator`。判断可达性以 Manifest + Java/Kotlin 调用方为准，资源字符串不能当证据。
- **单体 Activity**：`RouteRunActivity` 约 4115 行；改动时优先评估拆分（共享网络 / NFC / 悬浮窗 / 设置表单），不要继续往里堆。
- **命名误导**：`GiteeReleaseChecker` 实际请求 GitHub API，下载地址只接受 GitHub releases 的 `.apk`，别被类名带偏。

## 5. 详见蓝图

| 想知道 | 去哪 |
|---|---|
| 模块地图、关键文件路径 | 蓝图 §2 |
| 线程边界细节 | 蓝图 §1.3 |
| 路线 JSON 格式、存储位置 | 蓝图 §4 |
| 完整调用链 | 蓝图 §3 |
| 故障定位表 | 蓝图 §8 |
