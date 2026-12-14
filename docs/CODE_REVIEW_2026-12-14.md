# 不跑 Android 代码审查报告

2026-12-14 · v3.2.0-beta.1 · versionCode 30101 · 提交 `7578de9`

## 结论与决策

**建议保留测试版，先处理数据完整性和运行状态问题，再转为正式版。** 这次最值得优先修复的两条路径是备份恢复中途失败和已有路线编辑页重建。前者已在 JVM 上复现部分覆盖，后者会把未保存的编辑重新置为磁盘版本。两者都可能让用户丢掉已经完成的工作。

| 优先级 | 处理范围 | 建议验收时间 |
|---|---|---|
| P1 · 01–06 | 恢复一致性、编辑草稿、异常文件隔离、地图页磁盘读取、异步吸附、服务状态 | 正式发布前逐项复测 |
| P2 · 07–13 | 回调与计时、线程协作、设置生效、内存、临时编辑、更新检查 | 下一轮测试版分批修复 |
| P3 · 14–15 | 旧入口、架构文档与职责拆分 | 随模块迭代处理 |

优先级按用户影响与恢复难度评估。**实测**指本次构建、静态工具输出或独立 JVM 实验。**源码**指调用链可以确认的行为。**待真机**指界面表现、发生概率或设备影响仍需验证。没有连接 Android 设备，本报告不作真机验收结论。

## 范围和证据

- 已拉取远端引用。测试标签、当前分支与远端分支 `origin/codex/mochi-beta` 均指向 `7578de9`。相对远端 `origin/main` 的 `17a23a3` 领先 7 个提交，落后 0 个，差异涉及 40 个文件。报告同时涵盖既有代码与本轮改动。
- 盘点 293 个受版本控制的文件。其中主代码 108 个 Java/Kotlin 文件，共 17,666 行，JVM 测试 11 个文件，共 2,476 行，主资源目录 136 个文件。全项目运行编译、Lint、引用扫描和测试，重点人工追踪地图、模拟、服务、备份、设置、弹窗、悬浮窗及更新路径。未逐行审查全部源码或反编译第三方二进制，未测试外部共享服务和 NFC 设备。
- 下文的类文件相对 [应用源码目录](../app/src/main/java/com/acooldog/toolbox/) 标注，行号对应上述测试标签。构建输出、临时实验、SDK 与本地配置不计入受审代码。

| 本次执行 | 结果 | 解读 |
|---|---|---|
| Debug、Release 强制重新构建 | 成功，97 个任务执行 | Release 日志有 28 条 Kotlin 元数据解析警告，不能据此推断有 28 个运行时故障 |
| 两个变体的 JVM 测试 | 各 156 项，155 通过，0 失败，1 跳过 | 同一套用例运行两次。Windows 无创建符号链接权限，跳过 symlinkCannotEscapeRouteDirectory |
| Android Lint | Debug 和 Release 各 356 个错误、728 个警告 | 两份报告按变体统计，避免重复相加。详见后文 |
| 独立 JVM 实验 | 复现部分恢复和整库读取失败，测量两次全量读取 | 使用临时仓储和测试数据，没有读取或改写用户路线 |
| 真机与设备测试 | adb 无设备，仓库没有受版本控制的 androidTest 用例 | 暂无法确认地图交互、悬浮窗、系统授权、通知与实际耗电 |

## P1 · 建议在正式发布前解决

### 01　备份失败可能只覆盖一部分路线，界面还会显示旧数据

**实测 + 源码**　[BackupService.java](../app/src/main/java/com/acooldog/toolbox/backup/domain/BackupService.java#L89) 第 60–105 行，SettingsBackupViewModel.kt 第 55–63 行，MainActivity.kt 第 188–217、268–272 行。

- 预检能提前拦截内容错误。确认后逐条替换路线，再分开写两套设置。第二条写入抛出 IOException 时，实际读回了 `newA, oldB`。单文件原子替换无法撤销已经完成的第一条写入。失败提示已告知可能部分写入，但没有列出受影响条目。
- 新版三个标签页在同一个 Activity 内。恢复完成只递增设置版本号，路线列表依赖 onResume 或手动刷新。在设置中确认恢复后直接切到路线库，首页计数与路线详情可能沿用旧快照。
- **建议** 先让成功和部分失败都触发路线列表刷新并显示实际写入结果。再在仓储层为恢复批次暂存旧数据与提交进度，发生异常时恢复原文件和两套配置，重启时能识别未完成批次。保留两套配置存储的边界。
- **验收** 分别在第二条路线、第一套设置、第二套设置写入时模拟失败。核对旧内容、恢复记录和导入结果。正常导入后留在主界面切换标签，首页和路线库都应立即显示新数据。

### 02　编辑已有路线时，页面重建覆盖未保存的草稿

**源码，待真机**　[RouteCreateActivity.java](../app/src/main/java/com/acooldog/toolbox/RouteCreateActivity.java#L140) 第 140–154、555–575 行，route/presentation/RouteCreateViewModel.java 第 65–69 行。

每次 onCreate 都调用 loadEditingRouteIfNeeded。只要 Intent 带编辑 ID，就从磁盘加载原始点列并通过 loadPoints 清空撤销和重做栈。即使 ViewModel 保留了最新草稿，页面也会覆盖它。该路径针对编辑已有路线，新建空白路线没有这个 ID。

**建议与验收** 由 ViewModel 持有编辑 ID、名称、共享信息、初始化标志和草稿。仅首次打开或切换 ID 时加载。进程被回收时另行设计本地草稿恢复。编辑后旋转屏幕、切换深色模式并执行撤销，核对点位、名称和撤销顺序。退出不保存时磁盘原件应保持不变。

### 03　单个不可读条目阻断整库加载

**实测 + 源码**　[FileRouteRepository.java](../app/src/main/java/com/acooldog/toolbox/route/data/FileRouteRepository.java#L49) 第 49–60、228–233 行，ui/RouteLibraryScreen.kt 第 118–132 行，RouteCreateActivity.java 第 1127–1132 行。

临时仓储放入 22 条有效路线，再添加一个名为 broken.json 的目录。列表读取抛出 FileNotFoundException，单独按 ID 读取正常路线仍成功。代码对 JSON 解码错误同样会抛出 IOException。路线库会显示错误和重试按钮，编辑页把读取失败当作空列表，可能误报路线不存在。

**建议与验收** 普通列表读取返回可用路线及失败条目，区分目录访问失败、单条损坏和确实不存在。备份恢复继续严格预检。禁止自动删除异常文件。以两条正常路线加一个损坏文件、一个同后缀目录验证，正常路线仍应能编辑、运行和导出。

### 04　运行页可能在主线程连续解析两次整库

**源码 + 桌面 JVM 计时**　RouteRunActivity.java 第 346–362、510–516、2670–2678 行，route/presentation/RouteRunViewModel.java 第 155–173 行，RouteCreateActivity.java 第 555–581、1127–1132 行。

运行页先刷新全部路线，再为预选或最近一次的 ID 重新遍历仓储。编辑一条路线也会加载整库。仓储方法带同步锁，如果与备份任务重叠，界面还可能等待锁。

**实验** 在 Windows、JDK 21、JVM org.json 环境下，20 条各 2,000 个点的合成路线加两条短路线，连续三轮双读取分别为 614+369、332+331、331+334 毫秒。数据点重复，测试只测文件解析，不含地图绘制。手机实际耗时与是否出现 ANR 仍需测量。

**建议与验收** 在工作线程读取一次，回主线程同时发布列表和选中项。单条编辑用仓储已有的 getRoute(id)。用读取计数器验证带预选 ID 至多扫描一次，编辑单条不扫描整库。真机开启 StrictMode 验证入口无磁盘读写。

### 05　道路吸附响应可能把点追加到错误的位置

**源码，待真机**　[RouteCreateActivity.java](../app/src/main/java/com/acooldog/toolbox/RouteCreateActivity.java#L238) 第 238–245、420–459 行。

从 A 点请求吸附到 B，等待期间再点击 C，第二次点击会直接添加 C。B 的响应到达后继续把 A 到 B 的路径追加到 C 后面。清空、撤销或切换模式后也没有按草稿版本丢弃旧结果。

**建议与验收** 一次只允许一个待处理目标，或者明确按点击顺序排队。给请求附加草稿版本和起点，回调前核对两者。用延迟回调测试连续点按、清空、撤销和切到记录模式。既不能改变点击顺序，也不能让已清空的路线重新出现。

### 06　模拟结束、页面重建与前台服务的停止条件不一致

**源码，部分行为需产品确认**　RouteRunActivity.java 第 402–424、910–921 行，route/presentation/RouteRunViewModel.java 第 214–230、284–299 行，[ServiceGo.java](../app/src/main/java/com/acooldog/toolbox/service/ServiceGo.java#L112) 第 89–160、212–228 行。

运行页销毁时无条件停止引擎并解绑，连配置变化导致的销毁也会走到这里。服务采用独立启动和绑定两种方式，返回 START_STICKY，工作线程持续定时执行。未找到针对 ServiceGo 的显式停止入口。进程重新创建且收到空 Intent 时还存在使用默认位置的路径。暂停后是否保留当前位置需要产品确认。

**建议与验收** 分开定义暂停、恢复、完成、主动结束、退出页面与系统重建的语义。提供能明确结束本次运行的操作，统一释放通知、定位资源和唤醒锁。先确认暂停预期，再调整实现。用真机逐个测试这些事件，记录引擎、通知、悬浮窗和服务的状态，确认用户主动结束后没有残留任务。

## P2 · 下一轮测试版的改进建议

### 07　后台完成提醒可能延迟，页面重建时可能重复出现

**源码，待真机**　RouteRunActivity.java 第 155、494–507、2299–2304、2414–2417 行，RouteRunViewModel.java 第 214–216、239–241 行。

完成事件存放在 LiveData 中，只有 Activity 观察完成事件。浮窗观察路线、运行和可恢复状态。Activity 停止时，写入待提醒标志的回调可能要等返回前台才执行。确认提醒只清除偏好标记，重建后的 Activity 会以初始令牌重新观察旧事件。

**建议** 将运行 ID 和待确认状态放到可跨页面重建的状态持有者，在完成时记录，确认后消费。分别测试后台完成、前台确认后旋转、连续两次完成，每次运行只提示一次。

### 08　服务工作线程与 Binder 分别更新同一组运动数据

**源码，待真机**　ServiceGo.java 第 57–67、212–227、467–484 行，RouteRunActivity.java 第 2682–2693 行。

工作线程逐字段读取位置、速度和朝向并安排下一次任务。Binder 在调用线程移除待处理消息、逐字段改写并重新发消息。已开始执行的回调仍能安排下一次任务。这里存在读到不同帧字段和额外定时回调的可能，本次未测得发生频率。

**建议** 用不可变帧快照传递数据，统一在同一个工作线程更新当前帧和安排任务。使用可控调度器交错执行更新、暂停和结束，断言每次回调使用同一帧，退出后待执行任务为零。

### 09　部分设置有保存入口，未发现实际生效路径

**源码**　ui/SettingsScreen.kt 第 106–227 行，backup/data/BackupSettingsStores.java 第 18–39 行，GoApplication.java 第 51–55 行，ui/SimulationDraft.kt 第 18–30 行。

步行、跑步、骑行速度，随机偏移与经纬度上限，关闭日志和历史保留这 8 个键，在当前 Java/Kotlin 源码里只追踪到设置页和备份桥接。日志初始化固定设置 LogLevel.ALL。运行参数有独立的 SimulationPrefsStore。外观模式与动态色已有使用方，但不在默认设置备份白名单，英文说明中的 “all settings” 容易引起误解。

**建议** 为每个选项记录消费者、生效时机和是否备份。无消费者的选项先隐藏或标明用途，按产品决定接入。继续隔离两套存储。若将外观加入备份，保证旧备份缺少这些字段时不会意外重置当前外观。测试要检查实际行为和导入结果。

### 10　备份大小限制生效偏晚，编辑历史也没有上限

**源码，待测内存**　backup/BackupCoordinator.java 第 69–75、166–183 行，backup/domain/BackupService.java 第 34–57 行，route/data/FileRouteRepository.java 第 153–160 行，route/presentation/RouteCreateViewModel.java 第 37–57、141–147 行。

导出先取得全部路线文本，编码为一个 JSON 字符串并生成 UTF-8 字节数组，最后才检查 64 MiB。峰值内存包括多份中间表示。手动逐点绘制时撤销栈保留整份列表快照，连续添加 n 个点会累计约 n(n−1)/2 个历史引用。记录模式调用 addPoint(..., false)，不应将这一增长率直接套到记录模式。

**建议** 在仓储提供逐条读取能力，按实际编码字节累计预算，超限前停止构建，保留完整性校验。编辑采用限额历史或差量命令。对接近上限的备份和长路线编辑做堆内存采样，验证超限能明确返回错误。

### 11　主线程调度与固定步长可造成进度偏差

**源码，待测耗时**　route/presentation/RouteRunViewModel.java 第 41–66、193–220 行，route/domain/service/RouteSimulationEngine.java 第 75–135、451–468 行，RouteRunActivity.java 第 1666–1675、1751 行。

普通定时模式每帧计算和通知观察者结束后才延时，按固定 1 秒换算距离。主线程繁忙会让进度落后于真实时间。路线只检查至少两点，全部为重复点时，极短分段会在一次 next 调用内反复跨圈。圈数只判断为正整数。步数联动模式有独立逻辑，不能统一套用按时间推进的策略。

**建议** 区分定时模式与步数模式，用可注入的单调时钟验证定时累计误差。运行前判断整条路线是否有有效距离，给单次推进设定合理工作量。增加全重复点、长耗时帧、跨圈、暂停恢复和排队切线用例。

### 12　实时路线编辑缺少明确的保留或放弃提示

**源码，产品语义待确认**　ui/RunPanel.kt 第 301 行，RouteRunActivity.java 第 955–972、1220、1343 行，route/presentation/RouteRunViewModel.java 第 251–272 行。

运行中移动或增加顶点只替换内存对象，关闭开关会恢复原始路线。全库未找到 persistRouteEdits 调用方。若产品只需要临时调整，建议标注“仅本次生效，关闭后还原”。若用户需要保留，提供明确的另存入口，沿用仓储和双坐标校验。验证退出重进、切换路线和取消操作都符合界面提示。

### 13　版本比较仅覆盖当前正式版更新路径

**源码**　update/GiteeReleaseChecker.java 第 121 行起，update/GiteeReleaseCheckerTest.java，.github/workflows/release.yml 第 38–64、120–127 行。

当前测试覆盖同号测试版升级到正式版。解析时去掉连字符后缀，比较两个测试版时无法识别 beta.2 高于 beta.1。现有更新入口读取正式版 latest 和正式清单，因此当前正式渠道影响有限。

**建议** 保持正式渠道隔离。未来增加测试通道前，补齐预发布排序和不合法版本输入测试。流水线同时校验版本、附件名和正式清单。用正式、预发布、错误标签三类样例验证。测试分支的命名修改尚未并入远端 main。

## P3 · 维护与文档

### 14　迁移完成后仍有旧资源与失效导航

[BLUEPRINT.md](BLUEPRINT.md) 第 80、106、342、347、663、727 行仍引用已删除的 Activity 和旧设置控制器。当前入口为 MainActivity、RouteCreateActivity、RouteRunActivity。未找到 loadSharedRoutes、simulateCampusRunEntry、旧 MysterySettingsSectionController 和 RouteFloatingMiniMapView 的现行调用入口。共享模块仍有上传路线等调用，不能整体删除。NFC 读取和发送也需要分别核对。

**建议** 先按 Manifest、调用方和资源引用建立清单，标注使用中、预留和已淘汰。逐组删减并跑 Release 构建与真机冒烟。同步更新蓝图、测试数量和发布说明，保留历史验收版本号。

### 15　运行页和创建页承担的职责过多

RouteRunActivity.java 有 2,907 行，RouteCreateActivity.java 有 1,198 行。运行页同时处理地图、服务绑定、步数、提醒、悬浮窗、分享和参数表单。建议先围绕 05、06、07 的回归用例拆出吸附请求状态、运行会话和完成提醒，再将浮窗管理与地图绘制分开。每次拆分保持现有运行行为，独立提交并验收。

## Lint、构建与持续集成

以 Debug 报告为例，Release 的分类计数相同。下表中的位置均来自本次 Lint 输出。

| 错误类型 | 条数 | 判断与处置 |
|---|---:|---|
| MissingTranslation | 345 | 对照 Java/Kotlin 的直接 R.string 引用，32 个名称有匹配，包括删除提示、前台通知、设置单位和旧控制器。此交集不涵盖所有 XML 或动态引用。先补当前界面，品牌常量按语义标记，再筛选旧资源 |
| LocalContextGetResourceValueCall | 6 | MysterySection.kt 第 33、87 行，RouteLibraryScreen.kt 第 67 行，SettingsScreen.kt 第 88、99、296 行。组合阶段用 stringResource，事件回调读取可随配置更新的资源，验证系统语言切换 |
| MissingPermission | 2 | ServiceGo.java 第 237、252 行。已有 hasLocationPermission 和通用异常捕获，不能从 Lint 直接断言必然崩溃。明确区分权限撤销和其他注册失败，验证拒绝后恢复 |
| MissingClass | 2 | res/layout/joystick.xml 第 74、78 行引用 ButtonView 与 RockerView。未确认界面可达，核对后清理旧布局或恢复所需组件 |
| WebViewLayout | 1 | res/layout/activity_usage_tip_editor.xml 第 149 行。先核对旧入口，再调整父容器高度或清理布局 |

728 条警告中有 604 条 UnusedResources。建议对仍在使用的界面优先验证大字号、暗色、小屏和英文，再按资源组清理，不根据告警数量直接删除文件。

- .github/workflows/ci.yml 第 58–64 行和 release.yml 第 95–98 行主要执行编译与单测，均未显式运行完整 Lint。建议 CI 上传 Lint 报告，先阻止新增错误，逐类清理旧问题，避免一次引入数百个阻塞项。
- 根 build.gradle 当前组合为 AGP 8.13.2、Kotlin 2.5.0。构建日志提示 R8 读 Kotlin 元数据失败，尚未定位具体依赖。先保存日志并对照依赖树定位，再在独立分支验证工具链调整。复查压缩后的 Release 启动、地图页和备份读写。
- 现有 JVM 测试集中在引擎、仓储、路线编辑、更新、OCR 领域和备份领域。当前审查的算法目录未发现 android.* 导入。已核对地图显示使用 BD-09、运行帧经网关传递 WGS 的主路径，后续拆分继续保留这些边界。

## 修复顺序与验收清单

1. **先保数据**　将 01、03 的两项实验固定为自动化回归用例，补 02 的 Activity 重建测试，再修复批次恢复、列表异常隔离和草稿生命周期。
2. **再保交互**　解决 04、05、06，结合 07、08 执行一次完整的绘制、预选运行、切后台、浮窗暂停继续、自然完成、手动结束和系统重建测试。记录服务和通知是否与产品预期一致。
3. **核实用户可见选项**　逐个检查设置生效路径、实时编辑提示、备份范围和中英文显示。首次授权、拒绝、再次授权各跑一轮。对 OCR 只做授权、取消、会话结束和资源释放回归。共享与 NFC 分别标注实测范围。
4. **发布前复核**　重跑两个构建变体、JVM 测试和 Lint。保留测试版与正式版渠道分离，核对签名、版本号、arm64-v8a 和 APK 文件名。将设备型号、Android 版本、构建提交和失败截图附到验收记录。

### 复核命令与原始记录

~~~powershell
./gradlew.bat --offline :app:testDebugUnitTest :app:testReleaseUnitTest :app:assembleDebug :app:assembleRelease --rerun-tasks
./gradlew.bat --no-configuration-cache --continue :app:lintDebug :app:lintRelease
adb devices -l
~~~

本次最初离线运行 Lint 时缺少 Android 测试依赖。联网重跑已生成完整结果，最终失败原因是上述 Lint 错误。构建和测试的原始记录位于本地 build/review-build.log、build/review-lint.log、app/build/reports/lint-results-{debug,release}.html 和 app/build/test-results/。临时实验源码位于 build/ReviewProbe.java。这些文件不入库，清理构建目录后可能消失。报告中的实验条件和结果可用于编写持久回归测试。
