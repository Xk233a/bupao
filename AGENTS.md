# AGENTS.md

「不跑」（RouteCore）是 Android 路线模拟工具。百度地图绘制或记录路线 → 本地 JSON → 模拟引擎逐帧推进 → `ServiceGo` 前台服务注入 Android 测试定位 provider。

架构速查看 [docs/README.md](docs/README.md)，细节和源码定位以 [docs/BLUEPRINT.md](docs/BLUEPRINT.md) 为准。两者冲突时以当前源码为准。本文件只放动手前必读的约束和导航。

## 1. 通用约束

1. 说中文
2. 代码、模块需适当解耦
3. 适当、善用 commit
4. 不要一声不吭地开发，需适当向用户报告开发进度

## 2. 架构红线

- **坐标双轨制**。`RoutePoint` 同时保存 BD-09 与 WGS，地图显示用 BD-09，定位注入只用 WGS，地图回调须经 `MapUtils.bd2wgs` 补齐 WGS，不得引入单坐标假设。
- **算法层零 Android 依赖**。`RouteSimulationEngine`、`RouteTransitionPath`、`RouteEditUtils`、`mystery/domain`（如 `CheckpointTextParser`、`MysteryAutoSwitchStateMachine`）、`backup/domain`（`BackupEnvelope`、`BackupEnvelopeCodec`、`BackupService`）是纯 Java 算法，禁止引入 `android.*` 类型。注意 Android `org.json` 与 JVM `org.json` 差异，正则禁止使用 Android ICU 不支持的 `(?U)`，兼容 `minSdk 28`（避免无 desugaring 的 API 30+ 集合方法，如 `List.copyOf`、`Set.of`）。
- **路线文件只走仓储**。读写一律经 `FileRouteRepository`（原子替换、8 MiB 上限、ID=文件名），禁止在仓储之外直接读写路线 JSON。损坏路线文件按仓储约定跳过并提示，不得阻断可读路线列表。
- **JSON 向后兼容**。修改路线 JSON 格式时必须兼容顶层数组旧格式和历史字段名。
- **配置存储不混用**。模拟配置只走 `SimulationPrefsStore`，不要碰设置页的默认 `SharedPreferences`，两套存储未统一。导出/导入经 `backup/data/BackupSettingsStores` 分别桥接两套存储，设置页默认 `SharedPreferences` 仍按白名单 `DEFAULT_STORE_KEYS` 读写。
- **位置注入单一通道**。引擎帧 → `RouteRunViewModel` → 独立 `ServiceGateway` → `ServiceGoBinder`，UI 与引擎不得直接调用 `LocationManager`。
- **线程规则**。跨线程结果回主线程再更新 UI，新增耗时操作不得落在主线程。

## 3. 构建、测试与发布

- 本地命令（PowerShell）为 `.\gradlew.bat :app:assembleDebug` / `:app:assembleRelease` / `:app:testDebugUnitTest`，构建参数以 `app/build.gradle` 为准，只打包 `arm64-v8a`。
- `local.properties` / `signing.properties` 不入库属正常，不要提交。`MAPS_API_KEY` 等可从环境变量读取，CI 上留空也能编译。
- JVM 测试覆盖引擎、仓储、编辑算法、更新检查、`mystery/domain`、`backup/domain`。`ServiceGo`、`ServiceGateway`、`MainActivity`、`RouteRunActivity`、`RouteCreateActivity`、NFC、共享网络、悬浮窗、`MysteryScreenMonitorService`、`MysteryRuntimeController`、`BackupCoordinator`（旧版 SAF 读写曾在 `3d19ec3` 真机验证，v3.2.0 撤销日志/回滚与中断恢复尚未真机验证）无自动化覆盖。改这些位置必须真机验证，不能只靠静态检查交付。
- `.github/workflows/ci.yml` 在推送或 PR 到 `main`、手动触发时运行，执行 Debug 编译、`testDebugUnitTest`、Release 编译、`lintDebug`、`lintRelease` 并上传 APK 与 Lint 报告，不发布。编译与单测不能替代真机验证。
- `.github/workflows/release.yml` 与 CI 独立，仅由 `v*` tag 推送或手动触发。签名密钥只存 GitHub Secrets，禁止明文入库。发布前校验 `versionName`、`update.json` 与 APK 文件名，预发布标签不进入正式更新渠道。签名、版本和排错细节见 [docs/RELEASE.md](docs/RELEASE.md)。

## 4. 运行与数据边界

- **页面入口**。Launcher 为 `MainActivity`，首页、路线库、设置与关于页均由 `MainActivity` 承载，界面为 Mochi Compose。路线绘制为 `RouteCreateActivity`，路线模拟为 `RouteRunActivity`。
- **运行会话**。会话由 `RouteRunViewModel` 与独立 `ServiceGateway` 持有，配置重建保留会话。暂停时清空 ViewModel 的帧输出引用并停止 tick，服务绑定保留并继续注入最后保存的位置。主动结束、自然完成或退出模拟页时解绑并停止 `ServiceGo`（`START_NOT_STICKY`）。修改这些生命周期前先确认产品预期。
- **临时编辑**。运行中临时编辑仅对本次模拟生效，关闭时恢复原始快照，不写回路线库。持久修改走路线编辑页。
- **草稿与吸附**。模拟参数编辑由 `SimulationDraft` 暂存，明确确认后才应用。修改其保存路径或所有者时须先核实旋转与退出行为，不得推断存在草稿保留。道路吸附结果须校验请求代次或当前状态，过期回调不得回写路线草稿。
- **备份回滚**。导入先全量预检，再发布撤销日志并原子替换路线，设置提交失败或进程中断时保留回滚与恢复路径。导出按 UTF-8 字节限制 64 MiB，重要数据先手动备份。
- **OCR 生命周期**。神秘功能由独立的 `MysteryScreenMonitorService` 承载，跟随模拟启动，并在模拟暂停、结束或页面销毁时停止并释放录屏与 OCR 资源，不得与 `ServiceGo` 混用生命周期。
- **更新路径**。`GiteeReleaseChecker` 实际请求 GitHub API。API 返回稳定版本但无可信 APK 时展示仓库 Releases 页面；API 异常或解析无结果时才尝试 `update.json`。清单下载地址须通过仓库前缀与 `.apk` 后缀校验，正式渠道排除预发布版本。
- **未接通能力**。`loadSharedRoutes()`、`simulateCampusRunEntry()`、NFC 外部读取链、内部账号登录、使用提示/Word 导入、`RouteFloatingMiniMapView`、旧 `NmeaGenerator` 只有实现，没有已接通 UI 入口（以 Manifest 与调用方为准，资源字符串不能当证据）。
- **单体页面**。`RouteRunActivity` 仍承担较多职责，改动时优先评估拆分共享网络、NFC、悬浮窗、设置表单等职责，不要继续堆入无关逻辑。

## 5. 文档维护

- 用户可见行为变化更新 [README.md](README.md)，架构、接口、数据格式或调用链变化更新 [docs/BLUEPRINT.md](docs/BLUEPRINT.md)，发版、签名、版本清单或流水线变化更新 [docs/RELEASE.md](docs/RELEASE.md)，用户可见变更记录到 [CHANGELOG.md](CHANGELOG.md)。
- [docs/README.md](docs/README.md) 是文档索引，新增、移动或删除文档时同步索引并检查相对链接。
- 历史计划、审查和验证记录保留原文，可加指向现行文档的说明，不因同步而覆盖历史内容。
- 验证状态必须有依据，写明运行过的命令或真机环境与结果。未验证就明确写“未验证”，不能写成已通过。

## 6. 详见蓝图

| 想知道 | 去哪 |
| --- | --- |
| 模块地图、关键文件路径、页面入口 | [docs/BLUEPRINT.md](docs/BLUEPRINT.md) §1–2 |
| 绘制、运行、完成提醒、备份恢复与 OCR 生命周期 | [docs/BLUEPRINT.md](docs/BLUEPRINT.md) §3、§7 |
| 路线 JSON、配置隔离与备份兼容 | [docs/BLUEPRINT.md](docs/BLUEPRINT.md) §4 |
| 本地构建、测试与故障定位 | [docs/BLUEPRINT.md](docs/BLUEPRINT.md) §5–8 |
| 签名、版本检查、测试版与正式发布 | [docs/RELEASE.md](docs/RELEASE.md) |
