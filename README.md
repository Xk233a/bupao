# 不跑

<p align="center">
  <img src="app/src/main/res/mipmap-xxxhdpi/ic_launcher.png" width="120" alt="不跑应用图标">
</p>

<p align="center">
  绘制路线，沿路线模拟移动的 Android 工具。
</p>

<p align="center">
  <code>v3.2.0-beta.1</code> · <code>com.xkstudio.bupao</code> · Android 9+ · GPL-3.0
</p>

<p align="center">
  <a href="https://github.com/Xk233a/bupao">源码仓库</a> · <a href="https://github.com/Xk233a/bupao/releases">发行页</a> · <a href="CHANGELOG.md">更新日志</a>
</p>


> **使用声明**：本应用仅供合法合规的开发、调试、学习与研究使用，请勿用于作弊、绕过平台规则或其他违法违规用途。完整声明见应用内《用户协议》和《免责声明》。

## 项目简介

「不跑」是一个 Android 路线工具应用，内部工程名为 `RouteCore`。它使用百度地图完成地点搜索、路线绘制与路网贴合，使用本地 JSON 文件管理路线，并通过前台定位服务把沿路线计算出的位置写入系统模拟定位。

典型流程是：**绘制路线 → 保存到路线库 → 选择路线 → 设置速度或步频等参数 → 开始模拟**。当前版本还提供路线队列切换、真实跑步联动、悬浮窗、NMEA 信号模拟、配置导出与导入、更新检查。路线模拟参数新增离线 OCR 自动切线彩蛋（神秘功能）。

- 当前测试版：`v3.2.0-beta.1`（versionCode `30101`），正式版仍为 `v3.1.0`。
- 应用包名：`com.xkstudio.bupao`
- 源码命名空间：`com.acooldog.toolbox`（历史沿用）
- 最低系统：Android 9（API 28）
- 打包 ABI：仅 `arm64-v8a`

## 功能特性

### 路线绘制

- 在百度地图上点选路径点绘制路线，支持普通图/卫星图切换、回到当前位置和 POI 地点搜索。
- 提供绘制与编辑两种模式：编辑模式下可选中顶点后点击地图移动，或点击路线中的无顶点位置插入新顶点，并可删除选中顶点。
- 支持撤销、重做、闭合路线。
- 路线编辑工具：
  - 自动加点：在现有路线上均匀插入指定数量的点。
  - 自动减点：均匀删除非关键节点，保留端点与转弯点。
  - 防直角：把 85°–95° 的近直角转换为指定半径的圆角过渡。
  - 贴附路网：调用百度步行路径规划把新增线段贴合道路；没有步行结果时回退为直线连接。
- 录制移动路线：按可配置的时间间隔记录当前位置，停止后可保存，或在配置了共享服务时上传共享。
- 绘制完成后可命名并保存；保存至少需要两个点。

### 路线库

- 按最近修改时间列出本地路线，显示点数、更新时间以及本地/共享/隐私标签。
- 按名称搜索路线，Android 10 及以上支持拼音和首字母匹配；提供路线数量统计、空状态和读取失败重试。
- 支持单条导入和批量导入 JSON 路线文件。
- 支持编辑、导出和删除路线；导出通过系统分享面板发送 JSON 文件。
- 路线文件保存在应用外部文件目录的 `routes/` 下，每条路线一个 `.route.json` 文件。

### 路线模拟

- 支持两种模拟模式：
  - 速度模式：按米/秒推进。
  - 步频模式：按步/分推进。
- 可设置循环次数，并记住上次使用的路线和模拟参数。
- 动态强度变化：在基础速度上叠加平滑随机扰动，模拟体力、地形和节奏变化。
- 路径自然变化：沿路线方向施加横向偏移，模拟自然路径摆动。
- 海拔自然变化：以海拔基线叠加身高基线，按设定范围和概率产生平滑波动。
- NMEA 定位信号设置：
  - 卫星数量（1–12 颗）
  - 信号质量（强/中等/弱）
  - HDOP 定位精度
  - 位置更新间隔（100–2000 ms）
  - 网络定位辅助信号开关
- 实时路线编辑：模拟过程中可直接选择路线顶点并移动到新位置，保存后继续模拟。
- 路线无缝切换：运行中可从当前位置平滑切入另一条路线，也可把路线加入队列，当前路线完成后自动切换。
- **神秘功能（为特定 App 准备的彩蛋）**位于模拟参数弹窗。开启后，独立前台服务低频裁剪屏幕底部画面，通过端侧离线中文 OCR（无需 Google Play）读取打卡点名称。识别文本和映射表中的名称均去噪归一化（忽略空白、大小写、全半角差异及常见分隔符），完全匹配时自动平滑切入对应路线，打卡完成后自动平滑切回初始路线。支持全局切线入口策略配置，并提供实时运行诊断面板。
- 真实跑步联动：读取设备计步传感器，按联动比例和每米步数推进模拟位置；仅速度模式可用，需要运动识别权限和支持计步的设备。
- 悬浮窗：离开应用后可显示可拖动、可缩放的悬浮地图小窗，并可在小窗中暂停/继续模拟；需要悬浮窗权限。
- 完成提醒：路线完成后弹窗、振动，并循环播放用户选择的铃声。
- 模拟位置由前台服务 `ServiceGo` 通过 Android 模拟位置提供器注入；运行前需要把本应用设为开发者选项中的“模拟位置应用”。

### 设置、关于与更新

- 设置页提供步行/跑步/骑行速度、随机偏移开关与经纬度最大偏移、日志开关、历史位置有效期、版本号和关于入口。
- **配置导出与导入**位于设置页的独立备份分组。可通过系统文件选择器（SAF）将模拟参数、设置页偏好与全部路线的原始 JSON 打包为单一信封文件导出。导入前自动全量预检，通过后在红色弹窗中确认即可生效。
- 关于页展示应用名称、版本号和源码仓库链接。
- 更新检查请求 GitHub Releases 的最新发布；匿名 API 失败时回退读取仓库根目录的 `update.json`。
- 只有位于本项目 GitHub Releases 下的 `.apk` 地址会被视为可信下载地址；自动检查成功后 24 小时内不重复检查。
- 模拟设置弹窗提供“上传设置/下载设置”入口，用于共享模拟参数；该功能需要配置 `SHARE_API_BASE_URL` 指向可用的共享服务端。

## 技术栈

| 类别 | 使用内容 |
| --- | --- |
| 语言 | Java + Kotlin |
| 平台 | Android，minSdk 28 / targetSdk 36 / compileSdk 37 |
| UI | Jetpack Compose（Compose BOM 2025.12.00）+ mochi-compose / mochi-icons 0.3.0；部分对话框仍使用 XML/AlertDialog |
| 构建 | Gradle 8.14.3、Android Gradle Plugin 8.13.2、Kotlin 2.5.0、JDK 17、Build-Tools 36.1.0 |
| 地图与定位 | 百度地图 SDK（`BaiduLBS_Android.jar` 与 `app/libs/arm64-v8a` 下的 native 库，SDK 7.6.5） |
| 离线 OCR | Google ML Kit Text Recognition Chinese 16.0.1（本地捆绑 TFLite 模型，无需 Google Play） |
| 网络 | OkHttp 4.12.0 |
| 日志 | xLog 1.11.1 |
| 数据存储 | 本地 JSON 路线文件 + SharedPreferences |
| 架构 | Activity + ViewModel + 领域模型/服务 + 文件仓库 |
| 测试 | JUnit 4，`app/src/test` 下 11 个测试类、155 个测试方法（覆盖模拟引擎、路线切换、路线仓库、路线编辑、更新检查、神秘功能领域状态机与解析器，以及配置备份编解码与服务） |

## 目录结构

```text
bupao/
├── app/
│   ├── libs/                         # 百度地图/LBS SDK（jar + arm64-v8a .so）
│   ├── src/main/
│   │   ├── java/com/acooldog/toolbox/
│   │   │   ├── ui/                   # Compose 界面：首页、绘制、模拟、路线库、设置、关于
│   │   │   ├── route/                # 路线模型、JSON 编解码、仓库、模拟引擎、用例与 ViewModel
│   │   │   ├── location/             # 模拟定位、NMEA 生成与注入
│   │   │   ├── service/              # ServiceGo 前台定位服务
│   │   │   ├── config/               # 模拟参数与本地配置存储
│   │   │   ├── mystery/              # 神秘功能（离线 OCR 自动平滑切线领域、服务与诊断）
│   │   │   ├── backup/               # 配置与路线信封导出/导入协调与领域代码
│   │   │   ├── update/               # GitHub Release / update.json 更新检查
│   │   │   ├── share/                # 共享服务 API 客户端（可选后端）
│   │   │   ├── nfc/                  # NFC 领域代码（当前版本界面未接入）
│   │   │   └── utils/                # 通用工具
│   │   ├── res/                      # 布局、图标、中文/英文字符串
│   │   └── AndroidManifest.xml
│   ├── build.gradle
│   └── src/test/                     # JVM 单元测试
├── CHANGELOG.md                      # 版本变更记录
├── docs/BLUEPRINT.md                 # 项目架构蓝图
├── docs/EXPORT_IMPORT_NOTES.md       # 配置导出/导入设计与验证说明
├── docs/本次改进与验证.md             # 早期改进与验证记录（v2.4.x 时期）
├── gradle/wrapper/                   # Gradle 8.14.3 wrapper
├── build.gradle / settings.gradle
├── gradle.properties
├── local.properties.example          # 百度地图 AK、共享服务地址示例
├── signing.properties.example        # 签名配置示例
├── update.json                       # 更新检查回退清单
└── LICENSE                           # GPL-3.0
```

## 构建与运行

### 环境要求

- 支持 Android Gradle Plugin 8.13.2 的 Android Studio。
- JDK 17。
- Android SDK Platform 37 与 Build-Tools 36.1.0。
- 工程声明的 NDK 版本为 `26.2.11394342`；如构建环境要求安装 NDK，请准备该版本。
- 可访问 Google Maven / Maven Central；工程同时配置了阿里云 Maven 镜像。
- 一个可用的百度地图 Android AK。

使用 Android Studio 打开仓库根目录，不要只打开 `app` 目录。

### 配置 local.properties

复制 `local.properties.example` 为 `local.properties`，至少填写 SDK 路径和百度地图 AK：

```properties
sdk.dir=/path/to/Android/Sdk
MAPS_API_KEY=你的百度地图Android AK
MAPS_SAFE_CODE=你的签名SHA1;com.xkstudio.bupao

# 可选：共享模拟设置服务端地址，例如 http://10.0.2.2:8080/
SHARE_API_BASE_URL=
```

说明：

- `MAPS_API_KEY` 会写入 Manifest 的百度地图 API Key 占位符并在 `GoApplication` 中用于初始化地图 SDK；未配置时地图和定位不可用。
- `MAPS_SAFE_CODE` 会写入 `BuildConfig.MAPS_SAFE_CODE`，格式按示例为 `SHA1;包名`。
- 仓库中的 `local.properties.example` 仍保留旧包名 `com.caixukun.paodoubp` 作为示例；实际 `applicationId` 是 `com.xkstudio.bupao`，申请百度 AK 时请绑定实际包名和签名 SHA1。
- 不配置 `SHARE_API_BASE_URL` 时，模拟设置的上传/下载会提示“请先配置 SHARE_API_BASE_URL”。
- `local.properties` 已被 `.gitignore` 忽略，不要提交。

### 构建

```bash
# Debug APK
./gradlew assembleDebug

# JVM 单元测试
./gradlew testDebugUnitTest

# Release APK（启用 R8 混淆与资源压缩）
./gradlew assembleRelease
```

APK 输出在 `app/build/outputs/apk/debug/` 或 `app/build/outputs/apk/release/` 下。工程通过 `abiFilters` 只打包 `arm64-v8a`，不支持 32 位 ARM 或 x86 模拟器。

### 签名配置

`signing.properties` 和 keystore 不随仓库提供。需要自定义签名时：

1. 复制 `signing.properties.example` 为 `signing.properties`。
2. 填写 `STORE_FILE`、`STORE_PASSWORD`、`KEY_ALIAS`、`KEY_PASSWORD`。
3. 把 keystore 放到配置指向的位置（默认示例为 `keystore/PaDouBuPao.jks`）。

未提供 keystore 时，Debug 构建仍使用系统默认调试签名；Release 构建不会应用自定义签名配置。

### 真机运行准备

1. 打开开发者选项，将“模拟位置应用”设置为「不跑」。
2. 授予定位权限；Android 13 及以上还需授予通知权限。
3. 如需悬浮窗，授予“显示在其他应用上层”权限。
4. 如需真实跑步联动，授予身体活动/运动识别权限，并确认设备支持计步传感器。
5. 先在应用内绘制并保存至少一条路线，再进入路线模拟。

模拟运行期间建议把目标应用以小窗或分屏方式打开，并避免「不跑」的模拟页面被系统回收；当前模拟由 `RouteRunActivity` 持有，页面销毁时会停止模拟。

## 使用流程

1. **准备环境**：在首页状态卡检查定位权限和模拟位置配置；未就绪时按提示授权或跳转开发者选项。
2. **绘制路线**：进入“绘制新路线”，搜索地点或点击地图添加路径点；按需使用自动加点、自动减点、防直角、贴附路网、撤销/重做和闭合路线。
3. **保存或录制**：为路线命名并保存；也可以打开录制模式，按设定间隔记录真实移动轨迹。
4. **管理路线**：在路线库中搜索、编辑、导入、批量导入、导出或删除路线。
5. **开始模拟**：在“路线模拟”中选择路线，设置速度或步频、循环次数及模拟设置，然后开始；运行中可切换路线、排队路线或实时编辑路线。
6. **可选功能**：开启真实跑步联动读取计步传感器推进模拟；开启悬浮窗在离开应用后继续查看和暂停/继续；设置完成提醒铃声。

## 路线文件格式

路线默认保存在应用外部文件目录的 `routes/` 下（通常为 `Android/data/com.xkstudio.bupao/files/routes/`），每个文件是一个 `.route.json`。当前编码器写出的主要字段包括：

- `version`：格式版本，当前为 `1`。
- `name`：路线显示名称。
- `createdAt` / `updatedAt`：创建与更新时间戳。
- `points`：坐标点数组；每个点包含 `bdLongitude`、`bdLatitude`、`wgsLongitude`、`wgsLatitude`、`altitude`。

导入时也兼容根节点直接为坐标数组的文件，以及 `bdLng`/`bdLat`、`lng`/`lat`、`wgsLng`/`wgsLat` 等坐标字段别名；只提供 BD09 或 WGS84 其中一组坐标时，另一组会自动换算。`altitude` 缺省为 55 米。

导入限制：单文件不超过 8 MiB，至少包含 2 个有效坐标点，坐标必须是有限值且在合法经纬度范围内。

## 更新检查与发布约定

应用会请求：

```text
https://api.github.com/repos/Xk233a/bupao/releases/latest
```

如果匿名 API 请求失败或被限流，会回退读取：

```text
https://raw.githubusercontent.com/Xk233a/bupao/main/update.json
```

`tag_name`（或 `update.json` 中的 `version`）高于当前安装包的 `versionName` 时提示更新；下载地址只接受本项目 GitHub Releases 下的 `.apk` 文件。自动检查成功后会记录时间，24 小时内不再自动检查；手动“检查更新”不受此间隔限制。

GitHub Release 标签与 `app/build.gradle` 的 `versionName` 保持一致。Debug、Release 分目录输出，文件名均为 `bupao_arm64_v8a_<versionName>.apk`，例如 `bupao_arm64_v8a_v3.2.0-beta.1.apk`。带预发布后缀的标签发布为 Pre-release，保留正式版的 `update.json`。发布正式版时同步更新清单版本号与 APK 下载地址。

## 当前状态与已知限制

- 当前版本聚焦本地路线绘制、路线库和路线模拟。源码中仍保留共享路线、NFC 工具等旧模块的领域代码、字符串和布局资源，但当前 v3.1.0 界面未提供这些功能的完整入口。
- 设置页中的默认步行/跑步/骑行速度、随机偏移开关、日志开关与历史位置有效期等选项来自早期功能，当前路线模拟主要使用模拟面板与“模拟设置”弹窗中的参数。
- 模拟会话由 `RouteRunActivity` 持有，离开页面可以被悬浮窗接管显示，但页面被系统销毁时会停止模拟。
- 仓库不包含百度地图 AK、签名证书和共享服务端；这些都需要使用者自行准备。
- 仅打包 `arm64-v8a`，且没有 UI/Instrumentation 自动化测试；`app/src/test` 中是 JVM 单元测试。
- `docs/本次改进与验证.md` 记录的是 v2.4.x 时期的改进与验证结果，部分内容已不能代表当前 v3.1.0。

## 致谢

- 本项目最初 fork 自（派生自）**caixukun-1-23** 的仓库 [`caixukun-1-23/-apk-`](https://github.com/caixukun-1-23/-apk-)；Git 历史中保留了该仓库的 `Initial commit`、v2.2.0–v2.4.1 提交以及合并记录。感谢 caixukun-1-23 的工作。
- 该代码基线可追溯到 **ZCShou** 的 [GoGoGo（影梭）](https://github.com/ZCShou/GoGoGo) 项目：早期源码仍使用 `com.zcshou.gogogo` 包名，应用内也保留了“基于影梭打造”的说明。感谢 ZCShou 及影梭项目的贡献。
- 应用字符串中还标注了参考仓库 [DuckXiu/GoGoGo](https://github.com/DuckXiu/GoGoGo)（ZCShou/GoGoGo 的 fork）。感谢相关贡献者。
- 如果上述来源或署名信息有误，欢迎通过 Issue 指正。

## 许可证

本项目使用 [GNU General Public License v3.0](LICENSE) 许可证。由于项目基于 GPL-3.0 项目派生，分发或修改时请继续遵守 GPL-3.0 的条款。
