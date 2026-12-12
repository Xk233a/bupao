# 配置导出/导入（Backup）交接笔记

调研日期：2026-12-13。本文记录「设置」页新增的配置导出/导入功能的实现方式、数据格式与红线遵守情况，供后续维护者接手。不修改 AGENTS.md 与 BLUEPRINT.md，冲突时以当前源码为准。

## 1. 功能范围

设置页在「日志开关」与「版本号」之间新增独立分组，两个入口：

- **导出配置**：SAF `CreateDocument("application/json")` 选择目标文件，导出单个 JSON「信封」。
- **导入配置**：SAF `OpenDocument` 选择备份文件 → 后台解析 → **红色警告确认弹窗（取消 / 确认导入，Destructive）** → 确认后全局覆盖导入 → toast 汇总。

导出/导入范围：

- `SimulationPrefsStore`（`simulation_prefs_store`）的全部持久化配置，**排除瞬态 key `route_completion_pending`**。
- 设置页默认 SharedPreferences 的已知 8 个 key：`setting_walk` / `setting_run` / `setting_bike` / `setting_random_offset` / `setting_lat_max_offset` / `setting_lon_max_offset` / `setting_log_off` / `setting_pos_history`。**刻意不导出**首页更新检查状态（`pref_last_auto_check_time`、`pref_ignored_gitee_release`），导入也不会覆盖它们。
- 全部路线文件的原始 JSON 文本。

**导入顺序固定为先路线后设置**：`SimulationPrefsStore` 的 `route_last_id` 和神秘功能映射（`route_mystery_mappings_json`）引用路线 ID，路线先落盘，引用校验才有依据。

## 2. 信封格式（version: 1）

```json
{
  "version": 1,
  "exportedAt": 1734096000000,
  "settings": [
    {"store": "simulation", "key": "route_mode", "type": "string", "value": "speed"},
    {"store": "default",    "key": "setting_walk", "type": "string", "value": "1.2"}
  ],
  "routes": [
    {"id": "操场外圈.route.json", "content": "{...原始路线文件文本...}"}
  ]
}
```

关键设计决策（信封 = 集装箱）：

- **`routes[].content` 是路线文件的原始文本字符串（opaque）**：导出导入代码不得解析、修改或重建路线内部结构；字段顺序、坐标精度、历史字段原样保留，往返字节级一致。将来路线格式演进时本代码零修改。
- `settings[].type` 取 `string / int / long / float / boolean`，保证类型往返正确（SharedPreferences 的 int/float 不会退化成 string）。
- `version` 必须等于 `1`，缺失或不支持即整体拒绝（为未来校验机制预留）。
- 解码时校验：路线 ID 必须是 `.json` 结尾、无路径分隔符、无重复；settings 条目必须有合法 `store` / `key` / `type` / `value`。

## 3. 模块结构

| 层 | 文件 | 职责 |
|---|---|---|
| 领域（纯 Java，零 Android 依赖） | `backup/domain/BackupEnvelope.java` | 信封模型（不可变） |
| | `backup/domain/BackupEnvelopeCodec.java` | JSON 编解码 + 结构校验 |
| | `backup/domain/BackupService.java` | 导出编排 / 解析（统计、悬空引用检测）/ 应用（先路线后设置） |
| | `backup/domain/RouteTextStore.java`、`SettingsSnapshotStore.java` | 存储端口接口 |
| 数据/装配（Android） | `backup/data/RepositoryRouteTextStore.java` | 适配 `FileRouteRepository` 原始文本 API |
| | `backup/data/BackupSettingsStores.java` | simulation / default 两个设置存储适配器 + default key 清单 |
| | `backup/BackupCoordinator.java` | 单线程 executor + 主线程 Handler 回调；SAF 流读写；64 MiB 备份文件上限 |
| 仓储扩展 | `route/data/FileRouteRepository.readAllRouteTexts()/writeRouteText()` | 原始文本读写，见下节 |
| UI | `SettingsScreen.kt` 新增 section + 红色警告弹窗；`SettingsActivity.kt` 两个 SAF launcher + `PendingImportViewModel` | 入口 |
| 配置存储扩展 | `config/SimulationPrefsStore.exportSnapshot()/importSnapshot()` | clear + 按类型覆盖 |
| 装配 | `route/presentation/RouteModule` | 暴露 `routeTextStore()`（同一仓储实例） |

## 4. 红线遵守情况

- **路线只走仓储**：导入写路线唯一入口是 `FileRouteRepository.writeRouteText`，复用原有 `writeText`（临时文件 + fsync + `ATOMIC_MOVE` + `REPLACE_EXISTING`）、8 MiB 单文件上限、`resolveRouteFile` 路径逃逸校验；并额外在落盘前用 `RouteJsonCodec.decode` 校验内容合法（≥2 点），损坏内容直接拒绝且不写文件。两个新方法没有进 `RouteRepository` 接口，避免污染领域契约。
- **算法层零 Android 依赖**：`backup/domain` 为纯 Java（仅 org.json），JVM 可测。
- **配置存储不混用**：模拟配置走 `SimulationPrefsStore` 的快照方法，设置页默认存储通过固定 key 集覆盖，两套存储在 adapter 层明确分界。
- **线程规则**：解析、导入、导出的所有 IO 与 JSON 处理在 `BackupCoordinator` 的单线程 executor 执行，回调统一经主线程 Handler post。
- **JSON 向后兼容**：信封解码容忍未知顶层字段与缺失数组；路线内容不动，无格式变更。

## 5. 导入策略（全局覆盖）

1. 选择文件后先 `parse`（不写任何数据）：统计路线总数 / 将覆盖数 / 设置项数，检测 `route_last_id` 与神秘功能映射中引用的路线是否存在于备份 routes 内，缺失则生成警告。
2. 红色警告弹窗展示统计与警告，`dismissOnOutsideTap = false`，取消则丢弃 pending。
3. 确认后 `apply`：逐条 `writeRouteText`（同 ID 即覆盖），随后两个设置存储整体覆盖（simulation 为 clear+重放；default 只覆盖已知 key，未知/缺失 key 清除回退默认值）。
4. 汇总 toast：导入条数、覆盖条数、设置项数、悬空引用数。

## 6. 测试覆盖（JVM 单测，先写测试后写实现）

- `FileRouteRepositoryTest`（新增 6 例）：原始文本读取字节一致；`writeRouteText` 字节保真创建/覆盖；坏 JSON / 不足两点 / 超大内容拒绝且不落盘；非法 ID 与路径穿越拒绝且不碰外部文件。
- `BackupEnvelopeCodecTest`（10 例）：路线内容往返字节一致；五种类型值往返；version 缺失/不支持拒绝；路线条目缺 id/content、含路径分隔、重复 ID 拒绝；未知 settings type / store / 缺 value 拒绝；容忍未知顶层字段。
- `BackupServiceTest`（9 例）：导出内容完整；parse 统计覆盖数；**用共享调用日志断言先路线后设置**；apply 覆盖计数；悬空 routeId 警告（含映射逐项检测）；typed 值正确传递到 store。

未覆盖（真机验证项）：`ServiceGo`/运行中导入设置后的热更新表现、Compose UI 交互、SAF 各文件管理器行为差异。导入建议在模拟停止时进行。

## 7. 已知边界与风险

- 导入设置后正在运行的 `ServiceGo` 不会自动读取新值（下次启动生效），运行页表单写回逻辑未动。
- 备份文件无签名/校验和（version 字段即为此预留）；恶意构造文件会被结构校验挡住形状错误，但无法防伪造。
- `route_completion_pending` 被排除是刻意的：导入不应伪造「模拟完成待确认」状态。
- default store 固定 key 清单（`BackupSettingsStores.DEFAULT_STORE_KEYS`）需要与设置页新增项保持同步，新增设置 key 时记得加进清单。
- 导出大量路线时信封可能很大（每条路线 8 MiB 上限），导出在后台线程，UI 无阻塞但无进度提示。

## 8. 验证状态

- 本机无构建环境：静态自检 + JVM 单测代码已完成。
- CI 已推 2 次验证（PR #2）：第 1 次编译错误（`openOutputStream` 无 `getFD()`，已修复）；第 2 次编译通过、139 例单测中 1 例失败（org.json 把小数解析成 `BigDecimal` 而非 `Double`，`decodeTypedValue` 拒绝了合法 float，已修复并用本地 JDK + 官方 org.json jar 独立跑全部 17 个领域测试通过：Codec 9/9、Service 8/8）。修复 commit `00865f6` 在本地分支，按「夜里推 1-2 次即停」约定未再推送——下次 `git push` 即可复绿。
- 真机验证项（UI 流程、SAF 文件管理器行为、导入后运行中服务的表现）待有环境时补验。
