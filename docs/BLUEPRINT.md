# 不跑（RouteCore）架构蓝图

## 0. 阅读说明

源码结论以当前工作区实现为依据，调研日期为 2026-12-09，Git 基线为 `3ae1d8c`。文件行号对应本次工作区。文中的调研过程记录由主会话提供，源码只能证明实现行为。后续定位时可同时使用文件路径和函数名。本文已同步至 **`v3.1.0`（versionCode `30100`）**，包含神秘功能、配置导出/导入及更新后的 CI 构建验证流程。神秘功能模块补充更新于 2026-12-13（基线 `0308e7e`，已完成 Android 15 真机验证）。配置导出/导入（backup）模块补充更新于 2026-12-13（基线 `3d19ec3`，已完成 CI 与真机验证）。

本文把结论分成三类。

- 已确认。源码中存在直接实现或直接调用。
- 未确认。仓库中没有足够运行时或后端源码证据，不能把推断写成事实。
- 风险。源码已经表现出容易导致故障、维护困难或行为不一致的地方。

## 1. 项目定位与总体架构

### 1.1 项目做什么

本项目是一个 Android 路线模拟工具。用户可以在百度地图上绘制或记录路线，把路线保存为本地 JSON 文件，在运行页按速度或步频推进路线，并把每一帧的位置、速度、方向交给 Android 模拟定位前台服务。主入口、三个主要页面和前台服务在以下位置注册或实现。

- 应用启动类为 `GoApplication`，负责日志、百度地图 SDK 和百度定位 SDK 初始化。见 [app/src/main/java/com/acooldog/toolbox/GoApplication.java:22](../app/src/main/java/com/acooldog/toolbox/GoApplication.java:22)。
- Launcher Activity 为 `HomeActivity`。见 [app/src/main/AndroidManifest.xml:68](../app/src/main/AndroidManifest.xml:68)。
- 路线绘制页为 `RouteCreateActivity`。见 [app/src/main/AndroidManifest.xml:79](../app/src/main/AndroidManifest.xml:79)。
- 路线模拟页为 `RouteRunActivity`。见 [app/src/main/AndroidManifest.xml:86](../app/src/main/AndroidManifest.xml:86)。
- 路线库页为 `RouteActivity`。见 [app/src/main/AndroidManifest.xml:93](../app/src/main/AndroidManifest.xml:93)。
- 位置注入服务为 `ServiceGo`，声明为位置类型前台服务。见 [app/src/main/AndroidManifest.xml:63](../app/src/main/AndroidManifest.xml:63)。
- 神秘功能截屏监控服务为 `MysteryScreenMonitorService`，声明为 `foregroundServiceType="mediaProjection"`，与 `ServiceGo` 独立解耦。见 `app/src/main/AndroidManifest.xml`。

### 1.2 实际分层

项目在一个 `app` Android 模块内部组合了页面、状态管理、领域模型、用例和平台适配层。`RouteModule` 与 `ShareModule` 是进程内依赖组装器。路线领域的 `RouteDefinition` 携带 `java.io.File`，NFC domain 接口使用 Android `Context`/`Intent`，各层有这些显式平台依赖。见 `route/domain/model/RouteDefinition.java:3`、`nfc/domain/AndroidNfcRecordReader.java:3`、`nfc/domain/NfcPayloadDispatcher.java:3`，路径均相对 `app/src/main/java/com/acooldog/toolbox/`。

```text
Android Manifest / Activity / Compose UI / XML Layout
                    |
                    v
       Route*ViewModel / Activity 编排逻辑
                    |
                    v
 domain model / usecase / service / repository interface
             |                         |
             v                         v
 FileRouteRepository + JSON codec   RouteSimulationEngine
             |                         |
             v                         v
 app 外部文件目录                  LocationSimulationGateway
                                       |
                                       v
                              RouteRunActivity.ServiceGateway
                                       |
                                       v
                                  ServiceGo
                                       |
                                       v
                       Android LocationManager test providers
```

共享和 NFC 是两条旁路。

```text
RouteCreateActivity / RouteRunActivity
              |
              v
       ShareModule -> ShareApiClient -> SHARE_API_BASE_URL

RouteRunActivity -> SendNfcPayloadUseCase -> AndroidNfcPayloadDispatcher
外部 NDEF Intent -> AndroidNfcPayloadReader -> NfcPayloadParser（已实现，当前无已注册入口）
```

神秘功能是一条独立旁路。

```text
MysteryScreenMonitorService (mediaProjection + 离线 ML Kit 中文 OCR)
  -> MysteryMonitorBridge (单进程事件桥 + 诊断快照)
  -> MysteryRuntimeController -> CheckpointTextParser + MysteryAutoSwitchStateMachine
  -> RouteRunViewModel.switchSimulationRoute -> RouteSimulationEngine
```

配置导出/导入通过设置页旁路运行。

```text
SettingsActivity / SettingsScreen / SettingsBackupViewModel
  -> BackupCoordinator (单线程后台 I/O + SAF 64 MiB 上限)
  -> BackupService + BackupEnvelopeCodec (纯 Java 信封编解码与预检)
  -> RepositoryRouteTextStore -> FileRouteRepository (原始文本原子读写)
  -> BackupSettingsStores -> SimulationPrefsStore / 默认 SharedPreferences 白名单
```

### 1.3 线程和状态边界

- Android 页面回调、`LiveData` 更新、地图覆盖物更新和 Compose 状态更新主要发生在主线程。
- `RouteListViewModel` 用单线程 executor 执行路线文件读写，完成后通过主线程 `Handler` 发布结果。见 [app/src/main/java/com/acooldog/toolbox/route/presentation/RouteListViewModel.java:31](../app/src/main/java/com/acooldog/toolbox/route/presentation/RouteListViewModel.java:31) 和 [app/src/main/java/com/acooldog/toolbox/route/presentation/RouteListViewModel.java:114](../app/src/main/java/com/acooldog/toolbox/route/presentation/RouteListViewModel.java:114)。
- `RouteCreateActivity` 的普通路线保存在按钮回调中同步调用 ViewModel；共享上传使用单线程 executor。见 [app/src/main/java/com/acooldog/toolbox/RouteCreateActivity.java:1095](../app/src/main/java/com/acooldog/toolbox/RouteCreateActivity.java:1095) 和 [app/src/main/java/com/acooldog/toolbox/RouteCreateActivity.java:1196](../app/src/main/java/com/acooldog/toolbox/RouteCreateActivity.java:1196)。
- `RouteRunActivity` 的共享网络请求和铃声扫描使用单线程 executor，模拟 tick 使用主线程 `Handler`，因为 `RouteRunViewModel` 的 `simulationRunnable` 在主线程推进引擎。见 [app/src/main/java/com/acooldog/toolbox/RouteRunActivity.java:151](../app/src/main/java/com/acooldog/toolbox/RouteRunActivity.java:151) 和 [app/src/main/java/com/acooldog/toolbox/route/presentation/RouteRunViewModel.java:41](../app/src/main/java/com/acooldog/toolbox/route/presentation/RouteRunViewModel.java:41)。
- `ServiceGo` 自己建立名为 `ServiceGoLocation` 的前台优先级 `HandlerThread`，周期性向系统测试 provider 注入位置。见 [app/src/main/java/com/acooldog/toolbox/service/ServiceGo.java:212](../app/src/main/java/com/acooldog/toolbox/service/ServiceGo.java:212)。
- `MysteryScreenMonitorService` 使用独立后台 `HandlerThread`（`mystery-screen-monitor`）执行低频局部截屏、帧差分过滤与离线 OCR，结果经 `MysteryMonitorBridge` 通过主线程 `Handler` 回调给 `MysteryRuntimeController`；`RouteRunActivity` 使用 `observeForever` 保持后台运行状态同步并在 `onDestroy` 移除。
- `BackupCoordinator` 使用单线程 executor 执行 SAF 文件读写、信封编解码、预检与 `SharedPreferences.Editor.commit()`，结果经主线程 `Handler` 交给 `SettingsBackupViewModel`。页面销毁时调用 `shutdown()`，跨实例共享操作锁防止并发重入。

## 2. 模块地图

### 2.1 启动、导航和基础 UI

| 模块 | 职责 | 关键文件 | 依赖 |
|---|---|---|---|
| 应用初始化 | 初始化 XLog、百度地图 SDK、百度定位 SDK | `app/src/main/java/com/acooldog/toolbox/GoApplication.java` | `BuildConfig.MAPS_API_KEY`、百度 SDK |
| 首页 | 权限状态、模拟位置状态、进入各功能页、检查更新 | `app/src/main/java/com/acooldog/toolbox/HomeActivity.kt`、`app/src/main/java/com/acooldog/toolbox/ui/HomeScreen.kt` | `GoUtils`、`UpdateCheckPolicy`、`GiteeReleaseChecker` |
| 窗口适配 | 系统栏和输入法 inset 处理 | `app/src/main/java/com/acooldog/toolbox/BaseActivity.java` | AndroidX WindowCompat |
| 设置与关于 | 读写默认 SharedPreferences、显示版本和仓库入口 | `app/src/main/java/com/acooldog/toolbox/SettingsActivity.kt`、`app/src/main/java/com/acooldog/toolbox/ui/SettingsScreen.kt`、`app/src/main/java/com/acooldog/toolbox/AboutActivity.kt`、`app/src/main/java/com/acooldog/toolbox/ui/AboutScreen.kt` | Mochi Compose、`GoUtils` |
| 主题 | 统一 Mochi 主题和品牌色 | `app/src/main/java/com/acooldog/toolbox/ui/theme/PaodouTheme.kt` | `mochi-compose` |

首页的实际导航回调在 [app/src/main/java/com/acooldog/toolbox/HomeActivity.kt:56](../app/src/main/java/com/acooldog/toolbox/HomeActivity.kt:56) 到 [app/src/main/java/com/acooldog/toolbox/HomeActivity.kt:78](../app/src/main/java/com/acooldog/toolbox/HomeActivity.kt:78)。设置页目前直接使用默认 `PreferenceManager`，与路线模拟使用的 `SimulationPrefsStore` 是两套存储。见 [app/src/main/java/com/acooldog/toolbox/ui/SettingsScreen.kt:31](../app/src/main/java/com/acooldog/toolbox/ui/SettingsScreen.kt:31) 和 [app/src/main/java/com/acooldog/toolbox/config/SimulationPrefsStore.java:29](../app/src/main/java/com/acooldog/toolbox/config/SimulationPrefsStore.java:29)。

### 2.2 路线领域模型

| 类型 | 作用 | 文件 |
|---|---|---|
| `RoutePoint` | 同时保存百度 BD-09、GPS/WGS 坐标和海拔 | `app/src/main/java/com/acooldog/toolbox/route/domain/model/RoutePoint.java:3` |
| `RouteDefinition` | 路线 ID、名称、时间、点列表、文件和共享元数据 | `app/src/main/java/com/acooldog/toolbox/route/domain/model/RouteDefinition.java:8` |
| `RouteShareInfo` | 共享 ID、隐私模式、是否来自共享下载、共享时间 | `app/src/main/java/com/acooldog/toolbox/route/domain/model/RouteShareInfo.java:3` |
| `RouteSimulationConfig` | 速度或步频、循环次数、动态强度、路径和海拔扰动、联动参数、tick | `app/src/main/java/com/acooldog/toolbox/route/domain/model/RouteSimulationConfig.java:3` |
| `SimulationFrame` | 一次模拟输出的位置、方向、速度、完成状态和循环数 | `app/src/main/java/com/acooldog/toolbox/route/domain/model/SimulationFrame.java:3` |

`RouteDefinition` 会复制点列表并以不可变列表暴露，避免调用方直接修改内部列表。见 [app/src/main/java/com/acooldog/toolbox/route/domain/model/RouteDefinition.java:29](../app/src/main/java/com/acooldog/toolbox/route/domain/model/RouteDefinition.java:29) 到 [app/src/main/java/com/acooldog/toolbox/route/domain/model/RouteDefinition.java:36](../app/src/main/java/com/acooldog/toolbox/route/domain/model/RouteDefinition.java:36)。

路线点创建时，地图回调得到的是 BD-09 坐标，`RouteCreateActivity.buildRoutePoint` 调用 `MapUtils.bd2wgs` 补齐 WGS 坐标。见 [app/src/main/java/com/acooldog/toolbox/RouteCreateActivity.java:983](../app/src/main/java/com/acooldog/toolbox/RouteCreateActivity.java:983) 和 [app/src/main/java/com/acooldog/toolbox/utils/MapUtils.java:17](../app/src/main/java/com/acooldog/toolbox/utils/MapUtils.java:17)。反向加载时，编解码器允许只存在任一坐标系，并用同一个转换工具补齐另一套坐标。见 [app/src/main/java/com/acooldog/toolbox/route/data/RoutePointJsonCodec.java:29](../app/src/main/java/com/acooldog/toolbox/route/data/RoutePointJsonCodec.java:29) 到 [app/src/main/java/com/acooldog/toolbox/route/data/RoutePointJsonCodec.java:56](../app/src/main/java/com/acooldog/toolbox/route/data/RoutePointJsonCodec.java:56)。

### 2.3 路线制作

职责集中在 `RouteCreateActivity`，`RouteCreateViewModel` 只持有点列表和撤销/重做历史。

- 地图点击添加点、编辑点、闭合路线和绘制覆盖物。见 [app/src/main/java/com/acooldog/toolbox/RouteCreateActivity.java:223](../app/src/main/java/com/acooldog/toolbox/RouteCreateActivity.java:223) 到 [app/src/main/java/com/acooldog/toolbox/RouteCreateActivity.java:269](../app/src/main/java/com/acooldog/toolbox/RouteCreateActivity.java:269)。
- POI 搜索使用百度 `PoiSearch`，结果转成 `CreatePanelState.PoiItem` 后回传 Compose 面板。见 [app/src/main/java/com/acooldog/toolbox/RouteCreateActivity.java:372](../app/src/main/java/com/acooldog/toolbox/RouteCreateActivity.java:372) 到 [app/src/main/java/com/acooldog/toolbox/RouteCreateActivity.java:515](../app/src/main/java/com/acooldog/toolbox/RouteCreateActivity.java:515)。
- 路线吸附使用百度步行路线规划，将每个 `WalkingStep` 的 waypoints 转成路线点。见 [app/src/main/java/com/acooldog/toolbox/RouteCreateActivity.java:401](../app/src/main/java/com/acooldog/toolbox/RouteCreateActivity.java:401) 到 [app/src/main/java/com/acooldog/toolbox/RouteCreateActivity.java:475](../app/src/main/java/com/acooldog/toolbox/RouteCreateActivity.java:475)。
- 记录模式使用百度定位回调保存最近位置，并由主线程 `Handler` 按配置间隔追加路线点。见 [app/src/main/java/com/acooldog/toolbox/RouteCreateActivity.java:517](../app/src/main/java/com/acooldog/toolbox/RouteCreateActivity.java:554) 和 [app/src/main/java/com/acooldog/toolbox/RouteCreateActivity.java:714](../app/src/main/java/com/acooldog/toolbox/RouteCreateActivity.java:729)。
- 自动加点、自动删点、直角平滑、投影插点由 `RouteEditUtils` 完成。见 [app/src/main/java/com/acooldog/toolbox/route/domain/service/RouteEditUtils.java:19](../app/src/main/java/com/acooldog/toolbox/route/domain/service/RouteEditUtils.java:19) 到 [app/src/main/java/com/acooldog/toolbox/route/domain/service/RouteEditUtils.java:215](../app/src/main/java/com/acooldog/toolbox/route/domain/service/RouteEditUtils.java:215)。
- 撤销和重做只保存 `List<RoutePoint>` 快照，不保存地图状态、选中点或编辑模式。见 [app/src/main/java/com/acooldog/toolbox/route/presentation/RouteCreateViewModel.java:19](../app/src/main/java/com/acooldog/toolbox/route/presentation/RouteCreateViewModel.java:19) 到 [app/src/main/java/com/acooldog/toolbox/route/presentation/RouteCreateViewModel.java:147](../app/src/main/java/com/acooldog/toolbox/route/presentation/RouteCreateViewModel.java:147)。
- 保存新路线调用 `RouteCreateViewModel.saveRoute`，编辑已有路线调用 `updateRoute`。见 [app/src/main/java/com/acooldog/toolbox/RouteCreateActivity.java:1073](../app/src/main/java/com/acooldog/toolbox/RouteCreateActivity.java:1117)。

Compose 面板只负责显示状态和触发回调。三块面板分别由 `CreatePanelBinding.bindTop`、`bindBottom` 和 `bindToolbox` 注入 `CreatePanelState`。见 [app/src/main/java/com/acooldog/toolbox/ui/CreatePanel.kt:38](../app/src/main/java/com/acooldog/toolbox/ui/CreatePanel.kt:64)。

### 2.4 路线库和本地文件仓储

路线仓储的依赖组装在 `RouteModule`。它是进程内双重检查单例，内部创建一个 `FileRouteRepository`，再把同一个仓储注入查询、保存、更新、导入和删除 use case。见 [app/src/main/java/com/acooldog/toolbox/route/presentation/RouteModule.java:14](../app/src/main/java/com/acooldog/toolbox/route/presentation/RouteModule.java:43)。

`RouteRepository` 定义了路线库的最小契约。见 [app/src/main/java/com/acooldog/toolbox/route/domain/repository/RouteRepository.java:11](../app/src/main/java/com/acooldog/toolbox/route/domain/repository/RouteRepository.java:24)。对应的 `FileRouteRepository` 行为如下。

- 目录优先使用 `context.getExternalFilesDir("routes")`，为空时回退到 `context.getFilesDir()/routes`。见 [app/src/main/java/com/acooldog/toolbox/route/data/FileRouteRepository.java:42](../app/src/main/java/com/acooldog/toolbox/route/data/FileRouteRepository.java:45)。
- 读取 `.route.json` 或 `.json`，按文件修改时间倒序排列。见 [app/src/main/java/com/acooldog/toolbox/route/data/FileRouteRepository.java:47](../app/src/main/java/com/acooldog/toolbox/route/data/FileRouteRepository.java:59)。
- 新建文件名由路线名规范化得到，重复名称追加 UUID，文件名就是路线 ID。见 [app/src/main/java/com/acooldog/toolbox/route/data/FileRouteRepository.java:196](../app/src/main/java/com/acooldog/toolbox/route/data/FileRouteRepository.java:202)。
- 更新路线保留原文件名和创建时间，因此改名不会改变路线 ID。见 [app/src/main/java/com/acooldog/toolbox/route/data/FileRouteRepository.java:88](../app/src/main/java/com/acooldog/toolbox/route/data/FileRouteRepository.java:118)。
- 导入同时兼容旧数组格式和当前对象格式。数组格式只包含点列表，当前格式包含 `version`、名称、时间、共享信息和 `points`。见 [app/src/main/java/com/acooldog/toolbox/route/data/RouteJsonCodec.java:28](../app/src/main/java/com/acooldog/toolbox/route/data/RouteJsonCodec.java:61)。
- 单次读取和写入限制为 8 MiB。写入先落同目录临时文件、同步文件描述符，再使用 `ATOMIC_MOVE` 和 `REPLACE_EXISTING` 替换。见 [app/src/main/java/com/acooldog/toolbox/route/data/FileRouteRepository.java:164](../app/src/main/java/com/acooldog/toolbox/route/data/FileRouteRepository.java:193)。
- 路线 ID 必须是同一目录下的 `.json` 文件名，规范路径检查阻止 `..` 和符号链接逃逸。见 [app/src/main/java/com/acooldog/toolbox/route/data/FileRouteRepository.java:204](../app/src/main/java/com/acooldog/toolbox/route/data/FileRouteRepository.java:213)。

路线库页面的调用链如下。

```text
RouteActivity.onResume
  -> RouteListViewModel.refresh
  -> RouteListViewModel.execute
  -> GetRoutesUseCase.execute
  -> FileRouteRepository.getRoutes
  -> RouteJsonCodec.decode
  -> mainHandler 更新 LiveData
  -> RouteLibraryScreen.observeAsState
```

证据位置为 [app/src/main/java/com/acooldog/toolbox/RouteActivity.kt:78](../app/src/main/java/com/acooldog/toolbox/RouteActivity.kt:78)、[app/src/main/java/com/acooldog/toolbox/route/presentation/RouteListViewModel.java:50](../app/src/main/java/com/acooldog/toolbox/route/presentation/RouteListViewModel.java:50)、[app/src/main/java/com/acooldog/toolbox/route/presentation/RouteListViewModel.java:114](../app/src/main/java/com/acooldog/toolbox/route/presentation/RouteListViewModel.java:114) 和 [app/src/main/java/com/acooldog/toolbox/ui/RouteLibraryScreen.kt:54](../app/src/main/java/com/acooldog/toolbox/ui/RouteLibraryScreen.kt:54)。

### 2.5 路线模拟领域和运行编排

#### 2.5.1 引擎

`RouteSimulationEngine` 是无 Android 依赖的核心算法服务，状态包括当前路线、当前线段、线段内进度、已完成循环、随机扰动、待切换路线和过渡路径。构造时要求至少两个点并计算路线总长度。见 [app/src/main/java/com/acooldog/toolbox/route/domain/service/RouteSimulationEngine.java:30](../app/src/main/java/com/acooldog/toolbox/route/domain/service/RouteSimulationEngine.java:73)。

一次 `next()` 的执行路径如下。

1. 处理上一 tick 产生的自动切换。
2. 若存在过渡路径，调用 `nextTransitionFrame`。
3. 根据模式计算基础速度。速度模式直接使用配置，步频模式先按固定步长 `0.8m` 估算总步数，再换算平均速度。见 [app/src/main/java/com/acooldog/toolbox/route/domain/service/RouteSimulationEngine.java:396](../app/src/main/java/com/acooldog/toolbox/route/domain/service/RouteSimulationEngine.java:449)。
4. 用 `speed * tickMillis / 1000` 得到本次距离步长。
5. 若没有跨过当前线段，按比例线性插值 BD-09、WGS 和海拔，计算方向，再应用路径和海拔自然扰动，返回未完成帧。见 [app/src/main/java/com/acooldog/toolbox/route/domain/service/RouteSimulationEngine.java:84](../app/src/main/java/com/acooldog/toolbox/route/domain/service/RouteSimulationEngine.java:117)。
6. 若跨过线段，调用 `advanceSegment`，可能进入下一线段、下一循环、队列路线或完成状态。见 [app/src/main/java/com/acooldog/toolbox/route/domain/service/RouteSimulationEngine.java:451](../app/src/main/java/com/acooldog/toolbox/route/domain/service/RouteSimulationEngine.java:468)。
7. 最终完成帧使用路线最后一个点，速度和方向为零。见 [app/src/main/java/com/acooldog/toolbox/route/domain/service/RouteSimulationEngine.java:128](../app/src/main/java/com/acooldog/toolbox/route/domain/service/RouteSimulationEngine.java:135)。

动态强度、横向路径扰动和海拔扰动分别在 [app/src/main/java/com/acooldog/toolbox/route/domain/service/RouteSimulationEngine.java:396](../app/src/main/java/com/acooldog/toolbox/route/domain/service/RouteSimulationEngine.java:427)、[app/src/main/java/com/acooldog/toolbox/route/domain/service/RouteSimulationEngine.java:507](../app/src/main/java/com/acooldog/toolbox/route/domain/service/RouteSimulationEngine.java:545) 和 [app/src/main/java/com/acooldog/toolbox/route/domain/service/RouteSimulationEngine.java:547](../app/src/main/java/com/acooldog/toolbox/route/domain/service/RouteSimulationEngine.java:588)。

路线切换分两种入口策略。

- `ROUTE_START` 从新路线首点开始。
- `NEAREST_POINT` 把上一帧投影到新路线，若剩余距离太短则改从新路线首点开始。

有活动帧时，路线切换通常通过 `RouteTransitionPath` 构建贝塞尔桥接路径，按 256 个采样点建立弧长表并沿弧长推进。两个例外是：引擎尚未输出第一帧时直接采用新路线；桥接距离不超过 1 米时立即完成切换。见 [app/src/main/java/com/acooldog/toolbox/route/domain/service/RouteSimulationEngine.java:212](../app/src/main/java/com/acooldog/toolbox/route/domain/service/RouteSimulationEngine.java:229)、[app/src/main/java/com/acooldog/toolbox/route/domain/service/RouteSimulationEngine.java:261](../app/src/main/java/com/acooldog/toolbox/route/domain/service/RouteSimulationEngine.java:276) 和 [app/src/main/java/com/acooldog/toolbox/route/domain/service/RouteTransitionPath.java:21](../app/src/main/java/com/acooldog/toolbox/route/domain/service/RouteTransitionPath.java:137)。

#### 2.5.2 ViewModel 编排

`RouteRunViewModel` 持有路线列表、选中路线、引擎、模拟配置、位置网关和运行状态。关键调用链如下。

```text
RouteRunActivity.toggleSimulation
  -> ensureSimulationReady
  -> buildSimulationConfig
  -> ensureServiceStarted
  -> RouteRunViewModel.startSimulation
  -> prepareSimulation
  -> RouteModule.createRouteSimulationEngineUseCase
  -> RouteSimulationEngine
  -> simulationRunnable.run
  -> advanceSimulationOnceAndGetFrame
  -> RouteSimulationEngine.next
  -> LocationSimulationGateway.pushLocation
  -> ServiceGateway.pushLocation
  -> ServiceGo.ServiceGoBinder.setMotion
```

入口和构建配置见 [app/src/main/java/com/acooldog/toolbox/RouteRunActivity.java:879](../app/src/main/java/com/acooldog/toolbox/RouteRunActivity.java:921)、[app/src/main/java/com/acooldog/toolbox/RouteRunActivity.java:1725](../app/src/main/java/com/acooldog/toolbox/RouteRunActivity.java:1806)。ViewModel 的准备、推进和位置网关调用见 [app/src/main/java/com/acooldog/toolbox/route/presentation/RouteRunViewModel.java:181](../app/src/main/java/com/acooldog/toolbox/route/presentation/RouteRunViewModel.java:219)。

每次推进后，ViewModel 更新 `simulationFrame`、同步活动路线和队列状态，并把 WGS 经度、WGS 纬度、海拔、速度、方向交给位置网关。完成时发布 `simulationCompletedEvent`，然后清除引擎、配置和网关。见 [app/src/main/java/com/acooldog/toolbox/route/presentation/RouteRunViewModel.java:202](../app/src/main/java/com/acooldog/toolbox/route/presentation/RouteRunViewModel.java:219) 和 [app/src/main/java/com/acooldog/toolbox/route/presentation/RouteRunViewModel.java:283](../app/src/main/java/com/acooldog/toolbox/route/presentation/RouteRunViewModel.java:292)。

运行页观察帧后用帧中的 BD-09 坐标更新百度地图 marker，用 WGS 坐标更新悬浮窗位置。见 [app/src/main/java/com/acooldog/toolbox/RouteRunActivity.java:451](../app/src/main/java/com/acooldog/toolbox/RouteRunActivity.java:473)。

#### 2.5.3 运行页的实时编辑

实时编辑不直接写文件。它在地图上生成新的 `RouteDefinition`，调用 `viewModel.replaceSelectedRoute` 更新内存选中路线。若编辑的是当前活动路线，ViewModel 同时调用 `simulationEngine.updateRoute`，引擎按当前循环已走距离重新对齐新几何。见 [app/src/main/java/com/acooldog/toolbox/RouteRunActivity.java:1237](../app/src/main/java/com/acooldog/toolbox/RouteRunActivity.java:1284)、[app/src/main/java/com/acooldog/toolbox/RouteRunActivity.java:1382](../app/src/main/java/com/acooldog/toolbox/RouteRunActivity.java:1407) 和 [app/src/main/java/com/acooldog/toolbox/route/presentation/RouteRunViewModel.java:250](../app/src/main/java/com/acooldog/toolbox/route/presentation/RouteRunViewModel.java:261)。

关闭实时编辑时，Activity 用此前的 `originalEditableRouteDefinition` 恢复内存快照。这个路径不调用 `persistRouteEdits`，因此实时编辑是否落盘取决于其它明确保存入口。当前源码中 `persistRouteEdits` 只有定义，未找到调用方。见 [app/src/main/java/com/acooldog/toolbox/RouteRunActivity.java:1020](../app/src/main/java/com/acooldog/toolbox/RouteRunActivity.java:1049)、[app/src/main/java/com/acooldog/toolbox/route/presentation/RouteRunViewModel.java:264](../app/src/main/java/com/acooldog/toolbox/route/presentation/RouteRunViewModel.java:270)。

### 2.6 定位注入

`ServiceGo` 是模拟定位的 Android 平台适配层。

1. `onCreate` 获取 `LocationManager`、`SimulationPrefsStore` 和模拟位置权限管理器。
2. 删除并重新添加 GPS 与 NETWORK 测试 provider。
3. 建立位置线程、GPS/网络 keepalive、WakeLock 和前台通知。
4. 线程 Handler 每次读取 NMEA 设置，创建当前位置对象，注入 GPS，按开关决定是否注入 NETWORK。

证据见 [app/src/main/java/com/acooldog/toolbox/service/ServiceGo.java:89](../app/src/main/java/com/acooldog/toolbox/service/ServiceGo.java:110) 和 [app/src/main/java/com/acooldog/toolbox/service/ServiceGo.java:212](../app/src/main/java/com/acooldog/toolbox/service/ServiceGo.java:228)。

`RouteRunActivity.ServiceGateway` 把引擎输出直接传给已绑定的 `ServiceGoBinder`。服务未连接时只缓存最后一份 `PendingMotion`，连接回调再调用 `flushPendingMotion`。见 [app/src/main/java/com/acooldog/toolbox/RouteRunActivity.java:267](../app/src/main/java/com/acooldog/toolbox/RouteRunActivity.java:278) 和 [app/src/main/java/com/acooldog/toolbox/RouteRunActivity.java:3137](../app/src/main/java/com/acooldog/toolbox/RouteRunActivity.java:3151)。

服务端位置写入路径如下。

```text
ServiceGoBinder.setMotion
  -> 更新 mCurLng / mCurLat / mCurAlt / mSpeed / mCurBea
  -> mLocHandler 发送消息
  -> injectEnhancedLocation
  -> injectGPSLocation
  -> createLocation + extras + NmeaInjector.attachGeneratedNmea
  -> LocationManager.setTestProviderLocation(GPS)
  -> 可选 injectNetworkLocation
  -> LocationManager.setTestProviderLocation(NETWORK)
```

证据见 [app/src/main/java/com/acooldog/toolbox/service/ServiceGo.java:354](../app/src/main/java/com/acooldog/toolbox/service/ServiceGo.java:388)、[app/src/main/java/com/acooldog/toolbox/service/ServiceGo.java:439](../app/src/main/java/com/acooldog/toolbox/service/ServiceGo.java:464) 和 [app/src/main/java/com/acooldog/toolbox/service/ServiceGo.java:467](../app/src/main/java/com/acooldog/toolbox/service/ServiceGo.java:485)。

NMEA 由 `CompleteNmeaGenerator` 生成 GPRMC、GPGGA、GPGSV、GPGSA 和 GPVTG，再由 `NmeaUtils` 计算校验和并拼接。见 [app/src/main/java/com/acooldog/toolbox/location/CompleteNmeaGenerator.java:27](../app/src/main/java/com/acooldog/toolbox/location/CompleteNmeaGenerator.java:75) 和 [app/src/main/java/com/acooldog/toolbox/utils/NmeaUtils.java:13](../app/src/main/java/com/acooldog/toolbox/utils/NmeaUtils.java:54)。旧的 `NmeaGenerator` 仍存在，但本次源码检索未发现调用方。见 [app/src/main/java/com/acooldog/toolbox/location/NmeaGenerator.java:12](../app/src/main/java/com/acooldog/toolbox/location/NmeaGenerator.java:33)。

### 2.7 配置、完成提醒和悬浮窗

`SimulationPrefsStore` 使用名为 `simulation_prefs_store` 的 Android `SharedPreferences` 保存以下数据。

- 速度模式、步频模式、循环数、动态强度和上次路线 ID。
- 动态强度范围和频率、路径扰动、海拔扰动。
- 步数/米、联动比例、提醒铃声。
- NMEA 卫星数、信号质量、HDOP、位置更新间隔、网络 provider 开关。
- 完成待确认状态、悬浮窗开关、悬浮窗比例和按钮尺寸。
- 当前 NFC 配置和 JSON 字符串形式的 NFC 配置列表。
- 神秘功能总开关（`route_mystery_enabled`）、切线入口策略（`route_mystery_entry_policy`，默认 `nearest_point`）与 JSON 数组形式的打卡点→路线映射（`route_mystery_mappings_json`）。

字段定义见 [app/src/main/java/com/acooldog/toolbox/config/SimulationPrefsStore.java:29](../app/src/main/java/com/acooldog/toolbox/config/SimulationPrefsStore.java:61)。读取时对频率、数值范围和部分历史值做归一化，见 [app/src/main/java/com/acooldog/toolbox/config/SimulationPrefsStore.java:69](../app/src/main/java/com/acooldog/toolbox/config/SimulationPrefsStore.java:203) 和 [app/src/main/java/com/acooldog/toolbox/config/SimulationPrefsStore.java:403](../app/src/main/java/com/acooldog/toolbox/config/SimulationPrefsStore.java:435)。

运行页设置对话框把表单写回 `SimulationPrefsStore`，同时尝试热更新引擎和已启动的 `ServiceGo`。见 [app/src/main/java/com/acooldog/toolbox/RouteRunActivity.java:2251](../app/src/main/java/com/acooldog/toolbox/RouteRunActivity.java:2355)。

完成流程如下。

```text
RouteSimulationEngine.next 返回 finished
  -> RouteRunViewModel 发布 simulationCompletedEvent
  -> RouteRunActivity 设 route_completion_pending=true
  -> 页面恢复时显示完成弹窗
  -> startCompletionReminder 播放铃声并震动
  -> 用户确认
  -> 清除 SharedPreferences 标志、停止反馈、隐藏弹窗
```

证据见 [app/src/main/java/com/acooldog/toolbox/RouteRunActivity.java:491](../app/src/main/java/com/acooldog/toolbox/RouteRunActivity.java:503) 和 [app/src/main/java/com/acooldog/toolbox/RouteRunActivity.java:3199](../app/src/main/java/com/acooldog/toolbox/RouteRunActivity.java:3231)。

悬浮窗由 `RouteRunActivity` 直接使用 `WindowManager.TYPE_APPLICATION_OVERLAY` 创建，地图、暂停、恢复、拖动和缩放都在 Activity 内部实现。显示条件是启用悬浮窗且存在运行中、可恢复或真实联动状态。见 [app/src/main/java/com/acooldog/toolbox/RouteRunActivity.java:3233](../app/src/main/java/com/acooldog/toolbox/RouteRunActivity.java:3274)、[app/src/main/java/com/acooldog/toolbox/RouteRunActivity.java:3308](../app/src/main/java/com/acooldog/toolbox/RouteRunActivity.java:3455) 和 [app/src/main/java/com/acooldog/toolbox/RouteRunActivity.java:3514](../app/src/main/java/com/acooldog/toolbox/RouteRunActivity.java:3529)。`RouteFloatingMiniMapView` 仍是一个独立自绘 View，但当前运行页使用的是动态创建的百度 `MapView`，未找到该自绘 View 的调用方。见 [app/src/main/java/com/acooldog/toolbox/RouteFloatingMiniMapView.java:19](../app/src/main/java/com/acooldog/toolbox/RouteFloatingMiniMapView.java:70)。

### 2.8 真实步数联动

真实联动只能在速度模式启动。Activity 先建立普通模拟引擎和位置服务，再注册 `TYPE_STEP_DETECTOR`，没有 detector 时回退到 `TYPE_STEP_COUNTER`。见 [app/src/main/java/com/acooldog/toolbox/RouteRunActivity.java:1816](../app/src/main/java/com/acooldog/toolbox/RouteRunActivity.java:1861) 和 [app/src/main/java/com/acooldog/toolbox/RouteRunActivity.java:1889](../app/src/main/java/com/acooldog/toolbox/RouteRunActivity.java:1900)。

传感器步数按 `stepsPerMeter` 累加到 `pendingLinkedDistanceMeters`。达到阈值后调用 `advanceSimulationOnceAndGetFrame`，所以联动模式不是按固定 tick 自动推进。见 [app/src/main/java/com/acooldog/toolbox/RouteRunActivity.java:1919](../app/src/main/java/com/acooldog/toolbox/RouteRunActivity.java:1981)。

当前源码的阈值计算 `resolveLinkedActualDistanceMeters` 用速度文本作为分子和分母，因此结果等于 `ratioNumerator`。这是源码事实，未判断它是否符合产品预期。见 [app/src/main/java/com/acooldog/toolbox/RouteRunActivity.java:1984](../app/src/main/java/com/acooldog/toolbox/RouteRunActivity.java:1988)。

### 2.9 共享路线、共享配置和账号 API

`ShareModule` 是进程内单例，创建一个使用 `BuildConfig.SHARE_API_BASE_URL` 的 `ShareApiClient`。见 [app/src/main/java/com/acooldog/toolbox/share/presentation/ShareModule.java:9](../app/src/main/java/com/acooldog/toolbox/share/presentation/ShareModule.java:31) 和 [app/src/main/java/com/acooldog/toolbox/share/data/ShareApiClient.java:41](../app/src/main/java/com/acooldog/toolbox/share/data/ShareApiClient.java:59)。

已在客户端实现的接口如下。

| 能力 | HTTP 路径 | 客户端入口 |
|---|---|---|
| 上传路线 | `POST api/shared/routes` | `ShareApiClient.uploadRoute` |
| 路线列表 | `GET api/shared/routes` | `ShareApiClient.getSharedRoutes` |
| 下载路线 | `GET api/shared/routes/{id}` | `ShareApiClient.getSharedRoute` |
| 上传 NFC | `POST api/shared/nfc` | `ShareApiClient.uploadNfc` |
| NFC 列表 | `GET api/shared/nfc` | `ShareApiClient.getSharedNfcEntries` |
| 共享模拟配置列表 | `GET api/shared/simulation-configs?q=...` | `ShareApiClient.getSharedSimulationConfigs` |
| 上传模拟配置 | `POST api/shared/simulation-configs` | `ShareApiClient.uploadSharedSimulationConfig` |
| 客户端配置 | `GET api/client-config` | `ShareApiClient.getAppClientConfig` |
| 内部账号登录 | `POST api/auth/login` | `ShareApiClient.loginInternalAccount` |
| 当前账号 | `GET api/auth/me` | `ShareApiClient.getInternalAccountProfile` |
| 使用提示 | `GET/POST/PUT/DELETE api/tips...` | `ShareApiClient` 的 tips 方法 |
| Word 导入 | `POST api/tips/import-word` | `ShareApiClient.importWord` |

绘制页的共享上传入口会把服务端返回的共享元数据写入本地路线。见 [app/src/main/java/com/acooldog/toolbox/RouteCreateActivity.java:1119](../app/src/main/java/com/acooldog/toolbox/RouteCreateActivity.java:1227)。运行页实现了共享路线列表、普通下载和隐私路线预览方法；但 `loadSharedRoutes()` 在当前源码中只有定义，没有页面回调调用方，因此共享列表流程目前不可由已注册页面触发。私有 Intent extra `EXTRA_SHARED_ROUTE_ID` 在 `onCreate` 中可触发预览方法，但 Manifest 未导出运行页，也未发现仓库内给该 extra 赋值的调用方。见 [app/src/main/java/com/acooldog/toolbox/RouteRunActivity.java:351](../app/src/main/java/com/acooldog/toolbox/RouteRunActivity.java:363)、[app/src/main/java/com/acooldog/toolbox/RouteRunActivity.java:572](../app/src/main/java/com/acooldog/toolbox/RouteRunActivity.java:587) 和 [app/src/main/AndroidManifest.xml:86](../app/src/main/AndroidManifest.xml:91)。普通路线下载方法会调用 `viewModel.saveRoute`；隐私预览方法只构造一个 `RouteDefinition`，其 `File` 指向 cache 路径，但没有把响应内容写入该文件。见 [app/src/main/java/com/acooldog/toolbox/RouteRunActivity.java:634](../app/src/main/java/com/acooldog/toolbox/RouteRunActivity.java:650) 和 [app/src/main/java/com/acooldog/toolbox/RouteRunActivity.java:671](../app/src/main/java/com/acooldog/toolbox/RouteRunActivity.java:692)。

隐私路线的遮罩条件是 `privacyMode && downloadedFromShared`。此时运行页显示全屏 Compose 遮罩，并禁止实时编辑。见 [app/src/main/java/com/acooldog/toolbox/route/domain/model/RouteShareInfo.java:34](../app/src/main/java/com/acooldog/toolbox/route/domain/model/RouteShareInfo.java:48)、[app/src/main/java/com/acooldog/toolbox/RouteRunActivity.java:1586](../app/src/main/java/com/acooldog/toolbox/RouteRunActivity.java:1589) 和 [app/src/main/java/com/acooldog/toolbox/RouteRunActivity.java:1090](../app/src/main/java/com/acooldog/toolbox/RouteRunActivity.java:1093)。

`InternalAuthStore` 已实现 token 和账号资料的 SharedPreferences 存取，运行页上传共享模拟配置时会读取 token。仓库中没有登录 Activity，也没有 `loginInternalAccount()` 的调用方；使用提示接口同样没有发现当前页面入口。共享模拟配置的下载/上传则绑定在运行页设置对话框。证据见 [app/src/main/java/com/acooldog/toolbox/config/InternalAuthStore.java:22](../app/src/main/java/com/acooldog/toolbox/config/InternalAuthStore.java:54)、[app/src/main/java/com/acooldog/toolbox/RouteRunActivity.java:2384](../app/src/main/java/com/acooldog/toolbox/RouteRunActivity.java:2392)、[app/src/main/java/com/acooldog/toolbox/RouteRunActivity.java:2069](../app/src/main/java/com/acooldog/toolbox/RouteRunActivity.java:2071) 和 [app/src/main/java/com/acooldog/toolbox/share/data/ShareApiClient.java:145](../app/src/main/java/com/acooldog/toolbox/share/data/ShareApiClient.java:190)。

### 2.10 NFC

NFC 领域层已经拆出读取、解析、发送三个接口。

- `AndroidNfcPayloadReader` 从 Intent 的 NDEF message 中读取 URI 和 `android.com:pkg` 外部记录。见 [app/src/main/java/com/acooldog/toolbox/nfc/data/AndroidNfcPayloadReader.java:18](../app/src/main/java/com/acooldog/toolbox/nfc/data/AndroidNfcPayloadReader.java:62)。
- `NfcPayloadParser` 从多条记录中取第一条非空 URI 和包名。见 [app/src/main/java/com/acooldog/toolbox/nfc/domain/NfcPayloadParser.java:7](../app/src/main/java/com/acooldog/toolbox/nfc/domain/NfcPayloadParser.java:31)。
- `AndroidNfcPayloadDispatcher` 先尝试构造 `ACTION_NDEF_DISCOVERED` Intent，失败后按包名打开 URL，再失败后使用通用浏览器 Intent。见 [app/src/main/java/com/acooldog/toolbox/nfc/data/AndroidNfcPayloadDispatcher.java:16](../app/src/main/java/com/acooldog/toolbox/nfc/data/AndroidNfcPayloadDispatcher.java:69)。

`RouteRunActivity` 实现了从已保存配置、共享 NFC 列表或手动输入构造 payload，并在模拟开始后发送的逻辑；但 `simulateCampusRunEntry()` 在当前源码只有定义，没有按钮或其它调用方。因此这些配置选择和延迟发送流程目前没有已接通的 UI 入口。`dispatchNfcPayload()` 及 `AndroidNfcPayloadDispatcher` 的发送实现存在，外部 Intent 读取链也有 reader/parser/use case 实现，但 Manifest 没有 NFC Activity 或 intent-filter，且未找到 reader/use case 调用方。见 [app/src/main/java/com/acooldog/toolbox/RouteRunActivity.java:720](../app/src/main/java/com/acooldog/toolbox/RouteRunActivity.java:728)、[app/src/main/java/com/acooldog/toolbox/RouteRunActivity.java:848](../app/src/main/java/com/acooldog/toolbox/RouteRunActivity.java:862)、[app/src/main/java/com/acooldog/toolbox/RouteRunActivity.java:870](../app/src/main/java/com/acooldog/toolbox/RouteRunActivity.java:877)、[app/src/main/java/com/acooldog/toolbox/RouteRunActivity.java:344](../app/src/main/java/com/acooldog/toolbox/RouteRunActivity.java:345) 和 [app/src/main/AndroidManifest.xml:68](../app/src/main/AndroidManifest.xml:108)。

`ReadNfcPayloadUseCase` 和 `AndroidNfcPayloadReader` 当前源码中没有找到页面调用方。外部标签自动读取功能的实际 Activity 入口未确认。现有资源字符串描述了 NFC 工具页面，但 Manifest 中未注册对应 Activity。证据见 [app/src/main/java/com/acooldog/toolbox/nfc/domain/ReadNfcPayloadUseCase.java:5](../app/src/main/java/com/acooldog/toolbox/nfc/domain/ReadNfcPayloadUseCase.java:17)、[app/src/main/AndroidManifest.xml:68](../app/src/main/AndroidManifest.xml:108) 和 [app/src/main/res/values/strings.xml:249](../app/src/main/res/values/strings.xml:265)。

### 2.11 更新检查

首页首次创建时请求权限、刷新模拟位置状态并执行自动更新检查。自动检查受 `UpdateCheckPolicy` 的 24 小时窗口限制，手动检查跳过该限制。见 [app/src/main/java/com/acooldog/toolbox/HomeActivity.kt:49](../app/src/main/java/com/acooldog/toolbox/HomeActivity.kt:81) 和 [app/src/main/java/com/acooldog/toolbox/update/UpdateCheckPolicy.java:3](../app/src/main/java/com/acooldog/toolbox/update/UpdateCheckPolicy.java:11)。

`GiteeReleaseChecker` 的类名没有反映当前实现。源码实际先请求 GitHub latest release API，失败后请求 GitHub 仓库中的 `update.json`。下载地址只接受 GitHub releases 路径下的 `.apk`。见 [app/src/main/java/com/acooldog/toolbox/update/GiteeReleaseChecker.java:15](../app/src/main/java/com/acooldog/toolbox/update/GiteeReleaseChecker.java:19) 和 [app/src/main/java/com/acooldog/toolbox/update/GiteeReleaseChecker.java:27](../app/src/main/java/com/acooldog/toolbox/update/GiteeReleaseChecker.java:49)。

首页成功取得新版本后，根据用户忽略的 tag 决定是否显示弹窗，下载按钮通过 `ACTION_VIEW` 打开下载地址。见 [app/src/main/java/com/acooldog/toolbox/HomeActivity.kt:131](../app/src/main/java/com/acooldog/toolbox/HomeActivity.kt:177)。


### 2.12 神秘功能（离线 OCR 自动平滑切线）

- 入口：路线模拟页「参数」弹窗中的 `section_settings_mystery`（名称“神秘功能”，副标题“为特定app准备的彩蛋”，字母导航 `神`），由 `mystery/ui/MysterySettingsSectionController` 独立管理开关、全局切线入口策略（`NEAREST_POINT` / `ROUTE_START`）、映射列表增删改与实时运行诊断面板；配置通过 `mystery/ui/MysteryPrefsBridge` 读写 `SimulationPrefsStore`。
- 领域层（`mystery/domain/`，纯 Java 零 Android 依赖，兼容 Android ICU 正则与 API 28）：`CheckpointTextParser` 按视觉行聚类 OCR 文本块，清洗距离后缀与左侧图标误识，识别待分配/未打卡/已打卡状态；`MysteryAutoSwitchStateMachine` 以去噪归一化完全匹配（两端对称忽略空白、大小写、全半角及常见杂散分隔符，不做包含匹配）+ 2 帧稳定防抖驱动切线与自动回切启动模拟时的初始路线。
- 采集与 OCR 服务（`mystery/service/`）：`MysteryScreenMonitorService` 每 2.5s 采样一次（宽 ≤ 1080px 偶数对齐、仅裁剪底部 62%~96% 卡片区域，监听单应用录屏可见性变化），经 `MysteryFrameDiffFilter`（`64×16` 灰度差分 + 暗屏跳过 + 15s 兜底刷新）节流后交捆绑版 ML Kit 离线中文 OCR（无需 Google Play）识别，并向 `XLog` 输出 `[Mystery]` 诊断日志。
- 运行编排（`mystery/runtime/MysteryRuntimeController`）：协调 `MediaProjection` 授权、服务启停、热更新、防自动切线触发手动重置及切线调用。

### 2.13 配置导出与导入（backup）

- 设置页在“日志开关”与“版本号”之间提供导出和导入入口，通过 SAF 创建或选择文件。导入预检通过后显示红色破坏性确认弹窗。`SettingsBackupViewModel` 管理操作状态，页面通过 `externalRevision` 和 `OnSharedPreferenceChangeListener` 刷新设置。
- `backup/domain/` 是纯 Java 领域层，零 Android 依赖。`BackupEnvelopeCodec` 兼容 Android `org.json` 的 `Double` 与 JVM `org.json` 的 `BigDecimal`，`BackupService` 在写入前全量预检路线与设置类型，并通过 `RouteFileId.isValid` 校验路线 ID。
- `BackupCoordinator` 封装 SAF 读写并执行 64 MiB 上限校验。导出优先使用 `"wt"` 模式截断写入，降级时调用 `truncate(0)`。
- `RepositoryRouteTextStore` 复用 `FileRouteRepository` 的 `listRouteIds()`、`readAllRouteTexts()`、`validateRouteText()` 和 `writeRouteText()`。`BackupSettingsStores` 分别桥接 `SimulationPrefsStore` 类型表与设置页默认 `SharedPreferences` 的 8 键白名单 `DEFAULT_STORE_KEYS`，保持两套存储隔离。

## 3. 关键流程执行路径

### 3.1 从首页进入路线绘制

```text
HomeActivity.onCreate [app/src/main/java/com/acooldog/toolbox/HomeActivity.kt:49]
  -> HomeScreen.onOpenCreate [app/src/main/java/com/acooldog/toolbox/ui/HomeScreen.kt:55]
  -> startActivity(RouteCreateActivity) [app/src/main/java/com/acooldog/toolbox/HomeActivity.kt:63]
  -> RouteCreateActivity.onCreate [app/src/main/java/com/acooldog/toolbox/RouteCreateActivity.java:146]
  -> 地图和三个 ComposeView [app/src/main/res/layout/activity_route_create.xml:7]
  -> initMap [app/src/main/java/com/acooldog/toolbox/RouteCreateActivity.java:223]
  -> initButtons [app/src/main/java/com/acooldog/toolbox/RouteCreateActivity.java:298]
  -> initSearch [app/src/main/java/com/acooldog/toolbox/RouteCreateActivity.java:372]
  -> initRoutePlanSearch [app/src/main/java/com/acooldog/toolbox/RouteCreateActivity.java:401]
  -> initLocationClient [app/src/main/java/com/acooldog/toolbox/RouteCreateActivity.java:517]
  -> observeRoutePoints [app/src/main/java/com/acooldog/toolbox/RouteCreateActivity.java:557]
```

证据见 [app/src/main/java/com/acooldog/toolbox/HomeActivity.kt:56](../app/src/main/java/com/acooldog/toolbox/HomeActivity.kt:67) 和 [app/src/main/java/com/acooldog/toolbox/RouteCreateActivity.java:145](../app/src/main/java/com/acooldog/toolbox/RouteCreateActivity.java:170)。

### 3.2 点击地图保存路线

```text
onMapClick [app/src/main/java/com/acooldog/toolbox/RouteCreateActivity.java:228]
  -> buildRoutePoint [app/src/main/java/com/acooldog/toolbox/RouteCreateActivity.java:984]
  -> MapUtils.bd2wgs [app/src/main/java/com/acooldog/toolbox/utils/MapUtils.java:17]
  -> RouteCreateViewModel.addPoint [app/src/main/java/com/acooldog/toolbox/route/presentation/RouteCreateViewModel.java:41]
  -> routePoints.setValue [app/src/main/java/com/acooldog/toolbox/route/presentation/RouteCreateViewModel.java:47]
  -> observeRoutePoints [app/src/main/java/com/acooldog/toolbox/RouteCreateActivity.java:557]
  -> drawRoute [app/src/main/java/com/acooldog/toolbox/RouteCreateActivity.java:602]
用户保存表单
  -> showSaveDialog [app/src/main/java/com/acooldog/toolbox/RouteCreateActivity.java:1073]
  -> RouteCreateViewModel.saveRoute [app/src/main/java/com/acooldog/toolbox/route/presentation/RouteCreateViewModel.java:120]
  -> SaveRouteUseCase.execute [app/src/main/java/com/acooldog/toolbox/route/domain/usecase/SaveRouteUseCase.java:18]
  -> FileRouteRepository.saveRoute [app/src/main/java/com/acooldog/toolbox/route/data/FileRouteRepository.java:77]
  -> RouteJsonCodec.encode [app/src/main/java/com/acooldog/toolbox/route/data/RouteJsonCodec.java:28]
  -> writeText [app/src/main/java/com/acooldog/toolbox/route/data/FileRouteRepository.java:177]
```

证据见 [app/src/main/java/com/acooldog/toolbox/RouteCreateActivity.java:228](../app/src/main/java/com/acooldog/toolbox/RouteCreateActivity.java:261)、[app/src/main/java/com/acooldog/toolbox/route/presentation/RouteCreateViewModel.java:37](../app/src/main/java/com/acooldog/toolbox/route/presentation/RouteCreateViewModel.java:48) 和 [app/src/main/java/com/acooldog/toolbox/route/presentation/RouteCreateViewModel.java:120](../app/src/main/java/com/acooldog/toolbox/route/presentation/RouteCreateViewModel.java:129)。

### 3.3 路线库导入

```text
importLauncher [app/src/main/java/com/acooldog/toolbox/RouteActivity.kt:24]
  -> RouteListViewModel.importRoute [app/src/main/java/com/acooldog/toolbox/route/presentation/RouteListViewModel.java:60]
  -> execute [app/src/main/java/com/acooldog/toolbox/route/presentation/RouteListViewModel.java:114]
  -> importSingle / ContentResolver [app/src/main/java/com/acooldog/toolbox/route/presentation/RouteListViewModel.java:99]
  -> ImportRouteUseCase.execute [app/src/main/java/com/acooldog/toolbox/route/domain/usecase/ImportRouteUseCase.java:16]
  -> FileRouteRepository.importRoute [app/src/main/java/com/acooldog/toolbox/route/data/FileRouteRepository.java:122]
  -> readText 限制 8 MiB [app/src/main/java/com/acooldog/toolbox/route/data/FileRouteRepository.java:164]
  -> RouteJsonCodec.decode [app/src/main/java/com/acooldog/toolbox/route/data/RouteJsonCodec.java:45]
  -> 至少两个点校验 [app/src/main/java/com/acooldog/toolbox/route/data/FileRouteRepository.java:133]
  -> writeText [app/src/main/java/com/acooldog/toolbox/route/data/FileRouteRepository.java:177]
  -> getRoutes / mainHandler 发布结果 [app/src/main/java/com/acooldog/toolbox/route/presentation/RouteListViewModel.java:127]
```

证据见 [app/src/main/java/com/acooldog/toolbox/RouteActivity.kt:24](../app/src/main/java/com/acooldog/toolbox/RouteActivity.kt:34)、[app/src/main/java/com/acooldog/toolbox/route/presentation/RouteListViewModel.java:60](../app/src/main/java/com/acooldog/toolbox/route/presentation/RouteListViewModel.java:111) 和 [app/src/main/java/com/acooldog/toolbox/route/data/FileRouteRepository.java:122](../app/src/main/java/com/acooldog/toolbox/route/data/FileRouteRepository.java:137)。

### 3.4 启动普通路线模拟

```text
RouteRunActivity.onCreate [app/src/main/java/com/acooldog/toolbox/RouteRunActivity.java:281]
  -> loadRoutes [app/src/main/java/com/acooldog/toolbox/RouteRunActivity.java:506]
  -> RouteRunViewModel.refreshRoutes [app/src/main/java/com/acooldog/toolbox/route/presentation/RouteRunViewModel.java:154]
  -> selectRouteById [app/src/main/java/com/acooldog/toolbox/route/presentation/RouteRunViewModel.java:164]
     或 restoreLastRouteSelection [app/src/main/java/com/acooldog/toolbox/RouteRunActivity.java:3765]
用户点击开始
  -> toggleSimulation [app/src/main/java/com/acooldog/toolbox/RouteRunActivity.java:879]
  -> ensureSimulationReady [app/src/main/java/com/acooldog/toolbox/RouteRunActivity.java:947]
  -> buildSimulationConfig [app/src/main/java/com/acooldog/toolbox/RouteRunActivity.java:1725]
  -> ensureServiceStarted / startForegroundService / bindService [app/src/main/java/com/acooldog/toolbox/RouteRunActivity.java:975]
  -> RouteRunViewModel.startSimulation [app/src/main/java/com/acooldog/toolbox/route/presentation/RouteRunViewModel.java:181]
  -> prepareSimulation [app/src/main/java/com/acooldog/toolbox/route/presentation/RouteRunViewModel.java:304]
  -> CreateRouteSimulationEngineUseCase.execute [app/src/main/java/com/acooldog/toolbox/route/domain/usecase/CreateRouteSimulationEngineUseCase.java:8]
  -> simulationRunnable.run [app/src/main/java/com/acooldog/toolbox/route/presentation/RouteRunViewModel.java:41]
  -> advanceSimulationOnceAndGetFrame [app/src/main/java/com/acooldog/toolbox/route/presentation/RouteRunViewModel.java:192]
  -> engine.next [app/src/main/java/com/acooldog/toolbox/route/domain/service/RouteSimulationEngine.java:75]
  -> ServiceGateway.pushLocation [app/src/main/java/com/acooldog/toolbox/RouteRunActivity.java:3779]
  -> ServiceGoBinder.setMotion [app/src/main/java/com/acooldog/toolbox/service/ServiceGo.java:472]
```

证据见 [app/src/main/java/com/acooldog/toolbox/RouteRunActivity.java:281](../app/src/main/java/com/acooldog/toolbox/RouteRunActivity.java:364)、[app/src/main/java/com/acooldog/toolbox/RouteRunActivity.java:879](../app/src/main/java/com/acooldog/toolbox/RouteRunActivity.java:921)、[app/src/main/java/com/acooldog/toolbox/RouteRunActivity.java:975](../app/src/main/java/com/acooldog/toolbox/RouteRunActivity.java:986) 和 [app/src/main/java/com/acooldog/toolbox/route/presentation/RouteRunViewModel.java:304](../app/src/main/java/com/acooldog/toolbox/route/presentation/RouteRunViewModel.java:322)。

### 3.5 切换或排队下一条路线

```text
RunPanel.onSwitchRoute [app/src/main/java/com/acooldog/toolbox/ui/RunPanel.kt:440]
  -> switchSimulationRouteFromPicker [app/src/main/java/com/acooldog/toolbox/RouteRunActivity.java:540]
  -> RouteRunViewModel.switchSimulationRoute [app/src/main/java/com/acooldog/toolbox/route/presentation/RouteRunViewModel.java:106]
  -> RouteSimulationEngine.switchRoute [app/src/main/java/com/acooldog/toolbox/route/domain/service/RouteSimulationEngine.java:212]
  -> findNearestEntry [app/src/main/java/com/acooldog/toolbox/route/domain/service/RouteSimulationEngine.java:338]
  -> 距离大于 1m 时 RouteTransitionPath.build [app/src/main/java/com/acooldog/toolbox/route/domain/service/RouteTransitionPath.java:42]
  -> nextTransitionFrame [app/src/main/java/com/acooldog/toolbox/route/domain/service/RouteSimulationEngine.java:138]

RunPanel.onEnqueueRoute [app/src/main/java/com/acooldog/toolbox/ui/RunPanel.kt:451]
  -> enqueueSimulationRouteFromPicker [app/src/main/java/com/acooldog/toolbox/RouteRunActivity.java:549]
  -> RouteRunViewModel.enqueueSimulationRoute [app/src/main/java/com/acooldog/toolbox/route/presentation/RouteRunViewModel.java:116]
  -> RouteSimulationEngine.enqueueRoute [app/src/main/java/com/acooldog/toolbox/route/domain/service/RouteSimulationEngine.java:279]
  -> 当前路线全部循环结束时 advanceSegment [app/src/main/java/com/acooldog/toolbox/route/domain/service/RouteSimulationEngine.java:451]
  -> next 内处理 pendingAutoSwitchRoute [app/src/main/java/com/acooldog/toolbox/route/domain/service/RouteSimulationEngine.java:128]
```

证据见 [app/src/main/java/com/acooldog/toolbox/RouteRunActivity.java:518](../app/src/main/java/com/acooldog/toolbox/RouteRunActivity.java:557)、[app/src/main/java/com/acooldog/toolbox/route/presentation/RouteRunViewModel.java:102](../app/src/main/java/com/acooldog/toolbox/route/presentation/RouteRunViewModel.java:130) 和 [app/src/main/java/com/acooldog/toolbox/route/domain/service/RouteSimulationEngine.java:75](../app/src/main/java/com/acooldog/toolbox/route/domain/service/RouteSimulationEngine.java:135)。

### 3.6 模拟完成和提醒

```text
RouteSimulationEngine.next 输出完成帧 [app/src/main/java/com/acooldog/toolbox/route/domain/service/RouteSimulationEngine.java:134]
  -> RouteRunViewModel.simulationCompletedEvent [app/src/main/java/com/acooldog/toolbox/route/presentation/RouteRunViewModel.java:213]
  -> RouteRunActivity observer / setRouteCompletionPending [app/src/main/java/com/acooldog/toolbox/RouteRunActivity.java:491]
  -> Lifecycle 不在 RESUMED 时请求 bringRouteRunToFrontForCompletion [app/src/main/java/com/acooldog/toolbox/RouteRunActivity.java:499]
  -> showPendingCompletionNoticeIfPossible [app/src/main/java/com/acooldog/toolbox/RouteRunActivity.java:3199]
  -> showCompletionOverlay [app/src/main/java/com/acooldog/toolbox/RouteRunActivity.java:3214]
  -> startCompletionReminder [app/src/main/java/com/acooldog/toolbox/RouteRunActivity.java:3697]
  -> replayCompletionReminder / startCompletionVibration [app/src/main/java/com/acooldog/toolbox/RouteRunActivity.java:3706]
  -> 用户确认 acknowledgeCompletionNotice [app/src/main/java/com/acooldog/toolbox/RouteRunActivity.java:3226]
```

证据见 [app/src/main/java/com/acooldog/toolbox/RouteRunActivity.java:491](../app/src/main/java/com/acooldog/toolbox/RouteRunActivity.java:503) 和 [app/src/main/java/com/acooldog/toolbox/RouteRunActivity.java:3697](../app/src/main/java/com/acooldog/toolbox/RouteRunActivity.java:3737)。

### 3.7 共享路线下载与可达性

```text
loadSharedRoutes（当前无调用方）[app/src/main/java/com/acooldog/toolbox/RouteRunActivity.java:572]
  -> ShareModule.from [app/src/main/java/com/acooldog/toolbox/share/presentation/ShareModule.java:18]
  -> ShareApiClient.getSharedRoutes [app/src/main/java/com/acooldog/toolbox/share/data/ShareApiClient.java:82]
  -> parseSharedRouteSummary [app/src/main/java/com/acooldog/toolbox/share/data/ShareApiClient.java:473]
  -> showSharedRoutePicker [app/src/main/java/com/acooldog/toolbox/RouteRunActivity.java:590]
  -> 普通路线 downloadSharedRoute [app/src/main/java/com/acooldog/toolbox/RouteRunActivity.java:634]
       -> getSharedRoute [app/src/main/java/com/acooldog/toolbox/share/data/ShareApiClient.java:95]
       -> SharedRoutePayload.toShareInfo [app/src/main/java/com/acooldog/toolbox/share/domain/model/SharedRoutePayload.java:45]
       -> RouteRunViewModel.saveRoute [app/src/main/java/com/acooldog/toolbox/route/presentation/RouteRunViewModel.java:174]
  -> 隐私路线 loadSharedRouteForSimulation [app/src/main/java/com/acooldog/toolbox/RouteRunActivity.java:653]
       -> getSharedRoute [app/src/main/java/com/acooldog/toolbox/share/data/ShareApiClient.java:95]
       -> 构造内存 RouteDefinition [app/src/main/java/com/acooldog/toolbox/RouteRunActivity.java:671]
       -> viewModel.selectRoute [app/src/main/java/com/acooldog/toolbox/route/presentation/RouteRunViewModel.java:158]
       -> updatePrivacyMask [app/src/main/java/com/acooldog/toolbox/RouteRunActivity.java:1586]
```

上述共享列表链的起点 `loadSharedRoutes()` 只有定义。`onCreate` 处理 `EXTRA_SHARED_ROUTE_ID` 的分支可以直接调用预览，但仓库内没有赋值该 extra 的调用方。预览保存在内存中，`file` 字段仅携带 cache 路径。绘制页停止记录后的中立按钮可以进入 `showShareDetailDialog()` 并上传路线。运行页普通下载方法在共享选择器内部有调用，选择器依赖未接通的列表入口。证据见 [app/src/main/java/com/acooldog/toolbox/RouteRunActivity.java:351](../app/src/main/java/com/acooldog/toolbox/RouteRunActivity.java:351)、[app/src/main/java/com/acooldog/toolbox/RouteRunActivity.java:612](../app/src/main/java/com/acooldog/toolbox/RouteRunActivity.java:612)、[app/src/main/java/com/acooldog/toolbox/RouteRunActivity.java:671](../app/src/main/java/com/acooldog/toolbox/RouteRunActivity.java:671) 和 [app/src/main/java/com/acooldog/toolbox/RouteCreateActivity.java:701](../app/src/main/java/com/acooldog/toolbox/RouteCreateActivity.java:701)。

### 3.8 NFC 发送实现与可达性

```text
simulateCampusRunEntry（当前无调用方）[app/src/main/java/com/acooldog/toolbox/RouteRunActivity.java:720]
  -> SimulationPrefsStore.getNfcUrl/getNfcPackageName [app/src/main/java/com/acooldog/toolbox/config/SimulationPrefsStore.java:316]
  -> applyNfcConfigAndQueue [app/src/main/java/com/acooldog/toolbox/RouteRunActivity.java:836]
  -> queuePendingSimulationNfcPayload [app/src/main/java/com/acooldog/toolbox/RouteRunActivity.java:865]
模拟开始或真实联动开始
  -> dispatchPendingSimulationNfcPayloadIfNeeded [app/src/main/java/com/acooldog/toolbox/RouteRunActivity.java:870]
  -> dispatchNfcPayload [app/src/main/java/com/acooldog/toolbox/RouteRunActivity.java:848]
  -> SendNfcPayloadUseCase.send [app/src/main/java/com/acooldog/toolbox/nfc/domain/SendNfcPayloadUseCase.java:12]
  -> AndroidNfcPayloadDispatcher.dispatch [app/src/main/java/com/acooldog/toolbox/nfc/data/AndroidNfcPayloadDispatcher.java:18]
  -> createNdefIntent 或 dispatchViewFallback [app/src/main/java/com/acooldog/toolbox/nfc/data/AndroidNfcPayloadDispatcher.java:30]
```

上述 payload 构造及排队逻辑存在，但 `simulateCampusRunEntry()` 当前没有 UI 回调调用方；因此整条校园跑 NFC 配置流程不是已接通的用户流程。`dispatchNfcPayload()` 有调用方关系，但现有调用点都属于未接通的校园跑延迟路径。`AndroidNfcPayloadDispatcher` 的 NDEF 和 URL fallback 行为是已实现的平台适配。外部 NDEF 读取同样只有 reader/parser/use case 实现，Manifest 没有相应 Activity 或 intent-filter，也没有 reader/use case 调用方。证据见 [app/src/main/java/com/acooldog/toolbox/RouteRunActivity.java:720](../app/src/main/java/com/acooldog/toolbox/RouteRunActivity.java:728)、[app/src/main/java/com/acooldog/toolbox/RouteRunActivity.java:848](../app/src/main/java/com/acooldog/toolbox/RouteRunActivity.java:862)、[app/src/main/java/com/acooldog/toolbox/RouteRunActivity.java:870](../app/src/main/java/com/acooldog/toolbox/RouteRunActivity.java:877)、[app/src/main/java/com/acooldog/toolbox/nfc/data/AndroidNfcPayloadDispatcher.java:18](../app/src/main/java/com/acooldog/toolbox/nfc/data/AndroidNfcPayloadDispatcher.java:69)、[app/src/main/java/com/acooldog/toolbox/nfc/domain/ReadNfcPayloadUseCase.java:5](../app/src/main/java/com/acooldog/toolbox/nfc/domain/ReadNfcPayloadUseCase.java:17) 和 [app/src/main/AndroidManifest.xml:68](../app/src/main/AndroidManifest.xml:108)。


### 3.9 神秘功能自动平滑切线

```text
启动模拟
  -> MysteryRuntimeController.onSimulationStarting
  -> 请求 MediaProjection 授权
  -> 启动 MysteryScreenMonitorService
  -> 低频裁剪 + MysteryFrameDiffFilter + ML Kit OCR
  -> MysteryMonitorBridge 回主线程
  -> CheckpointTextParser.parse
  -> MysteryAutoSwitchStateMachine.onSnapshot
  -> RouteRunViewModel.switchSimulationRoute
     （命中打卡点切向目标路线；变为“已打卡”或出现“待分配”自动平滑切回初始路线）
```

### 3.10 配置导出与导入

```text
设置页 → 导出配置 → SAF 选择保存位置
  -> BackupCoordinator 后台读取两套偏好与路线原始文本
  -> BackupService / BackupEnvelopeCodec 生成信封 → SAF 写入 → Toast 汇总

设置页 → 导入配置 → SAF 选文件
  -> BackupCoordinator 后台读取信封并全量预检路线与设置类型
  -> 红色弹窗确认
  -> FileRouteRepository 原子写入路线原始文本
  -> BackupSettingsStores 对两套偏好分别执行 commit()
  -> 回主线程刷新 UI → Toast 汇总
```

## 4. 数据流与存储格式

### 4.1 路线 JSON

当前写入格式是缩进 JSON 对象。

```json
{
  "version": 1,
  "name": "路线名称",
  "createdAt": 0,
  "updatedAt": 0,
  "share": {
    "shareId": "服务端 ID",
    "shared": true,
    "privacyMode": false,
    "downloadedFromShared": false,
    "sharedAt": 0
  },
  "points": [
    {
      "bdLongitude": 0,
      "bdLatitude": 0,
      "wgsLongitude": 0,
      "wgsLatitude": 0,
      "altitude": 55
    }
  ]
}
```

上例的 `share` 是可选字段，仅当路线已共享或启用隐私模式时写入；普通未共享路线会省略该对象。字段和值由 [app/src/main/java/com/acooldog/toolbox/route/data/RouteJsonCodec.java:28](../app/src/main/java/com/acooldog/toolbox/route/data/RouteJsonCodec.java:43) 和 [app/src/main/java/com/acooldog/toolbox/route/data/RoutePointJsonCodec.java:9](../app/src/main/java/com/acooldog/toolbox/route/data/RoutePointJsonCodec.java:26) 确定。解析还兼容顶层数组、`bdLng`、`bdLat`、`longitude`、`latitude`、`gpsLongitude`、`gpsLatitude` 等历史字段名。见 [app/src/main/java/com/acooldog/toolbox/route/data/RouteJsonCodec.java:45](../app/src/main/java/com/acooldog/toolbox/route/data/RouteJsonCodec.java:61) 和 [app/src/main/java/com/acooldog/toolbox/route/data/RoutePointJsonCodec.java:29](../app/src/main/java/com/acooldog/toolbox/route/data/RoutePointJsonCodec.java:49)。

### 4.2 文件和 Android 偏好

| 数据 | 存储位置 | 写入入口 | 读取入口 |
|---|---|---|---|
| 本地路线 | `getExternalFilesDir("routes")` 或 `filesDir/routes` | `FileRouteRepository.writeText` | `FileRouteRepository.getRoutes/readRoute` |
| 模拟参数 | SharedPreferences `simulation_prefs_store` | `SimulationPrefsStore.save*` | `SimulationPrefsStore.get*` |
| NFC 配置列表 | `simulation_prefs_store` 中的 `nfc_saved_configs` JSON 字符串 | `persistSavedNfcConfigs` | `getSavedNfcConfigs` |
| 神秘功能配置 | `simulation_prefs_store` 中的 `route_mystery_enabled`（总开关）、`route_mystery_entry_policy`（入口策略，默认 `nearest_point`）、`route_mystery_mappings_json`（打卡点→路线映射 JSON 数组） | `MysteryPrefsBridge` 写入 `SimulationPrefsStore` | `MysteryPrefsBridge` 读取 `SimulationPrefsStore` |
| 内部账号 | SharedPreferences `internal_auth_store` | `InternalAuthStore.saveSession` | `getToken/getProfile` |
| 自动更新状态 | 默认 SharedPreferences | `HomeActivity` 直接 `putLong/putString` | `HomeActivity` 直接读取 |
| 隐私路线预览 | 仅内存中的 `RouteDefinition`；其 `file` 字段指向 `cacheDir/shared_preview_{id}.route.json`，当前方法不写该文件 | `RouteRunActivity.loadSharedRouteForSimulation` | 当前 Activity 内存中的 `RouteDefinition` |
| 日志 | `getExternalFilesDir("Logs")/跑都不跑.log` | `GoApplication.initXlog` | 未发现业务读取；其中含神秘功能 `[Mystery]` 诊断日志 |

日志路径和清理策略见 [app/src/main/java/com/acooldog/toolbox/GoApplication.java:51](../app/src/main/java/com/acooldog/toolbox/GoApplication.java:81)。FileProvider 只暴露 `files/routes` 和 `external-files/routes`，见 [app/src/main/res/xml/provider_paths.xml:1](../app/src/main/res/xml/provider_paths.xml:4)。

### 4.3 位置数据流

```text
路线文件 / 地图点
  -> RoutePoint BD-09 + WGS
  -> RouteSimulationEngine
  -> SimulationFrame
  -> ServiceGateway 使用 WGS 推送
  -> ServiceGo 保存当前点
  -> createLocation
  -> GPS mock provider
  -> 可选 NETWORK mock provider
```

地图展示使用 BD-09，系统定位注入使用 WGS，服务收到的是 WGS。代码证据分别为 [app/src/main/java/com/acooldog/toolbox/RouteRunActivity.java:455](../app/src/main/java/com/acooldog/toolbox/RouteRunActivity.java:472)、[app/src/main/java/com/acooldog/toolbox/RouteRunActivity.java:3777](../app/src/main/java/com/acooldog/toolbox/RouteRunActivity.java:3787) 和 [app/src/main/java/com/acooldog/toolbox/service/ServiceGo.java:454](../app/src/main/java/com/acooldog/toolbox/service/ServiceGo.java:464)。

### 4.4 配置备份信封 JSON（version 1）

信封顶层包含 `version`（当前为 `1`）、`exportedAt`（导出时间）、`settings[]`（设置条目）和 `routes[]`（路线条目）。路线 JSON 以原始文本作为不透明字符串保存，导入通过仓储校验后按原文本写回，避免重新序列化改变内容。SAF 备份文件上限为 64 MiB。字段与兼容规则见 [docs/EXPORT_IMPORT_NOTES.md](EXPORT_IMPORT_NOTES.md)。

## 5. 构建、配置和运行方式

### 5.1 Gradle 结构

- 根项目名是 `RouteCore`，默认只包含 `:app`。见 [settings.gradle:1](../settings.gradle:1) 和 [settings.gradle:2](../settings.gradle:2)。
- 只有在传入 `-PenableLocalTestKits=true` 且目录存在时，才会加入 `algorithm-test-kit` 和 `sensor-test-engine`。当前工作区两个目录都不存在，因此本次调研未确认这两个模块的源码和接口。见 [settings.gradle:3](../settings.gradle:8)。
- Gradle Wrapper 使用 `gradle-8.14.3-bin.zip`。见 [gradle/wrapper/gradle-wrapper.properties:2](../gradle/wrapper/gradle-wrapper.properties:6)。
- Android Gradle Plugin 为 8.13.2，Kotlin Gradle Plugin 和 Compose Compiler Plugin 为 2.5.0。见 [build.gradle:12](../build.gradle:15)。

### 5.2 Android 构建参数

`app` 模块使用 compile SDK 37、target SDK 36、min SDK 28、Java/Kotlin 17，并只打包 `arm64-v8a`。见 [app/build.gradle:54](../app/build.gradle:68) 和 [app/build.gradle:111](../app/build.gradle:117)。

Release 开启 R8 压缩和资源收缩，Debug 只有在两个本地测试模块都存在时才启用 `ENABLE_ALGORITHM_TEST=true`。见 [app/build.gradle:79](../app/build.gradle:105)。

当前发布版本为 **`v3.1.0`（versionCode `30100`）**。`.github/workflows/ci.yml` 在 push/PR 到 `main` 及手动触发时执行 Debug/Release 构建和 JVM 单元测试，并上传 APK；签名与百度 AK 可通过可选 Secrets 注入，未配置时仍可完成编译验证。

神秘功能新增捆绑版离线中文 OCR 依赖 `com.google.mlkit:text-recognition-chinese:16.0.1`，本地 TFLite 模型随 APK 打包，无需 Google Play。

百度地图、百度安全码和共享后端 URL 的取值优先级是 `local.properties`、Gradle project property、环境变量，空值使用默认空字符串。见 [app/build.gradle:5](../app/build.gradle:5)。配置模板见 [local.properties.example:1](../local.properties.example:1)。调研时目录检查确认当前工作区缺少 `local.properties`、`signing.properties`、`algorithm-test-kit` 和 `sensor-test-engine`。

### 5.3 可执行命令

以下是根据 Android Gradle 插件配置列出的 PowerShell 构建和测试入口，CI 已按 `v3.1.0` 流程验证构建与 JVM 单元测试。

```text
.\gradlew.bat :app:assembleDebug
.\gradlew.bat :app:assembleRelease
.\gradlew.bat :app:testDebugUnitTest
.\gradlew.bat :app:assembleDebug -PenableLocalTestKits=true
```

调研过程记录由主会话提供。本次任务未运行构建、测试、APK 安装或真机模拟，运行结果待验证。构建配置读取逻辑支持本地属性、Gradle 属性及环境变量。见 [app/build.gradle:13](../app/build.gradle:13)。

## 6. 测试覆盖地图

当前 JVM 测试覆盖以下边界。

- 路线模拟速度、步频、动态强度、路径扰动、海拔扰动、更新路线和循环数更新。见 [app/src/test/java/com/acooldog/toolbox/route/domain/service/RouteSimulationEngineTest.java:17](../app/src/test/java/com/acooldog/toolbox/route/domain/service/RouteSimulationEngineTest.java:179)。
- 路线切换的连续性、最近点进入、首点进入、过渡路径、队列自动切换、低速过渡、海拔桥接和无效路线。见 [app/src/test/java/com/acooldog/toolbox/route/domain/service/RouteSimulationEngineSwitchTest.java:18](../app/src/test/java/com/acooldog/toolbox/route/domain/service/RouteSimulationEngineSwitchTest.java:325)。
- 路线 JSON 文件的重复命名、重命名、导入、非法坐标、8 MiB 限制、路径穿越和符号链接。`failedReplacementPreservesOriginalAndCleansTemporaryFiles` 测试使用超长路线名触发写入大小限制，并未直接模拟文件系统原子移动失败。见 [app/src/test/java/com/acooldog/toolbox/route/data/FileRouteRepositoryTest.java:18](../app/src/test/java/com/acooldog/toolbox/route/data/FileRouteRepositoryTest.java:132) 和 [app/src/test/java/com/acooldog/toolbox/route/data/FileRouteRepositoryTest.java:112](../app/src/test/java/com/acooldog/toolbox/route/data/FileRouteRepositoryTest.java:120)。
- 路线编辑算法的均匀插点、直角平滑、投影插点和关键点保护。见 [app/src/test/java/com/acooldog/toolbox/route/domain/service/RouteEditUtilsTest.java:13](../app/src/test/java/com/acooldog/toolbox/route/domain/service/RouteEditUtilsTest.java:85)。
- 更新检查的版本比较、回退 manifest、可信下载地址和 24 小时节流。见 [app/src/test/java/com/acooldog/toolbox/update/GiteeReleaseCheckerTest.java:10](../app/src/test/java/com/acooldog/toolbox/update/GiteeReleaseCheckerTest.java:46) 和 [app/src/test/java/com/acooldog/toolbox/update/UpdateCheckPolicyTest.java:6](../app/src/test/java/com/acooldog/toolbox/update/UpdateCheckPolicyTest.java:18)。
- 神秘功能领域层：`app/src/test/java/com/acooldog/toolbox/mystery/domain/` 下的 `CheckpointTextParserTest`、`MysteryAutoSwitchStateMachineTest`、`MysteryDomainModelsTest` 三个 JVM 单元测试类。
- `BackupEnvelopeCodecTest` 覆盖信封编解码和路线原始文本往返，`BackupServiceTest` 覆盖导入全量预检，`FileRouteRepositoryTest` 覆盖路线原始文本读写、ID 枚举和写入前预检。

未发现覆盖 `ServiceGo`、`RouteRunActivity`、`RouteCreateActivity`、NFC Android Intent、共享 API 真正网络交互、悬浮窗和 Compose UI 的自动化测试。`MysteryScreenMonitorService` 与神秘功能运行时控制器同样无自动化测试，但已通过真机验证。`SettingsActivity` / `BackupCoordinator` 的 SAF 交互已通过真机验证，尚无自动化测试。当前总计 11 个测试类、155 个 JVM 单元测试用例（已由 CI 验证）。

## 7. 风险与改进点

以下项目是从源码结构或调用关系直接发现的问题线索。它们没有在本次任务中修改。

### 7.1 运行服务生命周期

`RouteRunActivity.onDestroy` 会停止 ViewModel 模拟并解绑服务，但未调用 `stopService`。`ServiceGo` 自身返回 `START_STICKY`，在服务继续存活或被系统重启时可能继续注入最后一个位置。证据见 [app/src/main/java/com/acooldog/toolbox/RouteRunActivity.java:403](../app/src/main/java/com/acooldog/toolbox/RouteRunActivity.java:420)、[app/src/main/java/com/acooldog/toolbox/service/ServiceGo.java:112](../app/src/main/java/com/acooldog/toolbox/service/ServiceGo.java:123) 和 [app/src/main/java/com/acooldog/toolbox/service/ServiceGo.java:217](../app/src/main/java/com/acooldog/toolbox/service/ServiceGo.java:228)。是否属于产品设计需要真机验证。

### 7.2 暂停后的定位行为

`RouteRunViewModel.pauseSimulation` 清除位置网关和 tick 回调，但没有停止 `ServiceGo`。服务线程仍以自己的 `updateIntervalMillis` 周期注入当前保存的位置，因此暂停表现为位置保持，服务资源仍然存在。见 [app/src/main/java/com/acooldog/toolbox/route/presentation/RouteRunViewModel.java:225](../app/src/main/java/com/acooldog/toolbox/route/presentation/RouteRunViewModel.java:230) 和 [app/src/main/java/com/acooldog/toolbox/service/ServiceGo.java:217](../app/src/main/java/com/acooldog/toolbox/service/ServiceGo.java:228)。

### 7.3 实时编辑的持久化边界

运行页实时编辑会更新引擎和当前页面内存对象，但没有发现 `persistRouteEdits` 的调用方。退出运行页或重新读取路线库后，源码证据不足以证明编辑结果会保留。相关入口见 [app/src/main/java/com/acooldog/toolbox/route/presentation/RouteRunViewModel.java:264](../app/src/main/java/com/acooldog/toolbox/route/presentation/RouteRunViewModel.java:270) 和 [app/src/main/java/com/acooldog/toolbox/RouteRunActivity.java:1020](../app/src/main/java/com/acooldog/toolbox/RouteRunActivity.java:1049)。

### 7.4 单体 Activity 的职责密度

`RouteRunActivity` 同时包含地图绘制、路线切换、共享网络、NFC 配置逻辑、模拟配置解析、步数联动、完成提醒、悬浮窗和大量对话框。文件约 4115 行。主要方法可在 [app/src/main/java/com/acooldog/toolbox/RouteRunActivity.java:572](../app/src/main/java/com/acooldog/toolbox/RouteRunActivity.java:572)、[app/src/main/java/com/acooldog/toolbox/RouteRunActivity.java:879](../app/src/main/java/com/acooldog/toolbox/RouteRunActivity.java:879)、[app/src/main/java/com/acooldog/toolbox/RouteRunActivity.java:1816](../app/src/main/java/com/acooldog/toolbox/RouteRunActivity.java:1816)、[app/src/main/java/com/acooldog/toolbox/RouteRunActivity.java:1995](../app/src/main/java/com/acooldog/toolbox/RouteRunActivity.java:1995) 和 [app/src/main/java/com/acooldog/toolbox/RouteRunActivity.java:3233](../app/src/main/java/com/acooldog/toolbox/RouteRunActivity.java:3233) 查找；其中部分方法没有已接通调用方。后续拆分时，可优先评估共享网络、NFC 配置、悬浮窗和设置表单职责。

### 7.5 存储实现并存

设置页面使用默认 SharedPreferences 的字符串 key，路线模拟页面使用 `SimulationPrefsStore` 的专用 SharedPreferences。两个页面都叫设置，但没有共享的配置模型或统一存储入口。证据见 [app/src/main/java/com/acooldog/toolbox/ui/SettingsScreen.kt:31](../app/src/main/java/com/acooldog/toolbox/ui/SettingsScreen.kt:31) 和 [app/src/main/java/com/acooldog/toolbox/config/SimulationPrefsStore.java:65](../app/src/main/java/com/acooldog/toolbox/config/SimulationPrefsStore.java:65)。

### 7.6 未接通或未确认的源码能力

- `ReadNfcPayloadUseCase`、`AndroidNfcPayloadReader` 有完整实现，但没有发现 Android Activity 的调用入口。
- 账号资料存储和账号客户端接口已有实现；运行页会读取已存 token 上传共享模拟配置，但仓库没有登录 Activity 或登录 API 调用方。使用提示与 Word 导入接口也没有发现页面调用方。
- `loadSharedRoutes()` 和 `simulateCampusRunEntry()` 仅有方法定义，当前无页面回调调用方。共享模拟配置下载和上传则有运行页设置按钮入口。
- `RouteFloatingMiniMapView` 和旧 `NmeaGenerator` 有实现，但没有发现调用方。
- `MAPS_SAFE_CODE` 被构建进 `BuildConfig`，本次源码检索未发现运行时代码读取它。见 [app/build.gradle:75](../app/build.gradle:77)。
- `app/src/main/res/values/strings_frontend_updates.xml` 中的操作说明包含历史功能描述，不能作为当前可达性的证据。实际可达性以 Manifest 和 Java/Kotlin 调用方为准。

## 8. 按故障现象定位文件

| 故障现象 | 首先阅读 | 接着阅读 |
|---|---|---|
| 首页打不开或百度地图初始化失败 | `GoApplication.java`、`AndroidManifest.xml` | `app/build.gradle`、`HomeActivity.kt` |
| 首页提示没有模拟位置权限 | `HomeActivity.kt` | `GoUtils.java`、`MockLocationPermissionManager.java` |
| 地图点位坐标偏移 | `RouteCreateActivity.java`、`RouteRunActivity.java` | `MapUtils.java`、`RoutePointJsonCodec.java` |
| 绘制点不能撤销或重做 | `RouteCreateViewModel.java` | `RouteCreateActivity.java`、`RouteEditUtils.java` |
| POI 搜索无结果 | `RouteCreateActivity.java` 的 `initSearch/requestPoiSearch` | `activity_route_create.xml`、`CreatePanel.kt` |
| 路线保存失败或导入失败 | `FileRouteRepository.java` | `RouteJsonCodec.java`、`RoutePointJsonCodec.java`、`RouteListViewModel.java` |
| 路线文件被覆盖或无法重命名 | `FileRouteRepository.java` | `FileRouteRepositoryTest.java` |
| 模拟速度不对 | `RouteRunActivity.java` 的 `buildSimulationConfig` | `RouteSimulationConfig.java`、`RouteSimulationEngine.java` |
| 步频模式速度不对 | `RouteSimulationEngine.java` 的 `resolveCadenceSpeedMetersPerSecond` | `RouteSimulationEngineTest.java` |
| 路线切换瞬移 | `RouteSimulationEngine.java` | `RouteTransitionPath.java`、`RouteSimulationEngineSwitchTest.java` |
| 模拟 marker 不动但引擎在跑 | `RouteRunViewModel.java` | `RouteRunActivity.java` 的 `simulationFrame` observer |
| Android 系统位置不更新 | `RouteRunActivity.java` 的 `ServiceGateway` | `ServiceGo.java`、`MockLocationPermissionManager.java` |
| GPS/NMEA 数据异常 | `ServiceGo.java`、`NmeaInjector.java` | `CompleteNmeaGenerator.java`、`NmeaUtils.java` |
| 暂停后仍占用定位或位置持续注入 | `RouteRunViewModel.java`、`RouteRunActivity.java:onDestroy` | `ServiceGo.java` |
| 完成后没有提示 | `RouteRunViewModel.java` 的完成事件 | `RouteRunActivity.java` 的完成 observer、`SimulationPrefsStore.java` |
| 悬浮窗不出现 | `RouteRunActivity.java` 的 `maybeShowFloatingWindow` | `SimulationPrefsStore.java`、`AndroidManifest.xml`、`GoUtils.java` |
| 实时编辑后路线丢失 | `RouteRunActivity.java` 的 live edit 方法 | `RouteRunViewModel.persistRouteEdits`、`FileRouteRepository.java` |
| 绘制页共享上传失败 | `ShareApiClient.java` | `ShareModule.java`、`RouteCreateActivity.java` |
| 运行页共享路线列表不可用 | `RouteRunActivity.loadSharedRoutes` | `RunPanel.kt` 回调绑定、Manifest 与 Intent extra 调用方 |
| 隐私路线地图被遮罩 | `RouteShareInfo.java` | `RouteRunActivity.java`、`RunPanel.kt` |
| NFC 模拟没有跳转 | `AndroidNfcPayloadDispatcher.java` | `SendNfcPayloadUseCase.java`、`RouteRunActivity.java` |
| NFC 标签没有自动读取 | `AndroidNfcPayloadReader.java`、`ReadNfcPayloadUseCase.java` | `AndroidManifest.xml`、全仓库调用检索 |
| 更新检查异常 | `HomeActivity.kt` | `GiteeReleaseChecker.java`、`UpdateCheckPolicy.java`、`update.json` |
| Release 构建失败 | `app/build.gradle` | `local.properties.example`、`signing.properties.example`、Gradle Wrapper |
| 神秘功能不自动切线或 OCR 识别异常 | 参数弹窗“运行诊断”面板、XLog `[Mystery]` 日志、`MysteryScreenMonitorService.java` | `CheckpointTextParser.java`、`MysteryAutoSwitchStateMachine.java`、`MysteryRuntimeController.java` |
| 设置页导出/导入失败或导入后未刷新 | `SettingsActivity.kt`、`SettingsScreen.kt`、`BackupCoordinator.java` | `BackupService.java`、`BackupEnvelopeCodec.java`、`BackupSettingsStores.java`、`FileRouteRepository.java` |

## 9. 调研结论边界

已从源码确认的主链是“路线点产生 → 本地 JSON 存储 → 路线库读取 → 模拟引擎生成帧 → ViewModel 推送 WGS 位置 → ServiceGo 注入 Android GPS/NETWORK 测试 provider”。绘制页路线共享上传、运行页共享模拟配置操作有 UI 调用链。NFC dispatcher 已实现，但没有已接通的校园跑 NFC 页面入口；运行页共享路线列表也只有实现，没有已接通的页面调用方。

以下事项本次未确认。

- 实际后端 API 的服务端实现、鉴权策略和返回数据全量约束。
- 百度地图 AK、安全码、签名证书和真实设备权限是否配置正确。
- Android 不同版本上 `LocationManager` 测试 provider、后台定位和悬浮窗的真机表现。
- 当前代码的完整 Gradle 编译结果，因为本次任务没有执行构建。

