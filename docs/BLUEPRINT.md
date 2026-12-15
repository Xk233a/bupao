# 不跑（RouteCore）架构蓝图

## 0. 阅读说明

本蓝图以 Git 提交 `2fe75a9` 为基线，核对日期为 2026-12-15。应用版本为 `v3.2.0`（`versionCode 30200`），源码引用按文件路径和符号定位，验证记录见 §6。 [app/build.gradle](../app/build.gradle)

## 1. 项目定位与总体架构

### 1.1 项目做什么

本项目是 Android 路线模拟工具。用户可在百度地图绘制或记录路线，将路线保存到本地，由运行页模拟引擎逐帧生成位置，再通过前台服务注入 Android 测试定位 provider。应用启动及页面入口由 [AndroidManifest.xml](../app/src/main/AndroidManifest.xml) 注册。

- [GoApplication.onCreate()](../app/src/main/java/com/acooldog/toolbox/GoApplication.java) 初始化日志、百度地图与定位 SDK，并将百度地图坐标类型设为 BD-09。
- [MainActivity.onCreate()](../app/src/main/java/com/acooldog/toolbox/MainActivity.kt) 是 Launcher。主界面用 Mochi Compose 组织首页、路线库、设置和关于页。首页入口可启动绘制页、模拟页或切换路线库标签。
- [RouteCreateActivity.onCreate()](../app/src/main/java/com/acooldog/toolbox/RouteCreateActivity.java) 承载路线绘制、记录和持久编辑。页面主体使用 XML 布局，工具面板由 Compose 承载。
- [RouteRunActivity.onCreate()](../app/src/main/java/com/acooldog/toolbox/RouteRunActivity.java) 承载路线模拟。地图使用百度地图 View，运行控制面板由 Compose 承载。
- [ServiceGo](../app/src/main/java/com/acooldog/toolbox/service/ServiceGo.java) 是位置注入前台服务，Manifest 声明其前台类型为 location。
- [MysteryScreenMonitorService](../app/src/main/java/com/acooldog/toolbox/mystery/service/MysteryScreenMonitorService.java) 是独立的录屏与 OCR 前台服务，Manifest 声明其类型为 mediaProjection。

### 1.2 实际分层

项目在一个 Android app 模块中组合页面、状态管理、路线领域模型、用例和平台适配。依赖由 [RouteModule](../app/src/main/java/com/acooldog/toolbox/route/presentation/RouteModule.java) 与 [ShareModule](../app/src/main/java/com/acooldog/toolbox/share/presentation/ShareModule.java) 在进程内组装。RouteDefinition 含 java.io.File，NFC 接口也有 Android 类型依赖，因此并非所有 domain 包都与平台完全隔离。

路线点采用双坐标轨道。地图展示使用 RoutePoint 的 BD-09 字段，定位帧使用 WGS 字段；地图回调通过 [MapUtils.bd2wgs()](../app/src/main/java/com/acooldog/toolbox/utils/MapUtils.java) 转换并构造双坐标路线点。路线文件通过 [FileRouteRepository](../app/src/main/java/com/acooldog/toolbox/route/data/FileRouteRepository.java) 和 JSON codec 读写。模拟算法由 [RouteSimulationEngine](../app/src/main/java/com/acooldog/toolbox/route/domain/service/RouteSimulationEngine.java) 等纯 Java 服务执行，Android 定位 API 集中在 ServiceGo。

```mermaid
flowchart LR
  main["MainActivity · Mochi 导航"] --> list["RouteListViewModel"]
  main --> create["RouteCreateActivity"] --> draft["RouteCreateViewModel"]
  main --> run["RouteRunActivity"] --> session["RouteRunViewModel"]
  list --> useCases["路线用例"]
  draft --> useCases
  session --> useCases
  useCases --> repo["FileRouteRepository · JSON 编解码"]
  session --> engine["RouteSimulationEngine"]
  engine -->|模拟帧| session
  session -->|WGS 位置| gateway["ServiceGateway"]
  gateway --> service["ServiceGo · Android 测试 provider"]
  main -->|设置页备份| backup["BackupCoordinator · BackupService"]
  backup -->|路线文本适配| repo
  run --> ocr["MysteryRuntimeController · 录屏与 OCR 服务"]
```

共享网络、NFC、神秘功能和备份是各自独立的旁路。神秘功能由 [MysteryRuntimeController](../app/src/main/java/com/acooldog/toolbox/mystery/runtime/MysteryRuntimeController.java) 协调 OCR 服务与模拟路线切换。备份由 [BackupCoordinator](../app/src/main/java/com/acooldog/toolbox/backup/BackupCoordinator.java) 协调信封编解码、仓储和设置存储。

### 1.3 线程和状态边界

- Activity 回调、地图覆盖物、Compose 状态和模拟 Handler tick 在主线程。模拟 tick 推进引擎后，ViewModel 再把 WGS 位置交给网关，UI 与算法不直接调用 LocationManager。
- [RouteListViewModel](../app/src/main/java/com/acooldog/toolbox/route/presentation/RouteListViewModel.java) 在单线程 executor 执行路线扫描、导入和删除，结果由主线程 Handler 更新 LiveData。
- [RouteRunViewModel.loadRoutes()](../app/src/main/java/com/acooldog/toolbox/route/presentation/RouteRunViewModel.java) 使用单线程 executor 扫描路线，再通过主线程 Handler 发布列表、选中路线和损坏文件提示。
- [RouteCreateViewModel.open()](../app/src/main/java/com/acooldog/toolbox/route/presentation/RouteCreateViewModel.java) 后台读取待编辑路线。[RouteCreateActivity.showSaveDialog()](../app/src/main/java/com/acooldog/toolbox/RouteCreateActivity.java) 的路线保存、更新和共享上传也使用单线程 executor，完成后回主线程更新提示或关闭页面。
- [MainActivity.checkReleaseUpdate()](../app/src/main/java/com/acooldog/toolbox/MainActivity.kt) 在后台执行更新请求。设置备份由 [BackupCoordinator](../app/src/main/java/com/acooldog/toolbox/backup/BackupCoordinator.java) 的后台 executor 处理。
- [RouteRunActivity.loadSharedRoutes()](../app/src/main/java/com/acooldog/toolbox/RouteRunActivity.java) 等共享请求和提醒铃声扫描使用后台 executor，结果回主线程展示。共享路线列表请求当前没有页面调用入口，详见 §2.9。
- [ServiceGo.initGoLocation()](../app/src/main/java/com/acooldog/toolbox/service/ServiceGo.java) 在独立 HandlerThread 注入位置；[MysteryScreenMonitorService](../app/src/main/java/com/acooldog/toolbox/mystery/service/MysteryScreenMonitorService.java) 在自己的工作线程采集和处理屏幕帧，再经 [MysteryMonitorBridge](../app/src/main/java/com/acooldog/toolbox/mystery/service/MysteryMonitorBridge.java) 回调主线程。

## 2. 模块地图

### 2.1 启动、导航和基础 UI

| 模块 | 职责 | 关键文件 | 依赖 |
|---|---|---|---|
| 应用初始化 | 日志和百度地图、定位 SDK 初始化 | [GoApplication](../app/src/main/java/com/acooldog/toolbox/GoApplication.java) | BuildConfig.MAPS_API_KEY、百度 SDK |
| 主界面与导航 | 首页、路线库、设置、关于页及页面跳转 | [MainActivity](../app/src/main/java/com/acooldog/toolbox/MainActivity.kt)、[HomeScreen](../app/src/main/java/com/acooldog/toolbox/ui/HomeScreen.kt)、[RouteLibraryScreen](../app/src/main/java/com/acooldog/toolbox/ui/RouteLibraryScreen.kt) | Mochi Compose、路线列表 ViewModel |
| 设置与关于 | 默认设置偏好、备份入口、版本与仓库入口 | [SettingsScreen](../app/src/main/java/com/acooldog/toolbox/ui/SettingsScreen.kt)、[AboutScreen](../app/src/main/java/com/acooldog/toolbox/ui/AboutScreen.kt) | MainActivity、BackupCoordinator |
| 页面窗口适配 | 系统栏、显示 cutout 与输入法 inset | [BaseActivity](../app/src/main/java/com/acooldog/toolbox/BaseActivity.java) | AndroidX WindowCompat |
| 主题 | Mochi 主题、品牌色与外观偏好 | [PaodouTheme](../app/src/main/java/com/acooldog/toolbox/ui/theme/PaodouTheme.kt) | mochi-compose、默认 SharedPreferences |
| 路线制作与模拟 | 地图制作、记录、编辑及模拟控制 | [RouteCreateActivity](../app/src/main/java/com/acooldog/toolbox/RouteCreateActivity.java)、[RouteRunActivity](../app/src/main/java/com/acooldog/toolbox/RouteRunActivity.java) | 百度地图、XML Layout、Compose 面板 |

[MainActivity.onCreate()](../app/src/main/java/com/acooldog/toolbox/MainActivity.kt) 通过 setContent 建立 PaodouTheme、MochiNavHost 和 MochiTabScaffold。底部标签切换首页、路线库和设置；关于页是导航栈中的独立路由。首页回调可启动 [RouteCreateActivity](../app/src/main/java/com/acooldog/toolbox/RouteCreateActivity.java) 或 [RouteRunActivity](../app/src/main/java/com/acooldog/toolbox/RouteRunActivity.java)，路线库的运行和编辑回调也分别启动模拟页和绘制页。Manifest 将 MainActivity 注册为 Launcher，并把另外两个 Activity 声明为非导出页面。

设置页使用 Android 默认 PreferenceManager 存储外观与通用设置，模拟参数使用 [SimulationPrefsStore](../app/src/main/java/com/acooldog/toolbox/config/SimulationPrefsStore.java)。两者是不同存储通道。

### 2.2 路线领域模型

| 类型 | 作用 |
|---|---|
| [RoutePoint.java](../app/src/main/java/com/acooldog/toolbox/route/domain/model/RoutePoint.java) | 同时保存 BD-09、WGS 经纬度和海拔。地图显示用 BD-09，定位注入只用 WGS |
| [RouteDefinition.java](../app/src/main/java/com/acooldog/toolbox/route/domain/model/RouteDefinition.java) | 保存路线 ID、显示名、创建与更新时间、点列、文件和共享信息。构造时复制点列，`getPoints` 返回只读列表 |
| [RouteShareInfo.java](../app/src/main/java/com/acooldog/toolbox/route/domain/model/RouteShareInfo.java) | 记录共享 ID、共享状态、隐私模式、是否来自共享下载和共享时间。无共享信息时用 `NONE` |
| [RouteSimulationConfig.java](../app/src/main/java/com/acooldog/toolbox/route/domain/model/RouteSimulationConfig.java) | 定义速度或步频、循环次数、动态强度、路径与海拔扰动、步数联动参数和 tick 周期 |
| [SimulationFrame.java](../app/src/main/java/com/acooldog/toolbox/route/domain/model/SimulationFrame.java) | 一帧包含路线点、方向、速度（米/秒）、完成标记和已完成循环数 |

[RouteCreateActivity.java](../app/src/main/java/com/acooldog/toolbox/RouteCreateActivity.java) 的 `buildRoutePoint` 按经度、纬度顺序调用 [MapUtils.java](../app/src/main/java/com/acooldog/toolbox/utils/MapUtils.java) 的 `bd2wgs`。[RoutePointJsonCodec.java](../app/src/main/java/com/acooldog/toolbox/route/data/RoutePointJsonCodec.java) 的 `decode` 兼容 `bdLng/bdLat`、`longitude/latitude`、`lng/lat`、`gpsLongitude/gpsLatitude` 和 `wgsLng/wgsLat` 等历史字段。至少要有一套完整经纬度，另一套缺失时用 `bd2wgs` 或 `wgs2bd09` 补齐。解码后两套经纬度都须有限且在经度 ±180°、纬度 ±90° 内，海拔须有限，缺省为 55 米。

### 2.3 路线制作

[RouteCreateActivity.java](../app/src/main/java/com/acooldog/toolbox/RouteCreateActivity.java) 管地图、定位、搜索和交互。`initButtons` 把回调写入 [CreatePanelState.kt](../app/src/main/java/com/acooldog/toolbox/ui/CreatePanelState.kt)，再由 [CreatePanel.kt](../app/src/main/java/com/acooldog/toolbox/ui/CreatePanel.kt) 的 `CreatePanelBinding.bindTop`、`bindBottom`、`bindToolbox` 绑定三个 Compose 容器。Mochi 面板显示搜索结果、记录控制和编辑工具，输入与确认框见 [RouteDialogs.kt](../app/src/main/java/com/acooldog/toolbox/ui/RouteDialogs.kt)。

- **草稿与历史**　[RouteCreateViewModel.java](../app/src/main/java/com/acooldog/toolbox/route/presentation/RouteCreateViewModel.java) 的 `open` 在单线程执行器上按 ID 读原路线，每个 ViewModel 只发起一次加载。`initializeDraft` 首次装入点列时调用 `loadPoints` 清空两栈。配置重建复用 ViewModel 中未保存的点列和历史，新页面接到原路线结果时只重新取得路线元数据。每次编辑发布新列表，`remember` 复用旧列表作快照。撤销、重做各栈分别以 80 项和累计 20 万点为预算，超限时淘汰最早快照，至少保留最近一项。地图视角、选中点和工具模式由页面管理。
- **绘制与编辑**　`onMapClick` 分流加点、移点和投影插点。`handleMarkerClick` 在编辑模式切换选中点，在绘制模式点击起点可提示闭合。`closeCurrentRoute` 对至少三点且未闭合的路线追加起点副本。[RouteEditUtils.java](../app/src/main/java/com/acooldog/toolbox/route/domain/service/RouteEditUtils.java) 负责沿程等距加点、均匀删除非关键点、直角平滑和线段投影。批量调整经 `setPoints` 形成一次历史记录。
- **步行吸附**　有起点后才按需建立百度 `RoutePlanSearch`。[SnapRequest.java](../app/src/main/java/com/acooldog/toolbox/route/domain/service/SnapRequest.java) 用请求序号和发起时的点列对象校验回调，`pending` 期间忽略新的绘制点击。点列变化、切换工具或吸附开关、撤销重做及页面销毁都会取消等待。结果处理与超时见 §3.2。
- **POI 搜索**　`requestPoiSearch` 用定位城市发起 `PoiSearch.searchInCity`，城市为空时用北京。`buildPoiItems` 把结果交给面板，`onSearchPick` 移动地图并清空结果，不追加路线点。
- **记录**　`initLocationClient` 请求 `bd09ll` 定位，每秒刷新最近位置。开始时尝试采样一次，再由主线程 `recordHandler` 按配置间隔取 `lastLocationFix`（默认 3 秒，最短 1 秒）。`appendRecordedLocation` 忽略空定位或经纬度为零的定位，调用 `addPoint(point, false)`，不为每次采样压栈。停止记录且至少有两点时可选保存或共享。

### 2.4 路线库和本地文件仓储

[MainActivity.kt](../app/src/main/java/com/acooldog/toolbox/MainActivity.kt) 的 `MochiTabScaffold` 让首页与路线库共用 [RouteListViewModel.java](../app/src/main/java/com/acooldog/toolbox/route/presentation/RouteListViewModel.java)。[HomeScreen.kt](../app/src/main/java/com/acooldog/toolbox/ui/HomeScreen.kt) 取列表前三条作为最近路线。[RouteLibraryScreen.kt](../app/src/main/java/com/acooldog/toolbox/ui/RouteLibraryScreen.kt) 按名称搜索，点击行经 `runRoute` 传递 `EXTRA_ROUTE_ID`。`MochiSwipeRow` 提供编辑、文件分享和确认删除，来自共享下载的隐私路线隐藏编辑。文件分享走 [ShareUtils.java](../app/src/main/java/com/acooldog/toolbox/utils/ShareUtils.java) 的 `shareFile`。导入菜单的两条路径见 §3.3。

```text
MainActivity.onResume → RouteListViewModel.refresh → execute
  → 单线程 executor → GetRoutesUseCase.scan(skipped)
  → FileRouteRepository.scanRoutes → readRoute → RouteJsonCodec.decode
  → mainHandler → routes / error / loading → observeAsState
```

设置导入后 `settingsRevision` 变化也会触发刷新。`refresh` 在加载中跳过重复请求，`pendingOperations` 统计尚未结束的操作。删除和单文件导入在同一队列中先执行操作，成功后重扫。`onCleared` 关闭执行器、移除回调，已清理的页面不再接收结果。

[RouteModule.java](../app/src/main/java/com/acooldog/toolbox/route/presentation/RouteModule.java) 的 `from` 通过双重检查创建进程内单例。查询、保存、更新、导入、删除用例共享一个实现 [RouteRepository.java](../app/src/main/java/com/acooldog/toolbox/route/domain/repository/RouteRepository.java) 的 [FileRouteRepository.java](../app/src/main/java/com/acooldog/toolbox/route/data/FileRouteRepository.java)。仓储方法同步执行，线程切换由调用方负责。备份经 [RepositoryRouteTextStore.java](../app/src/main/java/com/acooldog/toolbox/backup/data/RepositoryRouteTextStore.java) 复用同一实例，`setRecovery` 注册设置恢复回调。

- **查询与损坏隔离**　[GetRoutesUseCase.java](../app/src/main/java/com/acooldog/toolbox/route/domain/usecase/GetRoutesUseCase.java) 的 `scan` 接收跳过名单，`execute` 经 `getRoutes` 丢弃名单，`get` 按 ID 单读。`scanRoutes` 按文件修改时间倒序扫描 `.json`（含 `.route.json`）。单文件读取或解码异常、ID 非法、点数不足两个时只记录文件名，保留原文件并继续。路线库和运行页只要发现名单非空就显示 `route_skipped` 通用提示，界面不展示跳过数量或文件名，正常条目仍可用。目录枚举失败则整次扫描失败。单读缺失返回 `null`，解码失败抛错，不经过扫描的点数筛选。
- **目录与身份**　`resolveDirectory` 优先选 `getExternalFilesDir("routes")`，为空时回退到 `getFilesDir()/routes`。文件名即 ID。`sanitizeFileName` 做 NFKC 规范化，替换非法字符和空白，最多取 48 个码点。`newRouteFile` 添加 `.route.json` 后缀，重名时追加 UUID。`updateRoute` 保留文件名和创建时间，传入空引用时沿用旧共享信息，原文件已删除则更新失败。
- **校验与写入**　`resolveRouteFile` 拒绝路径分隔符和非 `.json` 后缀，并核对规范路径的父目录。备份写回另用 [RouteFileId.java](../app/src/main/java/com/acooldog/toolbox/route/domain/repository/RouteFileId.java) 的 `isValid` 和普通文件检查。[RouteJsonCodec.java](../app/src/main/java/com/acooldog/toolbox/route/data/RouteJsonCodec.java) 兼容顶层点数组和对象格式。单条路线的 `readText` 和 `checkedRouteBytes` 均限制为 8 MiB。`writeBytes` 先写同目录临时文件并同步文件描述符，再用 `ATOMIC_MOVE` 和 `REPLACE_EXISTING` 替换。`checkRecovery` 在发现未完成的备份恢复日志 `.restore-pending` 时先尝试回滚。

### 2.5 路线模拟领域和运行编排

#### 2.5.1 引擎

[RouteSimulationEngine](../app/src/main/java/com/acooldog/toolbox/route/domain/service/RouteSimulationEngine.java) 是纯 Java 路线推进算法。它保存当前路线、线段索引、段内进度、已完成循环、自然扰动状态、排队路线和过渡路径。构造时要求至少两个点并验证路线具有有效距离，路线距离按 WGS 坐标计算。

每次 next() 先处理待自动切换或当前过渡，再按模式取得基础速度并用速度乘 tick 周期计算距离步长。速度模式读取配置速度；步频模式以固定估算步长 0.8 米计算路线总步数和平均速度。步长没有越过当前线段时，算法插值 BD-09、WGS 和海拔，计算方向，再按配置应用平滑的速度扰动、横向路径扰动和海拔扰动。跨段时推进线段、循环或排队路线。最后一帧标记完成，使用路线末点并将速度、方向设为零。

路线切换支持 ROUTE_START 与 NEAREST_POINT。最近点策略将上一帧投影到目标路线各线段。若投影点之后剩余长度小于 25 米或目标路线总长的 2% 两者较大值，则改从目标路线起点进入，避免刚切换就结束。已有活动帧时通常用 [RouteTransitionPath](../app/src/main/java/com/acooldog/toolbox/route/domain/service/RouteTransitionPath.java) 构造三次 Bézier 桥接曲线，采样 256 段建立弧长表后沿弧长推进；两点距离不超过 1 米时直接吸附。模拟队列在当前路线完成设定循环后逐条切换。

#### 2.5.2 ViewModel 编排

[RouteRunViewModel](../app/src/main/java/com/acooldog/toolbox/route/presentation/RouteRunViewModel.java) 是 Android ViewModel，持有选中路线、路线列表、模拟引擎、配置、帧状态、完成事件及服务网关。startSession() 先准备或复用引擎，再启动 [ServiceGateway](../app/src/main/java/com/acooldog/toolbox/route/presentation/ServiceGateway.java)，普通模式立即推进一帧并在主线程按配置 tick 安排后续帧。每帧同步活动路线、过渡与队列状态，发布 SimulationFrame，并将 WGS 经度、纬度、海拔、速度和方向交给 LocationSimulationGateway。地图观察者使用同一帧的 BD-09 坐标。

```
RouteRunActivity.toggleSimulation
  -> RouteRunViewModel.startSession
  -> RouteSimulationEngine.next
  -> SimulationFrame
  -> LocationSimulationGateway.pushLocation
  -> ServiceGateway.pushLocation
  -> ServiceGo.ServiceGoBinder.setMotion
```

定位会话状态随 ViewModel 保留。

```mermaid
flowchart TD
  start["startSession · 准备引擎并启动、绑定 ServiceGo"] --> active["模拟推进中"]
  active -->|暂停| paused["移除 tick 和帧输出网关引用，保留引擎与最后注入位置"]
  paused -->|恢复| start
  active -->|配置重建| active
  paused -->|配置重建| paused
  active -->|完成| pending["写入待确认标志"]
  pending --> stop["stopSimulation · 解绑并停止 ServiceGo"]
  active -->|主动结束或退出页面| stop
  paused -->|主动结束或退出页面| stop
```

暂停会移除模拟 tick、清空 ViewModel 的 `locationSimulationGateway` 引用并将运行状态置为 false。引擎和 ServiceGateway 的绑定保留，ServiceGo 继续周期注入当前保存的位置。恢复同一路线时，`startSession` 复用未完成引擎并恢复帧输出。主动结束、页面退出和自然完成均经 `stopSimulation` 清理会话，完成事件和确认流程见 §3.6。

配置变更销毁 Activity 时，[RouteRunActivity.onDestroy()](../app/src/main/java/com/acooldog/toolbox/RouteRunActivity.java) 检查 isChangingConfigurations()，不停止 ViewModel 会话；保留的 ViewModel 与使用 application context 的 ServiceGateway 可继续持有引擎及服务绑定。普通退出页面时则调用 stopSimulation()。ViewModel 最终清除时也会停止会话。

#### 2.5.3 运行页的实时编辑

临时编辑手势由 [RouteRunActivity.setupRouteEditingInteractions()](../app/src/main/java/com/acooldog/toolbox/RouteRunActivity.java) 和地图触摸处理方法转换为插入、移动或删除顶点操作。地图回调的 BD-09 坐标通过 [MapUtils.bd2wgs()](../app/src/main/java/com/acooldog/toolbox/utils/MapUtils.java) 补齐 WGS。活动路线变化交给 [RouteRunViewModel.replaceSelectedRoute()](../app/src/main/java/com/acooldog/toolbox/route/presentation/RouteRunViewModel.java) 和引擎同步。临时改动不写路线 JSON，关闭编辑时从 originalEditableRouteDefinition 恢复；Activity 配置重建会把快照暂存到 ViewModel。需要持久修改时使用绘制页编辑流程。隐私共享路线受遮罩时不允许此编辑。

### 2.6 定位注入

[ServiceGo](../app/src/main/java/com/acooldog/toolbox/service/ServiceGo.java) 在 `onCreate` 获取 LocationManager 和模拟偏好，重建 GPS、NETWORK 测试 provider，并初始化定位线程、keepalive、WakeLock 和前台通知。Manifest 声明其前台类型为 `location`。`onStartCommand` 用 Intent 中的 WGS 种子点初始化位置。空 Intent 或缺少经纬度时调用 `stopSelf(startId)`，两条路径均返回 `START_NOT_STICKY`。`onTaskRemoved` 调用 `stopSelf()`，服务销毁时清理线程、测试 provider、keepalive、通知与 WakeLock。

[ServiceGateway.start()](../app/src/main/java/com/acooldog/toolbox/route/presentation/ServiceGateway.java) 通过应用 Context 调用 `startForegroundService`，再在尚未绑定时调用 `bindService(BIND_AUTO_CREATE)`。新会话用路线首点，恢复时优先使用已有帧，Intent 都携带 WGS 经纬度和海拔。Binder 尚未连接时网关只保存最新帧，连接后通过 `setMotion` 补发。`stop` 先按绑定状态解绑，再按启动状态调用 `stopService`，最后清空 Binder 与待发帧。

```
ServiceGoBinder.setMotion
  -> 保存当前经纬度、海拔、速度和方向
  -> ServiceGoLocation HandlerThread
  -> 按 SimulationPrefsStore 设置生成 Location 与 extras
  -> 注入 GPS 测试 provider
  -> 按配置选择是否注入 NETWORK 测试 provider
```

GPS 位置附带卫星数、信号质量和 HDOP extras，并由 [NmeaInjector.attachGeneratedNmea()](../app/src/main/java/com/acooldog/toolbox/location/NmeaInjector.java) 附加 NMEA。语句由 [CompleteNmeaGenerator](../app/src/main/java/com/acooldog/toolbox/location/CompleteNmeaGenerator.java) 生成并由 [NmeaUtils](../app/src/main/java/com/acooldog/toolbox/utils/NmeaUtils.java) 处理校验和。旧 [NmeaGenerator](../app/src/main/java/com/acooldog/toolbox/location/NmeaGenerator.java) 当前没有发现调用方。

录屏与 OCR 由独立的 [MysteryScreenMonitorService](../app/src/main/java/com/acooldog/toolbox/mystery/service/MysteryScreenMonitorService.java) 提供，录屏授权、资源释放与配置重建见 §3.9。

### 2.7 配置、完成提醒和悬浮窗

[SimulationPrefsStore](../app/src/main/java/com/acooldog/toolbox/config/SimulationPrefsStore.java) 使用 simulation_prefs_store 保存模拟模式、速度或步频、循环次数、动态速度、路径与海拔扰动、步数/米、步数联动比例、提醒铃声、NMEA 参数、网络 provider 开关、悬浮窗设置、完成待确认标志、NFC 配置及神秘功能配置。读取时会规范部分历史值和数值范围。

运行页设置由 [RouteRunActivity.saveSimulationSettings()](../app/src/main/java/com/acooldog/toolbox/RouteRunActivity.java) 写入模拟存储，随后热更新引擎配置、通知 ServiceGo 重新读取 NMEA 设置，并刷新悬浮窗。设置页通用偏好仍由 Android 默认 SharedPreferences 管理。

模拟完成提醒由 ViewModel 的完成事件和模拟偏好中的待确认标志驱动，展示、声音与震动由运行页管理，详见 §3.6。

浮窗由 [RouteRunActivity.maybeShowFloatingWindow()](../app/src/main/java/com/acooldog/toolbox/RouteRunActivity.java) 使用 WindowManager 创建，内部含 Compose 控件及动态百度 MapView，支持路线点、暂停、恢复、拖动与缩放。显示条件由模拟或可恢复会话、真实步数联动及用户设置决定。[RouteFloatingMiniMapView](../app/src/main/java/com/acooldog/toolbox/RouteFloatingMiniMapView.java) 仍存在，但当前运行页未使用该自绘 View。

### 2.8 真实步数联动

真实步数联动只允许速度模式。运行页建立模拟会话和位置服务，但 startSession(..., true) 不安排固定 tick。Activity 请求 Android Q 及以上的活动识别权限，优先注册 TYPE_STEP_DETECTOR，传感器不存在时再尝试 TYPE_STEP_COUNTER。相关入口见 [RouteRunActivity.toggleRealRunLink()](../app/src/main/java/com/acooldog/toolbox/RouteRunActivity.java) 与 registerRealRunSensorListener()。

传感器步数按 stepsPerMeter 换算并累加到 pendingLinkedDistanceMeters。达到联动阈值后，经主线程调用 RouteRunViewModel.advanceSimulationOnceAndGetFrame()，每次传感器回调最多消耗 64 个阈值。传感器步数触发一次引擎推进，因此这一路径由实际步数驱动，而非普通模拟 tick。停止联动或 Activity 销毁时会注销 listener。

当前 resolveLinkedActualDistanceMeters(ratioNumerator) 直接返回传入的比例分子，所以达到阈值所需距离等于该配置值。此处只记录代码行为，未推断其产品意图。

### 2.9 共享路线、共享配置和账号 API

[ShareModule](../app/src/main/java/com/acooldog/toolbox/share/presentation/ShareModule.java) 是进程内单例，创建 [ShareApiClient](../app/src/main/java/com/acooldog/toolbox/share/data/ShareApiClient.java)，使用 BuildConfig.SHARE_API_BASE_URL 访问共享后端。客户端实现的接口包括以下内容。

| 能力 | HTTP 路径 | 客户端方法 |
|---|---|---|
| 上传、列表、下载路线 | POST/GET api/shared/routes、GET api/shared/routes/{id} | uploadRoute、getSharedRoutes、getSharedRoute |
| NFC 上传与列表 | POST/GET api/shared/nfc | uploadNfc、getSharedNfcEntries |
| 共享模拟配置 | GET/POST api/shared/simulation-configs | getSharedSimulationConfigs、uploadSharedSimulationConfig |
| 客户端配置与账号 | GET api/client-config、POST api/auth/login、GET api/auth/me | getAppClientConfig、loginInternalAccount、getInternalAccountProfile |
| 使用提示与 Word 导入 | api/tips...、POST api/tips/import-word | ShareApiClient 的 tips 方法与 importWord |

绘制页停止记录后的分享操作可到达 showShareDetailDialog()，上传使用后台 executor，并将返回的共享元数据写入本地路线。运行页设置对话框中的共享模拟配置下载与上传也有实际回调，网络请求在后台执行。上传配置会读取 [InternalAuthStore](../app/src/main/java/com/acooldog/toolbox/config/InternalAuthStore.java) 中的 token；客户端登录和当前账号接口存在，但仓库中没有登录页面或登录调用点，token 的可用来源不能由此代码确认。

运行页的 loadSharedRoutes()、showSharedRoutePicker() 与路线下载方法有实现，但 loadSharedRoutes() 没有调用方，故当前主界面没有可达的共享路线列表入口。EXTRA_SHARED_ROUTE_ID 可由运行页 onCreate() 读取，但仓库内未找到赋值调用，且运行页在 Manifest 中非导出。隐私路线预览只在内存构造 RouteDefinition，其 File 指向 cache 路径，方法未把响应写到该文件。账号、客户端配置、NFC 上传、使用提示和 Word 导入方法也未发现页面调用方。以上可达性结论基于当前仓库调用关系。

隐私路线遮罩依据 [RouteShareInfo.shouldMaskMapForSimulation()](../app/src/main/java/com/acooldog/toolbox/route/domain/model/RouteShareInfo.java)，需要同时满足隐私模式及从共享下载。运行页显示全屏 Compose 遮罩，并阻止临时路线编辑。

### 2.10 NFC

NFC 模块含读取、解析、发送实现。[AndroidNfcPayloadReader](../app/src/main/java/com/acooldog/toolbox/nfc/data/AndroidNfcPayloadReader.java) 从 NDEF Intent 解析 URI 和 android.com:pkg 外部类型记录，[NfcPayloadParser](../app/src/main/java/com/acooldog/toolbox/nfc/domain/NfcPayloadParser.java) 取第一条可用 URI 与包名。[ReadNfcPayloadUseCase](../app/src/main/java/com/acooldog/toolbox/nfc/domain/ReadNfcPayloadUseCase.java) 组合读取和解析。[AndroidNfcPayloadDispatcher](../app/src/main/java/com/acooldog/toolbox/nfc/data/AndroidNfcPayloadDispatcher.java) 构造携带 NDEF message 的目标应用 Intent，失败时尝试目标包的 URL Intent，再回退到通用浏览器 Intent。这段发送逻辑是启动目标应用的 Intent，不是写入实体 NFC 标签。

运行页也实现了从已保存配置、共享 NFC 列表或手动输入构造 payload，并在开始模拟或真实联动时派发的函数链。但 simulateCampusRunEntry() 和 showNfcConfigChoiceDialog() 当前均没有页面调用方，loadSharedNfcEntriesForSimulation() 只能从该未接通分支进入。因此这些配置选择目前不是已接通的用户流程。Intent extra 捕获函数只在 onCreate() 调用，仓库中未发现写入这些 extra 的调用点；运行 Activity 也未导出。

外部 NDEF 读取同样没有已接通入口。当前 Manifest 未声明 NFC Activity 或 NFC intent-filter，ReadNfcPayloadUseCase 与 reader 没有页面调用方。

### 2.11 更新检查

`MainActivity.onCreate` 触发自动更新检查，设置页的检查更新操作触发手动检查。同一页面已有请求时不重复排队。网络请求在 `ioExecutor` 执行，结果通过主线程更新界面。

[UpdateCheckPolicy.java](../app/src/main/java/com/acooldog/toolbox/update/UpdateCheckPolicy.java) 的 `shouldCheck` 允许首次自动检查、距上次成功检查满 24 小时或系统时间回拨时检查。手动检查跳过时间限制和忽略标签。成功取得有效版本信息后，无论是否有更新都会记录检查时间。断网、请求失败或未得到有效版本信息时不记录成功时间。

[GiteeReleaseChecker.java](../app/src/main/java/com/acooldog/toolbox/update/GiteeReleaseChecker.java) 的类名保留历史名称，实际请求 GitHub。首先读取 `Xk233a/bupao` 的 latest release API。响应若标记预发布或版本标签不符合稳定版格式则视为无结果，继续尝试 GitHub `main` 分支的 [update.json](../update.json)。API 异常、解析异常或无可用 release 信息时同样尝试该清单。有效稳定版 release 即使没有可信 APK，也会被返回，下载按钮打开该仓库的 Releases 页面，不会因此切换到清单来源。API 资产的名称须以 `.apk` 结尾，下载 URL 须以 `https://github.com/Xk233a/bupao/releases/` 开头并以 `.apk` 结尾。清单版本也必须稳定，且 `download_url` 必须通过相同的 URL 校验。

版本比较接受可选 `v` 或 `V` 前缀的三段版本号，忽略 `+build` 元数据。预发布标识逐段比较，数字标识按数值顺序，核心版本相同的正式版高于预发布版。任一版本不合法时不提示升级。自动检查跳过用户已忽略的同名标签，手动检查仍可显示。下载按钮通过 `ACTION_VIEW` 打开已验证的地址。

### 2.12 神秘功能（离线 OCR 自动平滑切线）

运行页参数面板通过 [SimulationSettingsSheet.kt](../app/src/main/java/com/acooldog/toolbox/ui/SimulationSettingsSheet.kt) 和 [MysterySection.kt](../app/src/main/java/com/acooldog/toolbox/ui/MysterySection.kt) 提供可搜索的「神秘功能」设置。可修改全局开关、打卡点到路线的映射及统一的切线入口策略 `NEAREST_POINT`（最近点）或 `ROUTE_START`（首点），并查看识别和决策诊断。[MysteryPrefsBridge.java](../app/src/main/java/com/acooldog/toolbox/mystery/ui/MysteryPrefsBridge.java) 将界面配置转换为领域模型，使用 [SimulationPrefsStore.java](../app/src/main/java/com/acooldog/toolbox/config/SimulationPrefsStore.java) 读写；设置保存在 `simulation_prefs_store`。

| 职责 | 实现与行为 |
|---|---|
| 录屏与识别 | [MysteryScreenMonitorService.java](../app/src/main/java/com/acooldog/toolbox/mystery/service/MysteryScreenMonitorService.java) 注册为 `mediaProjection` 前台服务，使用捆绑的 ML Kit 中文识别模型离线处理屏幕帧。 |
| 帧筛选 | [MysteryFrameDiffFilter.java](../app/src/main/java/com/acooldog/toolbox/mystery/service/MysteryFrameDiffFilter.java) 以 64 × 16 灰度样本跳过暗屏和静止帧，最长每 15 秒强制重新识别。服务缓存识别文字，在画面静止时可重用识别结果交给状态机。 |
| 领域解析 | 纯 Java 的 [CheckpointTextParser.java](../app/src/main/java/com/acooldog/toolbox/mystery/domain/CheckpointTextParser.java) 根据文字几何位置聚合视觉行，清理距离后缀和部分图标误识，提取待分配、待打卡和已打卡信息。 |
| 名称匹配 | [MysteryFeatureConfig.java](../app/src/main/java/com/acooldog/toolbox/mystery/domain/MysteryFeatureConfig.java) 先比较原始完整名称，再统一全半角、大小写、空白与常见杂散分隔符比较完整名称，不以部分子串匹配。 |
| 状态与执行 | [MysteryAutoSwitchStateMachine.java](../app/src/main/java/com/acooldog/toolbox/mystery/domain/MysteryAutoSwitchStateMachine.java) 对同一候选要求两帧稳定确认并生成切换或回切动作，不调用 Android API。[MysteryRuntimeController.java](../app/src/main/java/com/acooldog/toolbox/mystery/runtime/MysteryRuntimeController.java) 检查运行状态和目标路线后，交给运行页及引擎实际切换。 |

录屏采集、缓存帧复用与控制器的启停路径见 §3.9。

### 2.13 配置导出与导入（backup）

设置页的备份分组由 [SettingsScreen.kt](../app/src/main/java/com/acooldog/toolbox/ui/SettingsScreen.kt) 展示，[MainActivity.kt](../app/src/main/java/com/acooldog/toolbox/MainActivity.kt) 以 SAF 的 `CreateDocument` 和 `OpenDocument` 选择目标文件或备份文件。[SettingsBackupViewModel.kt](../app/src/main/java/com/acooldog/toolbox/SettingsBackupViewModel.kt) 保存忙碌状态、待确认导入、操作结果和偏好刷新版本，跨 Activity 配置变化保留状态而不持有旧 Activity。[BackupCoordinator.java](../app/src/main/java/com/acooldog/toolbox/backup/BackupCoordinator.java) 在单线程执行器中完成文件读取、写入和领域操作，多个协调器通过共享的忙碌标志避免并发。回调回到主线程。协调器关闭后拒收新任务，但已接收的任务自然完成，避免中断导入。

纯 Java 的 [BackupEnvelopeCodec.java](../app/src/main/java/com/acooldog/toolbox/backup/domain/BackupEnvelopeCodec.java) 和 [BackupService.java](../app/src/main/java/com/acooldog/toolbox/backup/domain/BackupService.java) 负责信封、预检与恢复编排。[RepositoryRouteTextStore.java](../app/src/main/java/com/acooldog/toolbox/backup/data/RepositoryRouteTextStore.java) 仅把路线原始文本操作转发到同一 [FileRouteRepository.java](../app/src/main/java/com/acooldog/toolbox/route/data/FileRouteRepository.java)。[BackupSettingsStores.java](../app/src/main/java/com/acooldog/toolbox/backup/data/BackupSettingsStores.java) 分别桥接 [SimulationPrefsStore.java](../app/src/main/java/com/acooldog/toolbox/config/SimulationPrefsStore.java) 与设置页默认 SharedPreferences 的 `DEFAULT_STORE_KEYS`，不合并两套配置来源。当前默认偏好白名单为 10 键，其中外观模式与 Monet 开关为新增键，完整导入规则见 §4.4。

备份信封总大小限制为 64 MiB（按 UTF-8 字节计），每条路线沿用仓储的 8 MiB 上限。SAF 读写和导入撤销日志见 §3.10，设置覆盖规则见 §4.4。

已确认导入的写入任务无论成功或失败都会推进界面刷新版本。路线库和设置页据此重读各自数据，详见 §3.10。

## 3. 关键流程执行路径

### 3.1 从首页进入路线绘制

[MainActivity.kt](../app/src/main/java/com/acooldog/toolbox/MainActivity.kt) 在 `MochiNavHost` 的主页面挂载 `MochiTabScaffold`。[HomeScreen.kt](../app/src/main/java/com/acooldog/toolbox/ui/HomeScreen.kt) 的 `onOpenCreate` 和 [RouteLibraryScreen.kt](../app/src/main/java/com/acooldog/toolbox/ui/RouteLibraryScreen.kt) 的 `onCreate` 都直接启动绘制页。路线库侧滑编辑经 `onEdit` 额外传入 `EXTRA_EDIT_ROUTE_ID`。

```text
RouteCreateActivity.onCreate → activity_route_create
  → 获取 RouteCreateViewModel、MapView 和记录间隔
  → initMap → initButtons → initSearch → initLocationClient
  → observeRoutePoints → loadEditingRouteIfNeeded → updateCreateModeUi
```

[activity_route_create.xml](../app/src/main/res/layout/activity_route_create.xml) 在百度地图上叠放三个 `ComposeView`。[RouteCreateActivity.java](../app/src/main/java/com/acooldog/toolbox/RouteCreateActivity.java) 的 `initButtons` 通过 [CreatePanel.kt](../app/src/main/java/com/acooldog/toolbox/ui/CreatePanel.kt) 绑定顶部搜索、底部控制和工具箱。步行规划器等到发起吸附请求时才初始化。

新建时没有路线 ID，直接使用当前草稿。编辑时 `loadingDraft` 让 `dispatchTouchEvent` 暂时拦截触摸。[RouteCreateViewModel.java](../app/src/main/java/com/acooldog/toolbox/route/presentation/RouteCreateViewModel.java) 的 `open` 只提交一次后台读取，经 [GetRoutesUseCase.java](../app/src/main/java/com/acooldog/toolbox/route/domain/usecase/GetRoutesUseCase.java) 的 `get` 调用仓储 `getRoute`，再由 `original.postValue` 交回观察者。读取失败或文件已删除时提示并退出。成功后页面恢复 ID、名称和共享信息，`initializeDraft` 只初始化一次，旋转屏幕后继续使用现有点列与撤销栈。

### 3.2 点击地图保存路线

[RouteCreateActivity.java](../app/src/main/java/com/acooldog/toolbox/RouteCreateActivity.java) 在 `initMap` 注册点击回调。记录模式忽略手动加点。普通绘制和吸附首点走同一条路径。

```text
onMapClick → buildRoutePoint → MapUtils.bd2wgs
  → RouteCreateViewModel.addPoint → pushHistory → routePoints.setValue
  → observeRoutePoints → drawRoute → updateCreateModeUi
```

- **编辑**　已有选中点时 `buildMovedRoutePoint` 保留海拔，重算两套坐标后调用 `replacePointAt`。未选点时 `insertRoutePointNearClick` 调用 [RouteEditUtils.java](../app/src/main/java/com/acooldog/toolbox/route/domain/service/RouteEditUtils.java) 的 `projectPointOntoRoute`。投影有效且距路线不超过 20 米才用 `insertPointOnRoute` 插入投影点并选中它。
- **吸附**　`requestSnappedPoint` 从末点向点击位置发起步行规划。`initRoutePlanSearch` 替换上一次搜索实例，回调回到主线程后须通过 [SnapRequest.java](../app/src/main/java/com/acooldog/toolbox/route/domain/service/SnapRequest.java) 的 `consume` 校验。`applySnappedWalkingResult` 串起第一条候选路线各 `WalkingStep` 的途经点，跳过首点，逐点补齐 WGS 后用 `addPoints` 一次追加。搜索未能发起或有效回调缺少可用路径时直接追加点击点。15 秒超时只解除等待，迟到或草稿已变化的结果不会落点。

保存时 `showSaveDialog` 拦截录制中或不足两点的草稿。用户在 [RouteDialogs.kt](../app/src/main/java/com/acooldog/toolbox/ui/RouteDialogs.kt) 的 `input` 确认名称后，页面复制点列、捕获 ID 与共享信息，禁用保存按钮，再交给页面的单线程 `ioExecutor`。

```text
新建 → RouteCreateViewModel.saveRoute → SaveRouteUseCase.execute → FileRouteRepository.saveRoute
编辑 → RouteCreateViewModel.updateRoute → UpdateRouteUseCase.execute → FileRouteRepository.updateRoute
两者 → encodeRoute → RouteJsonCodec.encode → writeText → writeBytes
```

[SaveRouteUseCase.java](../app/src/main/java/com/acooldog/toolbox/route/domain/usecase/SaveRouteUseCase.java) 新建时接收 `RouteShareInfo.NONE`，[UpdateRouteUseCase.java](../app/src/main/java/com/acooldog/toolbox/route/domain/usecase/UpdateRouteUseCase.java) 按原 ID 带回共享信息。[FileRouteRepository.java](../app/src/main/java/com/acooldog/toolbox/route/data/FileRouteRepository.java) 完成原子写入后，页面通过 `runOnUiThread` 检查是否已销毁或正在退出。成功时提示并关闭，失败时刷新控件并提示，保留草稿。

停止记录后的 `showRecordingStopDialog` 另有共享入口。`showShareDetailDialog` 收集名称和隐私选项，`uploadSharedRoute` 在后台调用 [ShareApiClient.java](../app/src/main/java/com/acooldog/toolbox/share/data/ShareApiClient.java) 的 `uploadRoute`，再用返回的 `toShareInfo(false)` 保存或更新本地路线。排查失败时要分别核对上传和本地写入。

### 3.3 路线库导入

[RouteLibraryScreen.kt](../app/src/main/java/com/acooldog/toolbox/ui/RouteLibraryScreen.kt) 的 `MochiBarIconDropdown` 提供单文件和多文件导入。[MainActivity.kt](../app/src/main/java/com/acooldog/toolbox/MainActivity.kt) 用两个系统文档选择器接收 URI，均允许 `*/*`。取消选择时不提交任务。设置页的备份导入另见 §3.10。

| 入口 | [RouteListViewModel.java](../app/src/main/java/com/acooldog/toolbox/route/presentation/RouteListViewModel.java) 的处理 |
|---|---|
| `routeImportLauncher` → `OpenDocument` | `importRoute` 经 `execute` 导入一个 URI。写入成功后重扫，导入失败和写入成功后刷新失败分别报告 |
| `routeBatchImportLauncher` → `OpenMultipleDocuments` | `importRoutes` 在同一单线程执行器上逐个调用 `importSingle`。每个 URI 单独计成功或失败，不回滚已导入的文件。全部处理后只重扫一次 |

```text
importSingle → ContentResolver.query(DISPLAY_NAME) → openInputStream
  → ImportRouteUseCase.execute → FileRouteRepository.importRoute
  → readText → newRouteFile → RouteJsonCodec.decode → hasEnoughPoints
  → encodeRoute → writeText → writeBytes
```

取不到显示名时默认用 `imported-route`。[ImportRouteUseCase.java](../app/src/main/java/com/acooldog/toolbox/route/domain/usecase/ImportRouteUseCase.java) 把名称和流交给 [FileRouteRepository.java](../app/src/main/java/com/acooldog/toolbox/route/data/FileRouteRepository.java)。仓储按显示名分配新文件 ID，[RouteJsonCodec.java](../app/src/main/java/com/acooldog/toolbox/route/data/RouteJsonCodec.java) 接受旧点数组或含 `points` 的对象，逐点调用 [RoutePointJsonCodec.java](../app/src/main/java/com/acooldog/toolbox/route/data/RoutePointJsonCodec.java) 解码。至少两点才按当前对象格式重新编码，输入和写出各受 8 MiB 限制。

重扫经 `GetRoutesUseCase.scan(skipped)`，`mainHandler` 回主线程更新列表和加载状态。路线库分别消费 `message`、`batchMessage`，用 Mochi 提示单次成功或批次成功与失败数。`route_skipped` 指扫描时跳过的本地文件，独立于本批导入失败数。批量导入后的重扫若抛错，页面保留旧列表并照常显示批次统计，可再次刷新核对。

### 3.4 启动普通路线模拟

[MainActivity.runRoute()](../app/src/main/java/com/acooldog/toolbox/MainActivity.kt) 从首页或路线库启动 [RouteRunActivity](../app/src/main/java/com/acooldog/toolbox/RouteRunActivity.java)，传入 EXTRA_ROUTE_ID。首页也可不带 ID 直接进入模拟页。运行页 onCreate() 取得 [RouteRunViewModel](../app/src/main/java/com/acooldog/toolbox/route/presentation/RouteRunViewModel.java)，调用 loadRoutes() 后台扫描仓储，再回主线程发布列表和损坏文件提示。按传入 ID 或 SimulationPrefsStore 的上次路线 ID 选择路线。ViewModel 仅加载一次，已有选择不会被异步结果覆盖。

用户点击开始后，toggleSimulation() 校验网络、GPS 和模拟定位权限，从面板及模拟偏好构造配置。startSession() 先准备引擎，再启动并绑定独立 ServiceGateway。普通模拟立即推进第一帧，后续由主线程 Handler 按 uptime 调度，补偿渲染时间并限制长时间挂起后的追赶量。

```text
RouteRunActivity.onCreate
  -> RouteRunViewModel.loadRoutes
  -> 后台 GetRoutesUseCase.scan / FileRouteRepository
  -> 主线程发布列表并选中路线
用户开始
  -> RouteRunActivity.toggleSimulation
  -> ensureSimulationReady / buildSimulationConfig
  -> RouteRunViewModel.startSession / prepareSimulation
  -> CreateRouteSimulationEngineUseCase.execute，或复用未完成引擎
  -> ServiceGateway.start / startForegroundService / bindService
  -> simulationRunnable / advanceSimulationOnceAndGetFrame
  -> RouteSimulationEngine.next
  -> LocationSimulationGateway.pushLocation
  -> ServiceGateway.pushLocation
  -> ServiceGo.ServiceGoBinder.setMotion
```

推进与服务启动见 [RouteRunViewModel.startSession()](../app/src/main/java/com/acooldog/toolbox/route/presentation/RouteRunViewModel.java)、[ServiceGateway.start()](../app/src/main/java/com/acooldog/toolbox/route/presentation/ServiceGateway.java)、[CreateRouteSimulationEngineUseCase.execute()](../app/src/main/java/com/acooldog/toolbox/route/domain/usecase/CreateRouteSimulationEngineUseCase.java) 和 [ServiceGoBinder.setMotion()](../app/src/main/java/com/acooldog/toolbox/service/ServiceGo.java)。每帧的 BD-09 用于百度地图 marker，WGS 用于定位注入。服务未绑定时网关只缓存最新帧。

运行控制中的暂停、恢复与退出沿用 §2.5.2 的会话生命周期。点击暂停与 Activity 的 `onPause` 是两个入口。页面退到后台会停止提醒反馈并安排浮窗检查，模拟会话仍可继续。步数联动的传感器与剩余距离见 §2.8 和 §3.9。

OCR 的显式启动和配置重建路径见 §3.9。

### 3.5 切换或排队下一条路线

[RunPanel](../app/src/main/java/com/acooldog/toolbox/ui/RunPanel.kt) 将选择器回调交给运行页，再由 ViewModel 操作引擎。手动切换前会调用 MysteryRuntimeController.onManualRouteChanged()，撤销待生效的自动切线标记。

```text
RunPanel.onSwitchRoute
  -> RouteRunActivity.switchSimulationRouteFromPicker
  -> RouteRunViewModel.switchSimulationRoute
  -> RouteSimulationEngine.switchRoute
  -> findNearestEntry 或 ROUTE_START
  -> 必要时 RouteTransitionPath.build
  -> nextTransitionFrame / completeTransition

RunPanel.onEnqueueRoute
  -> RouteRunActivity.enqueueSimulationRouteFromPicker
  -> RouteRunViewModel.enqueueSimulationRoute
  -> RouteSimulationEngine.enqueueRoute
  -> 当前路线全部循环结束时 advanceSegment
  -> next() 消费 pendingAutoSwitchRoute 并进入下一条路线
```

算法见 [RouteSimulationEngine.switchRoute()/next()](../app/src/main/java/com/acooldog/toolbox/route/domain/service/RouteSimulationEngine.java) 与 [RouteTransitionPath.build()](../app/src/main/java/com/acooldog/toolbox/route/domain/service/RouteTransitionPath.java)。默认 NEAREST_POINT 将上一帧投影到新路线，剩余距离过短时回到首点。桥接距离大于 1 米时构造 Bézier 过渡，随后按弧长推进。尚未输出第一帧时直接采用新路线。目标路线在过渡完成后才成为活动路线，ViewModel 同步 selectedRoute、过渡标志和队列计数。可调用 clearSimulationRouteQueue() 清空尚未执行的队列。

临时编辑另经 `replaceSelectedRoute` 更新会话，活动引擎的 `updateRoute` 按当前循环已走距离重新对齐几何。关闭编辑时的快照恢复见 §2.5.3。

### 3.6 模拟完成和提醒

```text
RouteSimulationEngine.next 返回完成帧
  -> RouteRunViewModel.advanceSimulationOnceAndGetFrame 发布帧并送入位置网关
  -> complete 写入 route_completion_pending
  -> stopSimulation / ServiceGateway.stop 解绑并停止 ServiceGo
  -> simulationCompletedEvent 发布 runId
  -> RouteRunActivity.completionObserver
  -> 停止 OCR、步数联动并隐藏浮窗
  -> 非 RESUMED 时请求 bringRouteRunToFrontForCompletion
  -> showPendingCompletionNoticeIfPossible
  -> showCompletionOverlay / startCompletionReminder
  -> 用户 acknowledgeCompletionNotice
  -> ViewModel.acknowledgeCompletion 清除标志与事件
```

依据为 [RouteRunViewModel.complete()](../app/src/main/java/com/acooldog/toolbox/route/presentation/RouteRunViewModel.java)、[ServiceGateway.stop()](../app/src/main/java/com/acooldog/toolbox/route/presentation/ServiceGateway.java) 和 [RouteRunActivity.completionObserver](../app/src/main/java/com/acooldog/toolbox/RouteRunActivity.java)。完成事件由 observeForever 观察，页面退到后台也会处理，销毁时移除观察者。完成标志在 ViewModel 写入，Activity 的 onResume() 同时检查模拟偏好，确保待确认提醒仍有展示路径。

提醒在页面处于 `RESUMED` 且正在等待确认时展示。`startCompletionReminder` 使用配置铃声或默认通知音，定时重播并启动重复震动。确认会清除持久标志与 ViewModel 事件，再停止反馈并隐藏提示。`onPause` 和 `onDestroy` 都会停止反馈，页面销毁还会隐藏遮罩，待确认标志可在回到运行页后继续读取。新的 `startSession` 也会清掉旧完成状态。主动结束和暂停本身不会发布完成事件。后台调起运行页受设备系统限制。

### 3.7 共享路线下载与可达性

以下函数链已有实现，入口 loadSharedRoutes() 当前没有调用方。

```text
RouteRunActivity.loadSharedRoutes
  -> 后台 ShareModule.from / ShareApiClient.getSharedRoutes
  -> parseSharedRouteSummary
  -> 主线程 showSharedRoutePicker
  -> 普通路线 downloadSharedRoute
       -> 后台 ShareApiClient.getSharedRoute
       -> SharedRoutePayload.toShareInfo(true)
       -> RouteRunViewModel.saveRoute / SaveRouteUseCase / FileRouteRepository
       -> LiveData.postValue 更新列表与选择
  -> 隐私路线 loadSharedRouteForSimulation
       -> 后台 ShareApiClient.getSharedRoute
       -> 构造内存 RouteDefinition
       -> 主线程 viewModel.selectRoute
       -> updatePrivacyMask
```

源码入口见 [RouteRunActivity.loadSharedRoutes()/downloadSharedRoute()/loadSharedRouteForSimulation()](../app/src/main/java/com/acooldog/toolbox/RouteRunActivity.java)、[ShareApiClient](../app/src/main/java/com/acooldog/toolbox/share/data/ShareApiClient.java)、[SharedRoutePayload.toShareInfo()](../app/src/main/java/com/acooldog/toolbox/share/domain/model/SharedRoutePayload.java) 和 [RouteRunViewModel.saveRoute()](../app/src/main/java/com/acooldog/toolbox/route/presentation/RouteRunViewModel.java)。

当前运行页“加载路线”只打开本地路线选择器。EXTRA_SHARED_ROUTE_ID 在 onCreate() 能触发内存预览分支，但仓库未找到设置该 extra 的调用方，[Manifest](../app/src/main/AndroidManifest.xml) 也未导出运行页。预览 RouteDefinition 的 File 仅指向 cache 路径，函数没有写入该文件。privacyMode 与 downloadedFromShared 同时为 true 时显示 Compose 地图遮罩并禁止临时编辑。

[RouteCreateActivity.stopRecording()/showShareDetailDialog()/uploadSharedRoute()](../app/src/main/java/com/acooldog/toolbox/RouteCreateActivity.java) 可从停止记录后的分享按钮到达，后台上传并通过仓储保存共享元数据。运行页设置中的共享模拟配置上传、下载也有回调，属于另一条已接通的客户端路径。后端可用性、权限校验及真机网络结果未在本次文档核对中验证。

### 3.8 NFC 发送实现与可达性

```text
RouteRunActivity.simulateCampusRunEntry（当前无调用方）
  -> SimulationPrefsStore.getNfcUrl / getNfcPackageName
  -> 缺配置时 showNfcConfigChoiceDialog
       -> 后台下载共享 NFC 列表，或手动输入
  -> applyNfcConfigAndQueue / saveNfcConfig
  -> 已运行则立即 dispatchNfcPayload，否则 queuePendingSimulationNfcPayload
普通模拟或真实联动开始
  -> dispatchPendingSimulationNfcPayloadIfNeeded
  -> dispatchNfcPayload
  -> SendNfcPayloadUseCase.send
  -> AndroidNfcPayloadDispatcher.dispatch
  -> createNdefIntent，或 dispatchViewFallback
```

配置、排队及开始后的派发入口见 [RouteRunActivity.simulateCampusRunEntry()/capturePendingNfcPayload()/dispatchPendingSimulationNfcPayloadIfNeeded()](../app/src/main/java/com/acooldog/toolbox/RouteRunActivity.java) 与 [SimulationPrefsStore.saveNfcConfig()](../app/src/main/java/com/acooldog/toolbox/config/SimulationPrefsStore.java)。simulateCampusRunEntry() 没有按钮或其他调用方，配置选择链尚未接通。onCreate() 会读取 EXTRA_PENDING_NFC_URL/PACKAGE/SOURCE 并删除已消费 extra，但仓库内未发现给这些 extra 赋值的调用方，运行页亦未导出。

[SendNfcPayloadUseCase.send()](../app/src/main/java/com/acooldog/toolbox/nfc/domain/SendNfcPayloadUseCase.java) 调用 [AndroidNfcPayloadDispatcher.dispatch()](../app/src/main/java/com/acooldog/toolbox/nfc/data/AndroidNfcPayloadDispatcher.java)，向目标包发送 ACTION_NDEF_DISCOVERED Intent，消息含 URI 和应用记录。目标应用无法处理或权限拒绝时，先尝试限定包名的 ACTION_VIEW，再尝试通用浏览器。此实现模拟标签分发，不涉及实体标签写入。返回状态由运行页转成提示。

外部读取链包含 [AndroidNfcPayloadReader.read()](../app/src/main/java/com/acooldog/toolbox/nfc/data/AndroidNfcPayloadReader.java)、[NfcPayloadParser.parse()](../app/src/main/java/com/acooldog/toolbox/nfc/domain/NfcPayloadParser.java) 与 [ReadNfcPayloadUseCase.execute()](../app/src/main/java/com/acooldog/toolbox/nfc/domain/ReadNfcPayloadUseCase.java)。当前未找到页面调用方，[AndroidManifest.xml](../app/src/main/AndroidManifest.xml) 没有 NFC Activity 或 NDEF intent-filter。资源字符串不能证明已有页面入口。本节仅依据源码核对，未作真机 NFC 测试。

### 3.9 神秘功能自动平滑切线

```
MainActivity -> RouteRunActivity 参数面板 -> MysterySection
  -> SimulationDraft 暂存，确认后 MysteryPrefsBridge.save -> SimulationPrefsStore

启动模拟或步数联动
  -> RouteRunActivity -> MysteryRuntimeController.onSimulationStarting
  -> 检查功能开关与打卡点映射
  -> 请求 MediaProjection 授权
  -> 用户授权后启动 MysteryScreenMonitorService 前台服务
  -> mystery-screen-monitor HandlerThread 初始化 MediaProjection、VirtualDisplay、ImageReader 与中文 TextRecognizer
  -> 定时采样并做帧差过滤，对变化画面或到期画面执行 OCR
  -> MysteryMonitorBridge 校验会话和采集代次，经主线程 Handler 发布识别结果
  -> CheckpointTextParser.parse -> MysteryAutoSwitchStateMachine.onSnapshot
  -> 检查目标路线 -> RouteRunViewModel.switchSimulationRoute
  -> RouteSimulationEngine 执行平滑转场
```

#### 配置与识别

运行页的 `SimulationSettingsSheet` 包含可搜索的神秘功能分组。`MysterySection` 管理总开关、打卡点到路线映射、映射增删改、全局切线入口策略和运行诊断。入口策略为 `NEAREST_POINT`（最近点）或 `ROUTE_START`（首点）。`MysteryPrefsBridge` 将配置保存至 `SimulationPrefsStore` 并转换为引擎策略。功能只有在启用且至少存在一条映射时才请求录屏授权。

`MysteryScreenMonitorService` 使用专用 `HandlerThread` 运行录屏采集和 ML Kit 捆绑式离线中文文字识别，无需 Google Play OCR 服务。采样周期为 2.5 秒，采集宽度不超过 1080 像素并对齐至偶数，仅保留图像垂直方向约 62% 至 96% 的卡片区域。虚拟显示尺寸改变时重建图像读取器并重置缓存。系统报告投屏应用画面可见性变化时会重置采集并据此开始或暂停采样。连续五次 OCR 失败时结束监控。

`MysteryFrameDiffFilter` 对 64 × 16 的灰度样本执行差分过滤，跳过暗屏，稳定画面最多每 15 秒强制识别一次。**状态机的两帧稳定确认不等于重新执行两次 OCR。** 识别新画面后服务缓存文字结果，判定画面静止时可复用缓存结果并再次送入状态机，由此累积确认帧。暗屏、采集重置、不可见画面或识别失败会清除候选或缓存，过期回调不能参与后续确认。

`CheckpointTextParser` 根据图像位置和字号聚合文字行，清除距离后缀与部分误识别的左侧图标，识别定向打卡卡片、待分配状态和已打卡状态。匹配基于完整名称，先使用原文精确匹配，再执行两端一致的归一化处理，统一全半角、大小写、空白及常见杂散分隔符，不采用子串包含。

`MysteryAutoSwitchStateMachine` 只生成状态决策，不调用 Android API 或直接切换引擎路线。连续两帧命中一个未完成的已配置打卡点后生成切往对应路线的决策。活动打卡点完成，或完成后出现待分配状态时生成返回初始路线的决策。另一未完成打卡点优先于回切。配置变化会清除待确认帧，手动换线会重设初始路线。

#### 生命周期与位置服务边界

`MysteryRuntimeController` 在主线程协调 MediaProjection 授权、监控服务、配置热更新、自动切线和错误反馈。用户暂停或结束模拟、关闭功能、清空映射、切换路线或销毁运行页时停止或重置相关监控。缺失或无效目标路线、引擎拒绝切线时不会报告成功，并要求候选重新确认。采集图像和识别器等资源由监控服务工作线程创建、释放；结束服务会取消采样、注销监听、关闭识别器、释放虚拟显示和图像读取器，停止 MediaProjection 并退出工作线程。

配置重建时，旧 Activity 仍销毁控制器并停止 OCR，保留的 ViewModel 继续持有定位会话。普通模拟的新页面没有自动重启 OCR 的路径，用户暂停后恢复或重新启动会再次经过 `onSimulationStarting`。步数联动的新页面会通过 `requestActivityRecognitionAndStart` 恢复传感器监听，监听注册成功后由 `beginRealRunLink` 调用 `onSimulationStarting`。录屏授权结果若跨重建送达，新的控制器只处理由自己发起的待定授权，见 §7.1。

#### 相关入口与限制

神秘功能入口位于运行页参数面板中的「神秘功能」分组；配置保存在 `simulation_prefs_store`，打卡映射使用 JSON 字符串。切线调用仍经 RouteRunViewModel 和 RouteSimulationEngine 的正常路线切换通路。[MysteryRuntimeController.java](../app/src/main/java/com/acooldog/toolbox/mystery/runtime/MysteryRuntimeController.java)、[MysteryMonitorBridge.java](../app/src/main/java/com/acooldog/toolbox/mystery/service/MysteryMonitorBridge.java)、[MysteryFrameDiffFilter.java](../app/src/main/java/com/acooldog/toolbox/mystery/service/MysteryFrameDiffFilter.java) 和 [MysteryScreenMonitorService.java](../app/src/main/java/com/acooldog/toolbox/mystery/service/MysteryScreenMonitorService.java) 可定位控制器、回调、差分和采集实现。领域层的解析器、匹配状态机为纯 Java。JVM 测试只覆盖这些领域算法，不覆盖 Android 服务、权限、设备 OCR 或运行页 UI。

### 3.10 配置导出与导入

设置页以 §2.13 的备份入口发起操作。

#### 导出路径

用户通过 `CreateDocument` 选择目标文件。后台在应用缓存目录创建临时文件，按 UTF-8 字节数限制逐段序列化信封，逐条从仓储读路线并校验路线格式。完成后再打开 SAF 目标，优先请求 `wt` 截断模式并复制已完整生成的临时信封，最后清理临时文件。信封生成或预检失败时尚未打开目标文档。

provider 拒绝 `wt` 时尝试 `w`。回退仅在输出为 `FileOutputStream` 且普通文件位置安全时显式截断，无法验证截断能力的 provider 流会失败，避免把新信封接在旧文件内容之后。文件描述符 fsync 返回 `SyncFailedException` 时记录警告；其他读写错误记录异常并向界面报告失败。

#### 导入、预检与确认

用户通过 `OpenDocument` 选择备份文件。后台以严格 UTF-8 读取并限制 64 MiB，`BackupEnvelopeCodec` 按 §4.4 的信封格式解码。

预检逐条验证路线 ID、目标路径、8 MiB 上限、JSON、坐标和至少两个路线点，并按两套存储各自的规则验证设置。预检通过后，确认框显示新增路线数、同 ID 覆盖数、有效设置数和缺失路线引用。预检阶段不应用本次备份，读取仓储时仍可能先恢复上一笔未完成事务。

预检通过后显示确认框，可以取消，点击框外不会关闭。确认后取得路线仓储锁，先恢复先前未完成的事务。发布撤销日志前会读取并校验将被覆盖的本机路线，原文件损坏会阻止本次覆盖。日志记录旧路线原文、两套设置快照及新增文件标记。随后逐条原子写入路线，再依次提交模拟偏好与默认偏好。未收录于备份的本机路线保留。

```mermaid
flowchart TD
    A[SAF 选择文件] --> B[后台严格 UTF-8 读取并执行 64 MiB 限制]
    B --> C{信封、路线和设置全量预检通过}
    C -->|否| X[提示失败，不应用本次备份]
    C -->|是| D[显示新增、覆盖、设置统计及缺失引用警告]
    D --> E{确认导入}
    E -->|取消| Z[清除待确认状态，不应用本次备份]
    E -->|确认| F[获取仓储锁]
    F --> G["恢复遗留事务，校验待覆盖的旧路线"]
    G -->|失败| X
    G --> H["原子发布撤销日志"]
    H --> I["逐条原子写入路线，依次提交两套设置"]
    I --> K{"写入与日志移出均成功"}
    K -->|是| L["报告成功"]
    K -->|否| M["尝试恢复旧路线、移除新增路线并恢复设置，报告失败"]
    H -.->|进程中断，或回滚失败| O["后续仓储操作发现待处理日志"]
    O --> P["重试恢复"]
    P -->|成功| Q["继续仓储操作"]
    P -->|失败| R["保留日志并报告仓储错误"]
```

仓储在开始写入路线或设置前，以同目录原子重命名发布 `.restore-pending`。两套设置的 `commit()` 都成功后，仓储才原子移出日志并尝试清理。写入、设置提交或移出日志失败时，`BackupService.apply` 尝试恢复。恢复会逐条还原旧路线或移除本批新增文件，再恢复设置，成功后移出日志。恢复失败时原异常附带回滚异常，日志留待后续仓储访问重试。

#### 回调与重载

协调器将结果投递到主线程。`SettingsBackupViewModel` 在配置重建期间继续接收结果，最终清除后丢弃回调。`apply` 完成时推进 `settingsRevision`，解析失败和取消确认不会推进。`MainActivity` 据此刷新路线库，`SettingsScreen` 结合 `externalRevision` 与默认偏好监听重读设置。

导入直接提交持久设置，正在运行的 RouteRunViewModel、ServiceGateway 或 ServiceGo 是否重新加载相关值，取决于已有显式配置重载及模拟生命周期，不保证当前运行立即应用每项导入值。

## 4. 数据流与存储格式

### 4.1 路线 JSON

仓储当前写入缩进 JSON 对象。普通未共享路线不写可选的 `share` 字段。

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

编解码由 [RouteJsonCodec.java](../app/src/main/java/com/acooldog/toolbox/route/data/RouteJsonCodec.java) 和 [RoutePointJsonCodec.java](../app/src/main/java/com/acooldog/toolbox/route/data/RoutePointJsonCodec.java) 实现。旧的顶层点数组仍可读取。点位解析兼容现行键 `bdLongitude`、`bdLatitude`、`wgsLongitude`、`wgsLatitude`，以及历史键 `bdLng`、`bdLat`、`longitude`、`latitude`、`lng`、`lat`、`gpsLongitude`、`gpsLatitude`、`wgsLng` 和 `wgsLat`。缺失一套经纬度时根据另一套坐标转换补齐；坐标和海拔必须有限且在允许范围内。地图回调产生 BD-09 点时由 MapUtils 转换补齐 WGS。地图显示使用 BD-09，系统位置注入使用 WGS。

### 4.2 文件和 Android 偏好

| 数据 | 存储位置及内容 | 写入与读取入口 |
|---|---|---|
| 本地路线 | 优先 `getExternalFilesDir("routes")`，不可用时回退到 `filesDir/routes`。按路线文件名作为 ID。 | 唯一入口为 [FileRouteRepository.java](../app/src/main/java/com/acooldog/toolbox/route/data/FileRouteRepository.java)。仓储读取、原始文本备份和写入都经该对象。 |
| 模拟设置 | 名称为 `simulation_prefs_store` 的专用 SharedPreferences，包括路线模式和速度、步频、循环、上次路线、扰动、NMEA、NETWORK provider、提醒、悬浮窗、NFC 配置以及神秘功能配置。 | [SimulationPrefsStore.java](../app/src/main/java/com/acooldog/toolbox/config/SimulationPrefsStore.java) 的 `get*`、`save*`、备份快照和导入方法。 |
| 设置页偏好 | Android 默认 SharedPreferences，包括设置页选项和外观显示。导入备份只允许变更 `DEFAULT_STORE_KEYS` 中的 10 个键。 | [SettingsScreen.kt](../app/src/main/java/com/acooldog/toolbox/ui/SettingsScreen.kt) 使用默认 PreferenceManager；备份桥接为 [BackupSettingsStores.java](../app/src/main/java/com/acooldog/toolbox/backup/data/BackupSettingsStores.java)。 |
| 更新检查状态 | 默认 SharedPreferences 中自动检查时间 `pref_last_auto_check_time` 与忽略标签 `pref_ignored_gitee_release`。 | [MainActivity.kt](../app/src/main/java/com/acooldog/toolbox/MainActivity.kt) 直接读写，不属于设置备份白名单。 |
| 内部账号 | 单独的 `internal_auth_store`，保存 token 和账号资料。 | [InternalAuthStore.java](../app/src/main/java/com/acooldog/toolbox/config/InternalAuthStore.java)。与两套设置分开，且不进入设置备份。 |
| 应用日志 | `getExternalFilesDir("Logs")/跑都不跑.log`，XLog 写入并清理超过三天的日志。 | [GoApplication.java](../app/src/main/java/com/acooldog/toolbox/GoApplication.java) 初始化；FileProvider 只暴露内部和外部路线目录，定义于 [provider_paths.xml](../app/src/main/res/xml/provider_paths.xml)。 |
| 共享隐私路线预览 | 仅内存中的 `RouteDefinition`，其文件字段构造为 cache 路径；当前隐私预览逻辑不写入该缓存文件。 | [RouteRunActivity.java](../app/src/main/java/com/acooldog/toolbox/RouteRunActivity.java) 的 `loadSharedRouteForSimulation`。 |

路线库按最后修改时间倒序显示 `.route.json` 与 `.json` 文件。坏文件或不足两个点的路线在列表扫描中跳过并报告，而不是阻止其余路线显示。新路线文件名由规范化后的名称生成；重名时追加 UUID，ID 仍是文件名。改显示名称时保留原 ID 与创建时间。

路线读写上限为 8 MiB。仓储先写同目录临时文件并同步，再原子替换目标文件。普通仓储路径拒绝目录分隔符、非 JSON 文件名和规范路径逃逸。备份在此基础上检查控制字符、空白名称、UTF-8 文件名长度和目标文件类型，详见 §4.4。

### 4.3 位置数据流

```text
路线文件或地图回调
  -> RoutePoint 同时持有 BD-09 与 WGS 经纬度
  -> RouteSimulationEngine 生成 SimulationFrame
  -> RouteRunViewModel 推送帧的 WGS 坐标、海拔、速度和方向
  -> ServiceGateway 缓存或转发位置
  -> ServiceGoBinder 投递到 ServiceGo 定位 HandlerThread
  -> 创建 Android Location 并注入 GPS 测试 provider
  -> 按配置选择是否注入 NETWORK 测试 provider
```

地图绘制和 marker 使用 BD-09。地图输入点由 [RouteCreateActivity.java](../app/src/main/java/com/acooldog/toolbox/RouteCreateActivity.java) 经 MapUtils 转换补齐 WGS；路线 JSON 解码也会在缺少一套坐标时转换补全。进入定位通路后使用 WGS，避免将 BD-09 误当作系统经纬度。关键代码为 [RoutePoint.java](../app/src/main/java/com/acooldog/toolbox/route/domain/model/RoutePoint.java)、[RouteRunViewModel.java](../app/src/main/java/com/acooldog/toolbox/route/presentation/RouteRunViewModel.java) 的 `advanceSimulationOnceAndGetFrame`、[ServiceGateway.java](../app/src/main/java/com/acooldog/toolbox/route/presentation/ServiceGateway.java)、[ServiceGo.java](../app/src/main/java/com/acooldog/toolbox/service/ServiceGo.java) 的 `ServiceGoBinder.setMotion` 与位置注入方法。

### 4.4 配置备份信封 JSON（version 1）

信封由 [BackupEnvelope.java](../app/src/main/java/com/acooldog/toolbox/backup/domain/BackupEnvelope.java) 表示。`version` 当前必须为 `1`，另有 `exportedAt`、`settings` 和 `routes`。设置条目保存存储名、键、类型和值。路线条目含路线文件 ID 与路线 JSON 原始文本。示例省略了无关设置项。

```json
{
  "version": 1,
  "exportedAt": 1734096000000,
  "settings": [
    {"store": "simulation", "key": "route_mode", "type": "string", "value": "speed"},
    {"store": "default", "key": "setting_walk", "type": "string", "value": "1.2"}
  ],
  "routes": [
    {"id": "操场外圈.route.json", "content": "{...原始路线文件文本...}"}
  ]
}
```

#### 格式与兼容规则

- 设置值仅支持 `string`、`int`、`long`、`float` 和 `boolean`。整数接受 Android JSON 可能生成的 `Double` 与 JVM JSON 可能生成的 `BigDecimal`，但必须是范围内的精确整数。浮点值拒绝非有限值和转换后溢出。
- 当前版本之外的信封版本、未知设置存储名、未知类型、类型和值不匹配、错误数组或元素类型均拒绝。JSON 后有额外非空内容、重复路线 ID、同一存储中的重复 `(store, key)`、缺少必需字符串或非法路线 ID同样拒绝。
- 未知顶层字段忽略，缺省的 `settings` 或 `routes` 字段当作空数组；若字段存在但类型错误则拒绝。路线 `content` 必须是字符串。路线文本是信封中的不透明字符串，备份编解码器不重建路线 JSON，因此有效 UTF-8 路线经过导入和导出可保留原格式与字段顺序。
- 路线 ID 必须以 `.json` 结尾，不能含斜线、反斜线或控制字符，UTF-8 编码长度最多 255 字节；去掉扩展名后的名称不能是空白、`.` 或 `..`。仓储还校验规范路径落在路线目录且目标不是符号链接，并以现行路线编解码器验证内容、坐标与至少两个点。

#### 两套设置及向后兼容

模拟设置采用 `simulation` 存储名，设置页默认偏好采用 `default` 存储名。[BackupSettingsStores.java](../app/src/main/java/com/acooldog/toolbox/backup/data/BackupSettingsStores.java) 分别桥接二者。不会导出内部账号、更新检查状态或其他不在白名单内的默认 SharedPreferences。

模拟设置类型表来自 [SimulationPrefsStore.java](../app/src/main/java/com/acooldog/toolbox/config/SimulationPrefsStore.java)。包含路线运行参数、NMEA/NETWORK provider、提醒、悬浮窗、NFC 配置、神秘功能开关、入口策略及打卡映射。导出仅包含当前偏好中存在且属于备份类型表的持久键；导入对当前已知键按声明类型检查，同时容许未知键携带受支持的基本类型以兼容扩展。导入按快照替换持久配置，快照缺失的持久键移除后由应用默认值生效。`route_completion_pending` 是运行时待确认状态，导出及导入均排除，恢复本机原值。

设置页默认偏好的 10 键为以下各项。

- `setting_appearance_mode`，字符串。
- `setting_appearance_monet`，布尔值。
- `setting_walk`、`setting_run`、`setting_bike`、`setting_lat_max_offset`、`setting_lon_max_offset` 和 `setting_pos_history`，字符串。
- `setting_random_offset` 和 `setting_log_off`，布尔值。

导出时，白名单内的外观键缺失会补入 `system` 与 `true`，其余键仅在本机存在时导出。导入时，备份缺失的外观键沿用本机当前值（从未设置时写入上述默认值），其余缺失的白名单键移除。白名单外默认偏好不参与写入。两个存储各自执行覆盖规则，即使对应设置数组缺省或为空亦然。

引用检查使用本机已有路线 ID（按普通 JSON 文件名枚举）与备份路线 ID 的并集。`route_last_id` 或 `route_mystery_mappings_json` 引用缺失时显示警告并允许确认导入，格式损坏的映射缓存按无有效引用处理。

#### 预检、写入和失败恢复

信封与路线文件分别按 64 MiB 和 8 MiB 校验。SAF 读写模式、全量预检及结果刷新见 §3.10。

`BackupService.parse` 校验信封、两套设置及每条路线。`BackupService.apply` 取得仓储锁，恢复已有事务并发布撤销日志后写入。路线落盘时，仓储会再次校验文本、大小和目标路径。

撤销日志发布与恢复流程见 §3.10。日志快照遵循上述导出范围，例如模拟存储中未列入导出类型表的键不会写入日志，默认偏好中原本缺失的外观键会以默认值纳入快照。

`.restore-pending` 的恢复可以重试。逐文件原子替换及两套 `SharedPreferences.commit()` 仍分步执行。断电、介质故障、权限变更和空间不足会影响恢复，遇到错误时查阅 §8。

## 5. 构建、配置和运行方式

### 5.1 Gradle 结构与环境要求

根项目名是 `RouteCore`，默认只包含 `:app`，见 [settings.gradle](../settings.gradle)。传入 `-PenableLocalTestKits=true` 且对应目录存在时，才会加入 `algorithm-test-kit` 和 `sensor-test-engine`。

构建环境使用 JDK 17、Android SDK Platform 37、Build-Tools 36.1.0 和 Android Gradle Plugin 8.13.2，Gradle Wrapper 为 8.14.3，Kotlin Gradle Plugin 与 Compose Compiler Plugin 为 2.5.0，见 [gradle-wrapper.properties](../gradle/wrapper/gradle-wrapper.properties) 与根 [build.gradle](../build.gradle)。工程声明 NDK `26.2.11394342`，并在仓库配置中同时使用阿里云镜像和 Google Maven、Maven Central。打开工程时应选择仓库根目录。

[gradle.properties](../gradle.properties) 启用了配置缓存和 AndroidX，当前 `compileSdk 37` 超出 AGP 8.13.2 的官方推荐范围，构建通过 `android.suppressUnsupportedCompileSdk=37,37.0` 压制该提示。

### 5.2 Android 构建参数与依赖

[app/build.gradle](../app/build.gradle) 中 `applicationId` 为 `com.xkstudio.bupao`，namespace 为 `com.acooldog.toolbox`，minSdk 28，targetSdk 36，compileSdk 37，Java 与 Kotlin 目标版本 17，仅打包 `arm64-v8a`。

Release 开启 R8 压缩、混淆和资源收缩，并启用 multiDex。Debug 只有在两个本地测试模块都存在时才将 `ENABLE_ALGORITHM_TEST` 设为 true。APK 文件名统一为 `bupao_arm64_v8a_<versionName>.apk`，Debug 与 Release 分别输出到 `app/build/outputs/apk/debug/` 和 `app/build/outputs/apk/release/`。

主要依赖包括 Jetpack Compose BOM 2025.12.00、mochi-compose 与 mochi-icons 0.3.0、百度地图 Android SDK 7.6.5（`app/libs/BaiduLBS_Android.jar` 与 `arm64-v8a` native 库）、离线中文 OCR `com.google.mlkit:text-recognition-chinese:16.0.1`、OkHttp 4.12.0、xLog 1.11.1 和 Markwon 4.6.2。JVM 测试使用 JUnit 4，路线存储回归测试使用 `org.json:json:20240303`。

### 5.3 本地配置

`local.properties`、`signing.properties` 与 keystore 不随仓库提供，`local.properties` 模板见 [local.properties.example](../local.properties.example)。百度地图 AK、百度安全码与共享后端地址按 `local.properties`、Gradle project property、环境变量的优先级读取，空值回退为空字符串，见 [app/build.gradle](../app/build.gradle) 的 `readLocalConfig`。

`MAPS_API_KEY` 同时写入 Manifest 占位符和 `BuildConfig`，留空时仍可完成构建，但会影响百度地图及定位 SDK 的初始化与使用，不影响 ServiceGo 的模拟定位注入。`MAPS_SAFE_CODE` 写入 `BuildConfig.MAPS_SAFE_CODE`，格式为 `SHA1;包名`。申请百度 AK 时应绑定实际 `applicationId` `com.xkstudio.bupao`，不要沿用模板中的旧包名。未配置 `SHARE_API_BASE_URL` 时，模拟设置上传与下载会提示先配置该地址。

### 5.4 构建、测试与签名

PowerShell 构建与测试入口如下。

```powershell
.\gradlew.bat :app:assembleDebug
.\gradlew.bat :app:testDebugUnitTest
.\gradlew.bat :app:assembleRelease
.\gradlew.bat :app:lintDebug :app:lintRelease
```

本地自定义签名时，将 [signing.properties.example](../signing.properties.example) 复制为 `signing.properties`，填写 `STORE_FILE`、`STORE_PASSWORD`、`KEY_ALIAS`、`KEY_PASSWORD`，并准备对应 keystore。keystore 与 `signing.properties` 同时存在时，Debug 与 Release 都应用 `signingConfigs.local`。未提供 keystore 时 Debug 使用系统默认调试签名，Release 不会应用自定义签名配置。

### 5.5 CI、发布与更新约束

[ci.yml](../.github/workflows/ci.yml) 在 push 或 PR 到 `main` 以及手动触发时执行 Debug/Release 编译、JVM 单元测试、Debug/Release Lint 并上传报告与 APK，不发布版本。签名与百度地图 AK 均可通过可选 Secrets 注入，未配置时仍可完成编译验证。

独立发布工作流由 `v*` tag 推送或手动触发。手动触发时也必须选择已存在、格式有效的版本 tag。工作流验证 tag 与 `versionName` 一致，按稳定版或预发布规则检查 `update.json`，再注入必需的 `BUPAO_RELEASE_*` 正式签名。随后执行 `testReleaseUnitTest` 与 `assembleRelease`，校验 APK 存在且签名 SHA-1 匹配后发布 GitHub Release 并上传 APK。 [release.yml](../.github/workflows/release.yml) · [发布指南](RELEASE.md)

正式 tag 要求 `update.json` 版本与 tag 一致，且清单下载 URL 的末段与 APK 文件名一致。预发布 tag 保留正式清单版本，发布为 GitHub 预发布且不设为最新。客户端如何筛选稳定版本与下载地址见 §2.11。 [update.json](../update.json)

## 6. 测试覆盖地图

当前仓库包含 12 个 JVM 测试类，共 164 个 `@Test` 方法。统计依据为 `app/src/test` 下提交的测试源码，不表示本轮运行了完整测试套件。

| 范围 | 覆盖内容与测试位置 |
|---|---|
| 路线模拟引擎 | 速度与步频、动态强度、路径和海拔扰动、运行中更新路线与循环数、路线切换连续性、最近点或首点进入、队列切换、转场重定向、低速转场、海拔桥接和无效路线。见 [RouteSimulationEngineTest.java](../app/src/test/java/com/acooldog/toolbox/route/domain/service/RouteSimulationEngineTest.java)、[RouteSimulationEngineSwitchTest.java](../app/src/test/java/com/acooldog/toolbox/route/domain/service/RouteSimulationEngineSwitchTest.java)。 |
| 路线仓储 | 正常路线与损坏文件的扫描、重复命名、重命名保留 ID 和创建时间、导入校验、非法坐标、8 MiB 限制、路径穿越和符号链接防护。失败替换用超长路线名触发大小错误并检查原文件保留及临时文件清理，没有直接模拟底层原子移动失败。还覆盖原始路线文本往返、ID 枚举与预检，以及新仓储实例首次读取时对中断导入的恢复。见 [FileRouteRepositoryTest.java](../app/src/test/java/com/acooldog/toolbox/route/data/FileRouteRepositoryTest.java)。 |
| 编辑与吸附 | 均匀插点、直角平滑、投影插点、关键点保护和过期吸附响应。见 [RouteEditUtilsTest.java](../app/src/test/java/com/acooldog/toolbox/route/domain/service/RouteEditUtilsTest.java)、[SnapRequestTest.java](../app/src/test/java/com/acooldog/toolbox/route/domain/service/SnapRequestTest.java)。 |
| 更新检查 | 语义版本和预发布版本排序、manifest 解析与可信下载地址、错误 APK 回退到 Releases 页面，以及自动检查的首次触发、24 小时节流和时钟回拨。见 [GiteeReleaseCheckerTest.java](../app/src/test/java/com/acooldog/toolbox/update/GiteeReleaseCheckerTest.java)、[UpdateCheckPolicyTest.java](../app/src/test/java/com/acooldog/toolbox/update/UpdateCheckPolicyTest.java)。 |
| 神秘功能领域层 | 文字行与状态解析、距离和图标清理、精确名称匹配、候选两帧确认、映射与策略更新、手动换线及完整打卡与回切状态。未覆盖 MediaProjection、Android 服务、实际 OCR 识别、服务生命周期与界面。见 `app/src/test/java/com/acooldog/toolbox/mystery/domain/` 下三个测试类。 |
| 备份领域层 | 信封编解码、Android 与桌面 JSON 整数表示兼容、原始路线文本往返、键与 ID 去重、类型和结构拒绝；导入全量预检、路线先于设置、失败回滚、保留未引用本机路线、缺失引用警告及字节数限制。仓储测试还验证中断后按日志恢复。未对所有实际存储故障或 SAF provider 做自动故障注入。见 [BackupEnvelopeCodecTest.java](../app/src/test/java/com/acooldog/toolbox/backup/domain/BackupEnvelopeCodecTest.java)、[BackupServiceTest.java](../app/src/test/java/com/acooldog/toolbox/backup/domain/BackupServiceTest.java) 和 [FileRouteRepositoryTest.java](../app/src/test/java/com/acooldog/toolbox/route/data/FileRouteRepositoryTest.java)。 |

当前仓库没有 `app/src/androidTest` 测试源码。以下 Android 集成路径没有自动化测试。

- `MainActivity`、`RouteCreateActivity`、`RouteRunActivity` 与 Compose UI，包括草稿重建、运行控制和完成提醒。
- `RouteRunViewModel` 的 Android 会话编排、`ServiceGateway`、`ServiceGo`、系统测试 provider 与悬浮窗。
- `MysteryRuntimeController`、`MysteryScreenMonitorService`、MediaProjection 与设备端 OCR。
- `SettingsBackupViewModel`、`BackupCoordinator`、SAF 文档交互与 Android 偏好提交。
- Android NFC Intent 及共享 API 的真实网络交互。

历史记录中，神秘功能在 `0308e7e` 基线上做过 Android 15 真机验证，配置备份在 `3d19ec3` 基线上做过 CI 和真机验证。本轮对 `2fe75a9` 只做了源码和文档检查，未运行构建、自动化测试、APK 安装或真机验证。

## 7. 风险与改进点

### 7.1 运行服务生命周期

定位会话的启动、结束与清理已由 ViewModel 和网关统一处理，见 §2.5.2 与 §2.6。设备回归关注任务移除、模拟定位权限撤销、页面在后台完成时的前台恢复，以及 provider 与 WakeLock 的回收。

OCR 回归需覆盖 §3.9 的两条重建分支。普通模拟重建后需要显式恢复或重启来重新进入授权路径，步数联动则在重新注册传感器后进入该路径。授权弹窗跨重建返回时，新控制器的 `permissionPending` 初始为 false，可能忽略旧请求的结果。 [MysteryRuntimeController.java](../app/src/main/java/com/acooldog/toolbox/mystery/runtime/MysteryRuntimeController.java)

### 7.2 暂停后的定位行为

暂停后 ServiceGo 周期注入已保存位置是当前实现，详见 §2.5.2。设备回归可用坐标保持、恢复推进及主动结束后 provider 清理来检查这三个阶段。

### 7.3 实时编辑与设置草稿的持久化边界

运行页临时编辑的原始快照经 ViewModel 跨配置重建保存。关闭编辑后恢复快照，持久修改入口见 §2.5.3。

模拟参数表单每次打开时创建 `SimulationDraft`，该草稿由当前页面和弹窗回调持有。确认时 `saveSimulationSettings` 校验并保存，同时更新运行配置及服务设置。下载的共享参数先填入草稿，上传从草稿取值。未确认表单没有跨配置重建恢复路径。 [RouteRunActivity.java](../app/src/main/java/com/acooldog/toolbox/RouteRunActivity.java) · [SimulationDraft.kt](../app/src/main/java/com/acooldog/toolbox/ui/SimulationDraft.kt)

### 7.4 页面职责与异步边界

基线中的 `RouteRunActivity.java` 共 2,816 行，仍负责地图、路线选择与切换、共享请求、NFC 派发、步数联动、完成提醒、悬浮窗和表单协调。运行 tick、路线队列和服务桥接已有独立边界，页面调整时可沿用对应 ViewModel、网关与 Compose 控件。 [RouteRunActivity.java](../app/src/main/java/com/acooldog/toolbox/RouteRunActivity.java) · [RouteRunViewModel.java](../app/src/main/java/com/acooldog/toolbox/route/presentation/RouteRunViewModel.java) · [ServiceGateway.java](../app/src/main/java/com/acooldog/toolbox/route/presentation/ServiceGateway.java)

路线文件读取和写入由 [RouteListViewModel.java](../app/src/main/java/com/acooldog/toolbox/route/presentation/RouteListViewModel.java)、[RouteCreateViewModel.java](../app/src/main/java/com/acooldog/toolbox/route/presentation/RouteCreateViewModel.java) 或页面的单线程执行器调度。结果通过主线程 Handler、`postValue` 或 UI 回调发布。尤其是文件 IO、网络请求、铃声扫描和 OCR 不应移到 UI 线程。共享预设和铃声的加载回调由运行页的 `canPresentResult` 检查草稿与弹窗的展示状态。

### 7.5 设置和路线存储边界

保持 §4.2 的两套设置存储与单一路线仓储边界。模拟存储与默认白名单的覆盖规则见 §4.4。

若备份恢复中断，仓储的 `.restore-pending` 日志用于恢复旧路线文本和设置快照。仓储访问发现日志时会尝试恢复，不要手工删除日志、绕过仓储写路线 JSON 或把单条导入的损坏文件自动清理。普通路线扫描会隔离无法解码或点数不足的文件并报告跳过，不会修复它们。

### 7.6 尚未接通的页面入口

入口判断依据是 [AndroidManifest.xml](../app/src/main/AndroidManifest.xml)、Activity 中的实际调用和 Compose 回调绑定。字符串、旧布局或孤立方法不能单独证明用户可达。

- [RouteRunActivity.java](../app/src/main/java/com/acooldog/toolbox/RouteRunActivity.java) 中的 `loadSharedRoutes`、`simulateCampusRunEntry` 有实现，但源码检索未找到 UI 回调调用方。隐私共享路线预览依赖运行页收到共享 ID 的 Intent，然而 [AndroidManifest.xml](../app/src/main/AndroidManifest.xml) 将该 Activity 设为非导出，仓库内也未发现构造该共享 Intent 的调用方。不能把这些方法当作目前可直接打开的页面。
- [ReadNfcPayloadUseCase.java](../app/src/main/java/com/acooldog/toolbox/nfc/domain/ReadNfcPayloadUseCase.java) 与 [AndroidNfcPayloadReader.java](../app/src/main/java/com/acooldog/toolbox/nfc/data/AndroidNfcPayloadReader.java) 已实现，未发现已接入的 Activity 读取入口。模拟页保留 NFC 配置和载荷派发代码，也保留从 Intent 接收待派发载荷的分支。判断完整用户路径前须继续确认 Intent 的调用方，不能据此宣称外部读取流程已接通。
- 账号资料、登录结果、使用提示与 Word 导入等共享领域类型仍在源码中。本次没有从清单与调用方核实出对应的登录、提示或 Word 导入页面。共享参数表单的上传和下载回调则可在 [SimulationSettingsSheet.kt](../app/src/main/java/com/acooldog/toolbox/ui/SimulationSettingsSheet.kt) 与 [RouteRunActivity.java](../app/src/main/java/com/acooldog/toolbox/RouteRunActivity.java) 中定位。
- [RouteFloatingMiniMapView.java](../app/src/main/java/com/acooldog/toolbox/RouteFloatingMiniMapView.java) 与 [NmeaGenerator.java](../app/src/main/java/com/acooldog/toolbox/location/NmeaGenerator.java) 有实现，源码检索没有发现创建或调用方。路线运行页另有独立的 Compose 浮窗，不要把旧 View 类当作它的入口。
构建参数 `MAPS_SAFE_CODE` 会写入 BuildConfig。运行时代码未读取该字段。 [app/build.gradle](../app/build.gradle)

## 8. 按故障现象定位文件

| 故障现象 | 首先检查 | 接着检查 |
|---|---|---|
| 首页未显示路线或最近路线未刷新 | [MainActivity.kt](../app/src/main/java/com/acooldog/toolbox/MainActivity.kt) 的 `onResume` 与 `routeListViewModel.refresh` | [RouteListViewModel.java](../app/src/main/java/com/acooldog/toolbox/route/presentation/RouteListViewModel.java) 的 `refresh/execute`、[HomeScreen.kt](../app/src/main/java/com/acooldog/toolbox/ui/HomeScreen.kt) |
| 百度地图未初始化或权限状态异常 | [GoApplication.java](../app/src/main/java/com/acooldog/toolbox/GoApplication.java)、[AndroidManifest.xml](../app/src/main/AndroidManifest.xml) | [build.gradle](../app/build.gradle)、[MainActivity.kt](../app/src/main/java/com/acooldog/toolbox/MainActivity.kt)、[GoUtils.java](../app/src/main/java/com/acooldog/toolbox/utils/GoUtils.java)、[MockLocationPermissionManager.java](../app/src/main/java/com/acooldog/toolbox/location/MockLocationPermissionManager.java) |
| 绘制点偏移或路线 JSON 坐标失效 | [RouteCreateActivity.java](../app/src/main/java/com/acooldog/toolbox/RouteCreateActivity.java) 的 `buildRoutePoint` | [MapUtils.java](../app/src/main/java/com/acooldog/toolbox/utils/MapUtils.java) 的坐标转换、[RoutePointJsonCodec.java](../app/src/main/java/com/acooldog/toolbox/route/data/RoutePointJsonCodec.java) 的 `decode` |
| 绘制点不能撤销或重做 | [RouteCreateViewModel.java](../app/src/main/java/com/acooldog/toolbox/route/presentation/RouteCreateViewModel.java) 的历史栈 | [RouteCreateActivity.java](../app/src/main/java/com/acooldog/toolbox/RouteCreateActivity.java) 的工具回调、[RouteEditUtils.java](../app/src/main/java/com/acooldog/toolbox/route/domain/service/RouteEditUtils.java) |
| 编辑已有路线时页面卡住或显示缺失 | [RouteCreateActivity.java](../app/src/main/java/com/acooldog/toolbox/RouteCreateActivity.java) 的 `loadEditingRouteIfNeeded/dispatchTouchEvent` | [RouteCreateViewModel.java](../app/src/main/java/com/acooldog/toolbox/route/presentation/RouteCreateViewModel.java) 的 `open/initializeDraft`、[FileRouteRepository.java](../app/src/main/java/com/acooldog/toolbox/route/data/FileRouteRepository.java) 的 `getRoute` |
| 吸附没有加点、重复点或延迟后错误加点 | [RouteCreateActivity.java](../app/src/main/java/com/acooldog/toolbox/RouteCreateActivity.java) 的 `requestSnappedPoint/initRoutePlanSearch/applySnappedWalkingResult` | [SnapRequest.java](../app/src/main/java/com/acooldog/toolbox/route/domain/service/SnapRequest.java)、[SnapRequestTest.java](../app/src/test/java/com/acooldog/toolbox/route/domain/service/SnapRequestTest.java)、百度搜索回调和主线程派发 |
| POI 搜索无结果或选择后没有落点 | [RouteCreateActivity.java](../app/src/main/java/com/acooldog/toolbox/RouteCreateActivity.java) 的 `requestPoiSearch/buildPoiItems/onSearchPick` | [CreatePanelState.kt](../app/src/main/java/com/acooldog/toolbox/ui/CreatePanelState.kt)、[CreatePanel.kt](../app/src/main/java/com/acooldog/toolbox/ui/CreatePanel.kt)、[activity_route_create.xml](../app/src/main/res/layout/activity_route_create.xml) |
| 记录路线没有点或间隔异常 | [RouteCreateActivity.java](../app/src/main/java/com/acooldog/toolbox/RouteCreateActivity.java) 的 `initLocationClient/appendRecordedLocation/startRecordScheduler` | [RouteCreateViewModel.java](../app/src/main/java/com/acooldog/toolbox/route/presentation/RouteCreateViewModel.java) 的 `addPoint`、记录间隔偏好 |
| 保存失败或编辑后 ID 改变 | [RouteCreateActivity.java](../app/src/main/java/com/acooldog/toolbox/RouteCreateActivity.java) 的 `showSaveDialog` | [RouteCreateViewModel.java](../app/src/main/java/com/acooldog/toolbox/route/presentation/RouteCreateViewModel.java)、[SaveRouteUseCase.java](../app/src/main/java/com/acooldog/toolbox/route/domain/usecase/SaveRouteUseCase.java)、[UpdateRouteUseCase.java](../app/src/main/java/com/acooldog/toolbox/route/domain/usecase/UpdateRouteUseCase.java)、[FileRouteRepository.java](../app/src/main/java/com/acooldog/toolbox/route/data/FileRouteRepository.java) |
| 单条路线损坏但其他路线仍可用 | [RouteListViewModel.java](../app/src/main/java/com/acooldog/toolbox/route/presentation/RouteListViewModel.java) 的扫描结果处理 | [FileRouteRepository.java](../app/src/main/java/com/acooldog/toolbox/route/data/FileRouteRepository.java) 的 `scanRoutes/readRoute`、[RouteJsonCodec.java](../app/src/main/java/com/acooldog/toolbox/route/data/RouteJsonCodec.java)、[RoutePointJsonCodec.java](../app/src/main/java/com/acooldog/toolbox/route/data/RoutePointJsonCodec.java) |
| 路线导入失败或同一批次部分成功 | [MainActivity.kt](../app/src/main/java/com/acooldog/toolbox/MainActivity.kt) 的两个文档选择器 | [RouteListViewModel.java](../app/src/main/java/com/acooldog/toolbox/route/presentation/RouteListViewModel.java) 的 `importSingle/importRoutes`、[ImportRouteUseCase.java](../app/src/main/java/com/acooldog/toolbox/route/domain/usecase/ImportRouteUseCase.java)、[FileRouteRepository.java](../app/src/main/java/com/acooldog/toolbox/route/data/FileRouteRepository.java) |
| 文件超限、路径越界、临时文件或覆盖异常 | [FileRouteRepository.java](../app/src/main/java/com/acooldog/toolbox/route/data/FileRouteRepository.java) 的 `readText/resolveRouteFile/writeBytes` | [RouteFileId.java](../app/src/main/java/com/acooldog/toolbox/route/domain/repository/RouteFileId.java)、[FileRouteRepositoryTest.java](../app/src/test/java/com/acooldog/toolbox/route/data/FileRouteRepositoryTest.java) |
| 路线扫描期间备份恢复失败 | [RouteModule.java](../app/src/main/java/com/acooldog/toolbox/route/presentation/RouteModule.java) 的 `setRecovery` | [FileRouteRepository.java](../app/src/main/java/com/acooldog/toolbox/route/data/FileRouteRepository.java) 的 `checkRecovery/recoverImport`、[BackupService.java](../app/src/main/java/com/acooldog/toolbox/backup/domain/BackupService.java)、[BackupSettingsStores.java](../app/src/main/java/com/acooldog/toolbox/backup/data/BackupSettingsStores.java) |
| 模拟速度或步频不符合预期 | [RouteRunActivity.java](../app/src/main/java/com/acooldog/toolbox/RouteRunActivity.java) 的 `buildSimulationConfig` | [RouteSimulationConfig.java](../app/src/main/java/com/acooldog/toolbox/route/domain/model/RouteSimulationConfig.java)、[RouteSimulationEngine.java](../app/src/main/java/com/acooldog/toolbox/route/domain/service/RouteSimulationEngine.java) 的速度解析、[RouteSimulationEngineTest.java](../app/src/test/java/com/acooldog/toolbox/route/domain/service/RouteSimulationEngineTest.java) |
| 切线跳点、路线队列不前进或过渡异常 | [RouteRunViewModel.java](../app/src/main/java/com/acooldog/toolbox/route/presentation/RouteRunViewModel.java) 的切换与队列方法 | [RouteSimulationEngine.java](../app/src/main/java/com/acooldog/toolbox/route/domain/service/RouteSimulationEngine.java)、[RouteTransitionPath.java](../app/src/main/java/com/acooldog/toolbox/route/domain/service/RouteTransitionPath.java)、[RouteSimulationEngineSwitchTest.java](../app/src/test/java/com/acooldog/toolbox/route/domain/service/RouteSimulationEngineSwitchTest.java) |
| 地图 marker 不动但模拟仍在推进 | [RouteRunViewModel.java](../app/src/main/java/com/acooldog/toolbox/route/presentation/RouteRunViewModel.java) 的 `advanceSimulationOnceAndGetFrame` | [RouteRunActivity.java](../app/src/main/java/com/acooldog/toolbox/RouteRunActivity.java) 的 `simulationFrame` observer 与地图绘制 |
| Android 测试位置未更新 | [RouteRunViewModel.java](../app/src/main/java/com/acooldog/toolbox/route/presentation/RouteRunViewModel.java) 的帧推送 | [ServiceGateway.java](../app/src/main/java/com/acooldog/toolbox/route/presentation/ServiceGateway.java)、[ServiceGo.java](../app/src/main/java/com/acooldog/toolbox/service/ServiceGo.java)、[MockLocationPermissionManager.java](../app/src/main/java/com/acooldog/toolbox/location/MockLocationPermissionManager.java) |
| 暂停后位置仍输出，或结束后测试 provider 未清理 | 点击暂停走 `pauseSimulation`，周期注入当前位置属预期。结束时先查 [RouteRunViewModel.java](../app/src/main/java/com/acooldog/toolbox/route/presentation/RouteRunViewModel.java) 的 `stopSimulation` | [ServiceGateway.java](../app/src/main/java/com/acooldog/toolbox/route/presentation/ServiceGateway.java) 的 `stop`、[ServiceGo.java](../app/src/main/java/com/acooldog/toolbox/service/ServiceGo.java) 的 `onTaskRemoved/onDestroy` |
| 完成后没有提示或确认后又出现 | [RouteRunViewModel.java](../app/src/main/java/com/acooldog/toolbox/route/presentation/RouteRunViewModel.java) 的完成事件和待确认标记 | [RouteRunActivity.java](../app/src/main/java/com/acooldog/toolbox/RouteRunActivity.java) 的完成 observer、`showPendingCompletionNoticeIfPossible`、[SimulationPrefsStore.java](../app/src/main/java/com/acooldog/toolbox/config/SimulationPrefsStore.java) |
| 临时编辑关闭后路线未恢复 | [RouteRunActivity.java](../app/src/main/java/com/acooldog/toolbox/RouteRunActivity.java) 的 `handleLiveRouteEditToggle` 与 `originalEditableRouteDefinition` | [RouteRunViewModel.java](../app/src/main/java/com/acooldog/toolbox/route/presentation/RouteRunViewModel.java) 的 `replaceSelectedRoute` 及配置重建时快照交接，持久编辑路径见 §3.2 |
| 悬浮小窗没有出现或控制状态不一致 | [RouteRunActivity.java](../app/src/main/java/com/acooldog/toolbox/RouteRunActivity.java) 的 `maybeShowFloatingWindow` 与浮窗控制 | [FloatingRouteWindow.kt](../app/src/main/java/com/acooldog/toolbox/ui/FloatingRouteWindow.kt)、[SimulationPrefsStore.java](../app/src/main/java/com/acooldog/toolbox/config/SimulationPrefsStore.java)、[AndroidManifest.xml](../app/src/main/AndroidManifest.xml)、[GoUtils.java](../app/src/main/java/com/acooldog/toolbox/utils/GoUtils.java) |
| NMEA 或系统 GPS/NETWORK provider 异常 | [ServiceGo.java](../app/src/main/java/com/acooldog/toolbox/service/ServiceGo.java) 的注入和 provider 初始化 | [NmeaInjector.java](../app/src/main/java/com/acooldog/toolbox/location/NmeaInjector.java)、[CompleteNmeaGenerator.java](../app/src/main/java/com/acooldog/toolbox/location/CompleteNmeaGenerator.java)、[NmeaUtils.java](../app/src/main/java/com/acooldog/toolbox/utils/NmeaUtils.java)、[SimulationPrefsStore.java](../app/src/main/java/com/acooldog/toolbox/config/SimulationPrefsStore.java) |
| 神秘功能不切线或 OCR 结果异常 | [MysterySection.kt](../app/src/main/java/com/acooldog/toolbox/ui/MysterySection.kt) 的诊断内容和 XLog 会话日志 | [MysteryRuntimeController.java](../app/src/main/java/com/acooldog/toolbox/mystery/runtime/MysteryRuntimeController.java)、[MysteryScreenMonitorService.java](../app/src/main/java/com/acooldog/toolbox/mystery/service/MysteryScreenMonitorService.java)、[MysteryMonitorBridge.java](../app/src/main/java/com/acooldog/toolbox/mystery/service/MysteryMonitorBridge.java)、[CheckpointTextParser.java](../app/src/main/java/com/acooldog/toolbox/mystery/domain/CheckpointTextParser.java)、[MysteryAutoSwitchStateMachine.java](../app/src/main/java/com/acooldog/toolbox/mystery/domain/MysteryAutoSwitchStateMachine.java) |
| OCR 权限返回后监控未开始或重建后监控中断 | [RouteRunActivity.java](../app/src/main/java/com/acooldog/toolbox/RouteRunActivity.java) 的授权 launcher 与 `onDestroy` | [MysteryRuntimeController.java](../app/src/main/java/com/acooldog/toolbox/mystery/runtime/MysteryRuntimeController.java) 的 `permissionPending/onDestroy`、[MysteryScreenMonitorService.java](../app/src/main/java/com/acooldog/toolbox/mystery/service/MysteryScreenMonitorService.java) 的会话与资源释放 |
| 分享接口失败或结果未保存 | 绘制页检查 [ShareApiClient.java](../app/src/main/java/com/acooldog/toolbox/share/data/ShareApiClient.java) 的 `uploadRoute` 调用，运行页检查请求入口 | [ShareModule.java](../app/src/main/java/com/acooldog/toolbox/share/presentation/ShareModule.java)、[RouteCreateActivity.java](../app/src/main/java/com/acooldog/toolbox/RouteCreateActivity.java) 或 [RouteRunActivity.java](../app/src/main/java/com/acooldog/toolbox/RouteRunActivity.java) 的异步结果处理、[FileRouteRepository.java](../app/src/main/java/com/acooldog/toolbox/route/data/FileRouteRepository.java) |
| 运行页共享路线下载入口找不到 | [RouteRunActivity.java](../app/src/main/java/com/acooldog/toolbox/RouteRunActivity.java) 的 `loadSharedRoutes` 调用方 | [RunPanel.kt](../app/src/main/java/com/acooldog/toolbox/ui/RunPanel.kt) 的状态回调绑定、[AndroidManifest.xml](../app/src/main/AndroidManifest.xml)、仓库内 Intent 构造检索 |
| NFC 标签读取没有反应 | [AndroidNfcPayloadReader.java](../app/src/main/java/com/acooldog/toolbox/nfc/data/AndroidNfcPayloadReader.java)、[ReadNfcPayloadUseCase.java](../app/src/main/java/com/acooldog/toolbox/nfc/domain/ReadNfcPayloadUseCase.java) | [AndroidManifest.xml](../app/src/main/AndroidManifest.xml) 与 Activity 调用方检索。先确认该路径是否有 UI 入口 |
| 更新检查或 APK 下载校验异常 | [MainActivity.kt](../app/src/main/java/com/acooldog/toolbox/MainActivity.kt) 的 `checkReleaseUpdate` | [GiteeReleaseChecker.java](../app/src/main/java/com/acooldog/toolbox/update/GiteeReleaseChecker.java)、[UpdateCheckPolicy.java](../app/src/main/java/com/acooldog/toolbox/update/UpdateCheckPolicy.java)、[update.json](../update.json) |
| 更新说明和实际界面不一致 | Manifest、Activity 启动和 Compose 回调 | 不以 [strings_frontend_updates.xml](../app/src/main/res/values/strings_frontend_updates.xml) 等文案单独认定功能可达 |
| Release 构建失败 | [build.gradle](../app/build.gradle)、Gradle Wrapper 配置 | [local.properties.example](../local.properties.example)、[signing.properties.example](../signing.properties.example) 与本机属性是否齐全 |
| 设置备份导入失败或完成后页面未刷新 | [MainActivity.kt](../app/src/main/java/com/acooldog/toolbox/MainActivity.kt) 的 SAF launcher、[SettingsBackupViewModel.kt](../app/src/main/java/com/acooldog/toolbox/SettingsBackupViewModel.kt) 的 `apply/settingsRevision` | [BackupCoordinator.java](../app/src/main/java/com/acooldog/toolbox/backup/BackupCoordinator.java) 的 SAF I/O、[BackupService.java](../app/src/main/java/com/acooldog/toolbox/backup/domain/BackupService.java) 的 `parse/apply`，以及 [BackupSettingsStores.java](../app/src/main/java/com/acooldog/toolbox/backup/data/BackupSettingsStores.java) 的提交和覆盖语义 |

## 9. 运行验证边界

本文以 Manifest、页面回调和源码调用链确认模块职责与入口。JVM 覆盖和历史设备记录见 §6。当前版本仍需核实的运行条件如下。

- 共享 API 服务端实现、鉴权策略和返回内容的完整约束。
- 百度地图 AK、安全码、发布签名和设备端权限是否正确配置。
- Android 不同版本上的 MediaProjection 授权、OCR 连续运行、位置测试 provider、后台定位、悬浮窗及服务回收行为。
- 当前工作区的 Gradle 构建、JVM 测试结果及 UI 验收。
