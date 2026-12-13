# 配置导出与导入

## 设置页入口与生命周期

「日志开关」与「版本号」之间是备份分组。导出使用 SAF `CreateDocument("application/json")`，导入使用 `OpenDocument`。导入先在后台预检，成功后打开红色确认弹窗。确认按钮使用 `MochiDialogActionRole.Destructive`，点弹窗外部无法关闭。

原 `private class PendingImportViewModel` 编译为包私有顶层类。AndroidX 的 `JvmViewModelProviders` 反射构造该类时抛出 `IllegalAccessException`，打开设置页即崩溃。现在由 public 顶层 `SettingsBackupViewModel` 持有待确认导入、忙碌状态和刷新版本号。后台回调交给 ViewModel，Activity 只在有效时接收文件选择结果和展示提示。页面销毁时协调器停止接收任务并释放线程池，已接受的任务自然结束，避免中断写入。配置变化时，新的页面可接收仍有效的 ViewModel 结果。

设置页在文件选择和后台操作期间禁用备份入口。导入结束会推进刷新版本号，页面还注册了 SharedPreferences 监听并在离开组合时注销。开关切换读取当前存储值，防止将导入前的 Compose 缓存写回。异常详情经 XLog 记录，Toast 只显示面向用户的中文提示。

## 信封格式（version 1）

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

- 设置值支持 `string`、`int`、`long`、`float` 和 `boolean`。整数兼容 Android JSON 的 `Double` 和 JVM org.json 的 `BigDecimal`，须为范围内的整数。浮点设置拒绝非有限值和转换后溢出的值。
- 解码拒绝重复路线 ID、重复的 `(store, key)`、非法文件名和字段类型错误。未知顶层字段仍可保留兼容性，缺失的数组按空数组处理。
- 路线内容以原始文本保存。仓储用现有 `RouteJsonCodec` 预检，兼容历史顶层数组和字段名，落盘时沿用原始文本，保留 BD-09 和 WGS 坐标。

## 存储与导入顺序

1. `BackupCoordinator` 在后台读取 UTF-8 备份，读写上限均为 64 MiB。同一进程内的协调器共享操作锁，主线程接收结果。导出优先使用 `wt` 截断写入。旧 provider 拒绝时降级到 `w`，普通文件在写前显式截断。管道等不支持 fsync 的描述符触发 `SyncFailedException` 时记录警告。
2. `BackupService.parse()` 调用仓储检查每条路线的 ID、目标路径、8 MiB UTF-8 上限和可解析的至少两个点，并验证两套配置的键值类型。`FileRouteRepository.listRouteIds()` 只枚举文件名。引用告警检查目标机已有路线 ID 与备份中路线 ID 的并集。
3. 确认后，`BackupService.apply()` 经 `FileRouteRepository` 按 ID 新增或原子替换路线，再覆盖设置。两套 SharedPreferences 都在后台调用 `commit()` 并检查返回值。
4. 模拟配置类型表和读写逻辑位于 `SimulationPrefsStore`。缺失的持久配置回退默认值，未知持久键仍按支持的基本类型兼容。`route_completion_pending` 属于目标机运行态，导出和导入均跳过。
5. 默认偏好只覆盖 `BackupSettingsStores.DEFAULT_STORE_KEYS` 中的八个键，缺失项回退默认值。`setting_random_offset` 和 `setting_log_off` 是布尔值，其余六项是字符串。`SettingsScreen` 复用同一组常量。更新检查状态等其他默认偏好保持原值。

预检消除了格式、类型和内容错误导致的部分导入。路线文件与两套偏好跨多个独立写入操作，磁盘空间不足、权限变化或写盘失败仍可能留下已完成的写入。失败时显示提示并记录原始异常。正在运行的模拟服务是否重新读取偏好取决于已有调用链。

## 验证状态

- 已使用 `javac --release 17` 和 JUnit 独立运行 `BackupEnvelopeCodecTest`、`BackupServiceTest` 和 `FileRouteRepositoryTest`。项目指定的 org.json 与 Android JSON 兼容实现各通过 46 项。仓储测试通过文件构造器运行。
- 待 CI 验证 Android 编译、打包及完整单测。
- 待真机验证设置页启动、旋转与退出时的回调、导入后开关和数值刷新、不同 SAF provider 的覆盖写入与管道行为，以及模拟运行时导入后的配置生效时机。
