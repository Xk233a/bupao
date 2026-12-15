# 发布与维护指南

本文说明构建验证与正式发布的边界、版本与签名约束，以及人工排错入口。内容依据 [CI 流水线](../.github/workflows/ci.yml)、[发布流水线](../.github/workflows/release.yml)、[app/build.gradle](../app/build.gradle) 与 [update.json](../update.json)。

## CI 与发布的分工

[ci.yml](../.github/workflows/ci.yml) 在推送到 `main`、向 `main` 提交 PR 或手动触发时运行，依次执行 Debug APK 编译、`testDebugUnitTest`、Release 编译（验证 R8 与资源收缩）、`lintDebug` 与 `lintRelease`，并上传 Lint 报告及 Debug/Release APK。CI 不创建 Release。签名可通过 `BUPAO_CI_KEYSTORE_BASE64`、`BUPAO_CI_STORE_PASSWORD`、`BUPAO_CI_KEY_PASSWORD`、`BUPAO_CI_KEY_ALIAS` 注入测试签名，未配置时跳过签名注入，仍可完成编译验证。`BUPAO_MAPS_API_KEY` 可作为百度地图 AK 注入，未配置也能编译。

[release.yml](../.github/workflows/release.yml) 与 CI 分离，仅由 `v*` tag 推送或人工触发 `workflow_dispatch` 运行。流水线先校验 tag、`app/build.gradle` 的 `versionName`、`update.json` 及 APK 文件名，再注入正式签名、运行 `testReleaseUnitTest` 与 `assembleRelease`、校验 APK 签名 SHA-1，最后创建 GitHub Release 并上传 `bupao-release-<tag>` artifact。

## 版本与更新清单约束

tag 必须符合 `v<major>.<minor>.<patch>`，可带 `-<预发布后缀>`。`versionName` 必须与 tag 完全一致，APK 名固定为 `bupao_arm64_v8a_<versionName>.apk`。

正式版本要求 `update.json` 的 `version` 与 tag 一致，且 `download_url` 以该 APK 文件名结尾。客户端下载更新时除流水线校验文件名外，还会校验仓库 `/releases/` 前缀与 `.apk` 后缀。带后缀的预发布 tag 不会更新正式渠道，必须保留 `update.json` 中的正式版本号。带后缀的发布标签会在 GitHub Release 中标记为预发布且不设为最新，不带后缀的正式标签则设为最新。

`update.json` 当前记录正式版本 `v3.2.0`，`download_url` 指向 `bupao_arm64_v8a_v3.2.0.apk`。

## 签名与 Secrets

正式发布只接受 `BUPAO_RELEASE_KEYSTORE_BASE64`、`BUPAO_RELEASE_STORE_PASSWORD`、`BUPAO_RELEASE_KEY_PASSWORD`、`BUPAO_RELEASE_KEY_ALIAS` 四个 Secrets，任一缺失即失败，不会回退到其他签名。流水线用解码后的 keystore 生成临时 `signing.properties`，要求 `STORE_FILE=release-keystore.jks`。

APK 构建后用 `apksigner` 检查证书 SHA-1，必须等于流水线内固定的 `96A962793823802D21320A0DC958217BEEBC0252`。该值不来自 Secrets，更换正式密钥时需要同步修改发布流水线。百度地图 AK 通过 `BUPAO_MAPS_API_KEY` 注入发布任务。

## 手动触发与排错

手动发布前先确认标签已存在，且 `workflow_dispatch` 选择的 ref 正是目标 tag。可从 Actions 页面选择「发布流水线」，在 Run workflow 中选择目标 tag 对应的 ref，并填写可选的 `notes` 字段后运行。该流水线不会创建 tag。

常见失败及排查方向如下。

- 报错提示选择版本标签，说明触发 ref 不是符合格式的 `v*` tag。
- 报错 `versionName` 与 tag 不一致，先同步 `app/build.gradle` 的 `versionName` 与 `versionCode`，再在对应提交打 tag。
- 报错 `update.json` 版本或 APK 文件名不一致，正式发布先同步清单中的 `version` 与 `download_url`，预发布则确认清单仍指向正式版本。
- 报错缺少 `BUPAO_RELEASE_*` Secrets，补全四个发布签名 Secrets 后重跑。不要用 CI 测试签名替代正式签名。
- 报错签名指纹不是正式发布密钥，检查 keystore 是否为正式密钥，以及 `KEY_ALIAS` 是否指向正确条目。
- 报错 APK 文件缺失或上传 artifact 失败，检查 `app/build/outputs/apk/release/` 下是否生成与 tag 对应的正确文件名，并确认 Release 构建步骤已通过。