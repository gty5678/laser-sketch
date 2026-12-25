# LaserSketch 第三轮 Bug 修复验收报告

- 审计基线：`27fb1629696c7303d13a60641c9beedcf269daa3`（`origin/main`）。
- 本轮开始前本地 HEAD：`a6e3a62`（第二轮修复 `2c8a504..3bbe797` 与第二轮报告 `a6e3a62`，此前未推送）。
- 第三轮新增修复 commit：`4c92bba`（LS-014）、`21fc9ae`（LS-015）、`3dd6035`（LS-016）、`4609e97`（LS-017）、`baecea7`（LS-018）；行为/格式文档与本报告随后单独提交。
- 环境：macOS arm64；JDK 17（Android Studio JBR）；Android SDK 隔离 AVD `LaserSketchP0Test`（API 37 / Android 17，arm64，`emulator-5554`，2 GiB RAM / 228 MiB heap）；Xcode 27.3、iOS 27.2 隔离模拟器（`scripts/test-ios.sh` 临时创建并删除）。未连接或操作任何真实用户设备、照片、工程或测量数据。
- 约束执行：未使用真实设备数据；未执行 push/tag/release（按用户本次要求完成后统一推送）；工作区原有未提交的 `.workbuddy/memory/2026-12-24.md` 未纳入提交。

## 逐项验收表

| 任务 ID | 状态 | 基线与修复 commit | 根因与审计差异 | 修改文件 | 失败复现与修复后验证 | 兼容性 / 性能 | 剩余风险与未验证项 |
| --- | --- | --- | --- | --- | --- | --- | --- |
| LS-008（P1） | 已修复并复验（第二轮） | `27fb162` → `2c8a504` | 与第二轮报告一致：多段共线墙链长度驱动。本轮未重复修改，完整回归中 `ChainWallDimensionTest` 等全部通过 | 见 `docs/bug-fix-round2-report.md` | `:shared:jvmTest` 549/549、`:shared:iosSimulatorArm64Test` 549/549 通过 | 无格式变化 | 真实 UI 手势点选多段墙链未真机验收 |
| LS-009 / LS-010（P1） | 已修复并复验（第二轮） | `27fb162` → `3f667af` | 与第二轮报告一致：可逆 Binding 事务替代快照推断。本轮未重复修改，`ProjectServiceTest` 等全部通过 | 同上 | `:shared:jvmTest` 549/549、双端构建通过 | `.lsk` 字段不变，旧格式可读 | 跨重启撤销仍不保存（既有设计） |
| LS-011（P1） | 已修复并复验（第二轮） | `27fb162` → `1680ba7` | 与第二轮报告一致：ZIP 容器字节读写对称限制。本轮未重复修改，`AndroidProjectArchiveTest` 等通过 | 同上 | `:app:testDebugUnitTest` 68/68、`:shared:jvmTest` 549/549 | 合法旧 `.lsk` 兼容 | 真机文件选择器大数据往返未验证 |
| LS-012（P2） | 已修复并复验（第二轮） | `27fb162` → `a9870e7` | 与第二轮报告一致：BLE 连接 session / 扫描 operation 隔离迟到回调。本轮未修改；`MainActivityDeviceFlowInstrumentedTest` 定向通过 | 同上 | 本轮 Android 定向仪器测试 46/46 含该用例；`:shared` 测试通过 | 仅内存会话标识 | **真机 Bosch GLM 未验证**：权限、扫描、连接、READY 测量、断开与重连时序待真机验收 |
| LS-013（P2） | 已优化并复验（第二轮） | `27fb162` → `b19916a` | 与第二轮报告一致：流式校验/保存/导出与内存基准。本轮未重复修改；`ProjectArchiveBenchmarkInstrumentedTest` 默认 Assume 跳过，未重跑基准 | 同上 | 回归测试通过；基准数据沿用 `docs/zip-memory-benchmark.md` | 保存/导出常量级堆 | 本轮未重测峰值内存；iOS 无等价基准；低内存真机未验证 |
| LS-014（P1） | 已复现、已修复、已验证 | `27fb162` → `4c92bba` | 与审计一致：`SplitWallCommand` 按 `after <= firstLength` / `before >= firstLength` 分配门窗，却未检查新宿主墙必须严格长于门窗；构造 4000 mm 墙 + 900 mm 门在 900 mm 或 3100 mm 处分割会被命令接受，但 `ProjectSerializer.encode` 拒绝，后续保存失败。修复：`OpeningGeometry.fitsHost` 统一“位于墙内且宽度严格小于墙长”规则，Add/Update/UpdateWalls/Serializer/Split 全部复用；分割对两段宿主墙逐门窗校验，失败原子返回 null，文档/历史不变 | `shared/.../geometry/OpeningGeometry.kt`（`fitsHost`）；`shared/.../command/SplitWallCommand.kt`（分割门窗校验）；`shared/.../command/SketchCommand.kt`（Add/Update/UpdateWalls 复用）；`shared/.../storage/ProjectSerializer.kt`（`validateGeometry` 复用）；`shared/src/commonTest/.../command/SplitWallCommandTest.kt` | 新增 3 项测试修复前 2 项失败（首段/次段等于门宽均被接受）；修复后覆盖 DOOR/WINDOW、首尾两段、等于/略大于墙长、多门窗、序列化往返与 Undo/Redo。`SplitWallCommandTest` 15/15 通过 | 无格式变化；旧合法工程兼容；拒绝会产生非法门窗的分割 | Android/iOS 编辑入口共用共享命令；未做真机手势验收（共享命令与双端编译/测试覆盖） |
| LS-015（P1） | 已复现、已修复、已验证 | `27fb162` → `21fc9ae` | 与审计一致：`MeasurementSaveQueue.close()` 先关闭 Channel 再立即取消 writer，排队中及保存中的已接受记录丢失；iOS `close()` 调用后很快取消 scope。修复：`close(timeoutMillis)` 先停止接收、关闭 Channel、等待 writer 排空；带超时关闭超时后取消 writer 并对正在保存及排队记录逐条发布 `SaveFailed`、累加 `abandonedRecords`；幂等、不取消宿主 scope。`IosAppServices.close()` 先取消 BLE 事件订阅与等待状态，再排空测量队列与已接受工程保存，最后取消 scope；超时未排空记录为 `storage_error` | `shared/.../measurement/MeasurementAcquisition.kt`（`MeasurementSaveQueue`）；`shared-ui/src/iosMain/.../IosAppServices.kt`（`eventsJob`、`closed`、`beforeMeasurementSave` 测试缝、`close()`）；`shared/src/commonTest/.../measurement/MeasurementQueueLifecycleTest.kt`；`shared-ui/src/iosTest/.../IosServicesCloseTest.kt` | 新增共享测试：正常关闭排空 3 条已接受记录并拒绝关闭后入队、超时强制关闭对 3 条未完成记录发布 `SaveFailed` 且 `abandonedRecords=3`、空队列/重复关闭/保存异常；新增 iOS 服务级测试：阻塞首条保存时连续接收 3 条并 `close()`，释放后 3 条全部持久化且 `failure=null`。修复前同场景 writer 被立即取消导致记录丢失 | 无存储格式变化；正常关闭仅多等待已接受记录完成 | 系统强杀/后台时间预算内无法保证零丢失；真机后台/前台未验证 |
| LS-016（P2） | 已复现、已修复、已验证 | `27fb162` → `3dd6035` | 与审计一致：Android 实时记录走保存队列，而 `enqueue { clear() }` 直接调用仓库，清空可插入旧队列写入之间；iOS 历史页直接调用 `measurements.clear()/delete()` 同样绕过串行 writer。修复：共享队列增加 `execute` 串行业务通道，与实时保存共享 Channel 接受顺序；Android `MeasurementServices.enqueue` 与 iOS `clearMeasurements/deleteMeasurement` 统一走该通道；清空失败向调用方抛出 | `shared/.../measurement/MeasurementAcquisition.kt`（`execute`）；`app/.../MeasurementServices.kt`；`shared-ui/src/iosMain/.../IosAppServices.kt`；`shared-ui/src/iosMain/.../IosDeviceScreen.kt`；`shared/src/commonTest/.../MeasurementQueueLifecycleTest.kt`；`shared-ui/src/iosTest/.../IosServicesCloseTest.kt` | 新增测试：阻塞首条保存时排队 A/B/C，再提交 clear，随后到达 D；释放后顺序严格为 `save:a,save:b,save:c,clear,save:d`，最终仅保留 D；清空异常被调用方捕获且后续保存/删除/重复清空正常；iOS 服务级测试验证清空夹在排队记录与后续记录之间。修复前 clear 可插队导致旧记录回魂 | 不改变数据库结构；业务操作串行等待 | 真机 UI 清空/删除交互未手工验收（共享队列与 iOS 服务测试覆盖） |
| LS-017（P2） | 已复现、已修复、已验证 | `27fb162` → `4609e97` | 与审计一致：`Project` 只校验路径单独合法与精确不重复，`assets/photo` 与 `assets/photo/image.jpg` 可同时存在；iOS 写入文件系统时文件/目录冲突。修复：共享 `AssetPathRules.firstConflict` 在完整路径集合上禁止重复、目录前缀冲突（双向、与顺序无关）、大小写等价与 Unicode 规范化等价碰撞；`canonicalAssetPathKey` 通过 expect/actual 在 JVM/Android 用 NFC+lowercase、iOS 用 `precomposedStringWithCanonicalMapping`+lowercase；`Project` 初始化即拒绝，新建/导入/保存/导出统一；`assets/photo` 与 `assets/photo2` 兄弟名称合法 | `shared/.../model/AssetPathRules.kt`；`shared/src/jvmMain/.../AssetPathRules.jvm.kt`；`shared/src/androidMain/.../AssetPathRules.android.kt`；`shared/src/iosMain/.../AssetPathRules.ios.kt`；`shared/.../model/Project.kt`；`shared/src/commonTest/.../model/ProjectTest.kt`；`shared/src/commonTest/.../storage/ProjectSerializerTest.kt`；`app/src/test/.../AndroidProjectArchiveTest.kt`；`shared-ui/src/iosTest/.../IosArchiveTest.kt` | 修复前冲突路径被接受；修复后共享模型/编解码/双端归档均拒绝，冲突 ZIP 两种条目顺序使用同一 base64 夹具，Android 断言 `INVALID_DATA`，iOS 导入失败且目录无半成品；合法兄弟路径与深层目录跨端往返保持资产字节；原路径穿越/重复条目等测试通过 | 旧归档含冲突路径时明确拒绝导入而非静默改名；正常 UUID 照片工程不受影响 | 旧冲突归档无自动迁移/重命名（按任务要求不删除、不覆盖、不静默改关联）；真机文件系统行为由 APFS 语义与测试覆盖 |
| LS-018（P2） | 已复现、已修复、已验证 | `27fb162` → `baecea7` | 与审计一致：协议 READY 由 `LaserDevicePhase.READY` 表示，但通知处理只检查传输 READY；初始化写确认前收到合法帧会被立即交付并保存，且上层 acquisition 尚未 `onReady`，记录归入 session 0 或可能被旧会话状态误用。产品预期确定为：初始化期间合法帧**暂存**，初始化成功并同步新会话后按到达顺序交付；初始化失败、超时或取消则丢弃。修复：`BoschLaserDevice` 在协议未就绪或正在发布 READY 时暂存（上限 64 帧），`connect()` 设置 READY 后 `yield()` 让状态观察者发布新 acquisition 会话，再按当前传输会话/设备校验后 flush；失败/取消/断开清理暂存 | `shared/.../bosch/BoschLaserDevice.kt`（暂存、`flushing`、`flushPending`、`connect`/`disconnect`/`close`）；`shared/src/commonTest/.../bosch/BoschLaserDeviceTest.kt`；`shared-ui/src/iosTest/.../IosServicesCloseTest.kt` | 新增 3 项共享测试：初始化写阻塞时合法帧不交付/不保存/序号 0，释放后按新会话交付且 READY 后首帧同会话；初始化失败与取消丢弃暂存并可干净重连；同一设备重连时新初始化帧归入新会话而非旧会话。iOS 服务级测试验证初始化帧在 `LaserDevicePhase.READY` 前不入库、就绪后以 session 1 保存一次。修复前初始化帧立即入库且 session=0/旧会话 | 无存储格式变化；暂存有界，不改变测量历史格式 | **真实 GLM 是否在初始化期发帧及其时序未验证**；真机写入超时/断开/重连需验收；与 LS-012 共用会话隔离但未在真机复测 |
| TEST-01（Android 草图历史失败复核） | 已复核（第二轮修复，本轮定向复验） | `27fb162` → `c6969c2` | 沿用第二轮：7 项中 1 项产品缺陷（空撤销清选择）+ 2 项测试与规范不一致 + 4 项过时断言 | 见 `docs/bug-fix-round2-report.md` | 本轮隔离 AVD 定向包含 `SketchActivityProjectInstrumentedTest` 的 46 项批次全部通过 | 无 | 未重跑完整 Android 套件 |
| TEST-02（Android 照片标注历史失败复核） | 已复核（第二轮修复，本轮定向复验） | `27fb162` → `c6969c2` | 沿用第二轮：3 项 Tab 语义断言 + 1 项硬编码语言 | 同上 | 同上 46/46 通过 | 仅测试修正 | 未重跑完整 Android 套件 |
| TEST-03（iOS 照片标注历史失败复核） | 已复核（第二轮修复，本轮复验） | `27fb162` → `3bbe797` | 沿用第二轮：测试拖拽坐标与 top-aligned 视口不匹配，非产品缺陷 | 同上 | 本轮 `./scripts/test-ios.sh` → 退出 0，`Executed 19 tests, with 0 failures`（含 `testSystemPhotoPickerAndAnnotationFlow`） | 仅测试改动 | 依赖隔离模拟器相册夹具 |
| TEST-04（双端回归与验收） | 部分完成（真机/全量 Android 未执行） | 全部提交后 | 双端构建、核心/共享 UI 测试、Android 定向仪器测试、iOS 全量 UI 通过；完整 Android `connectedDebugAndroidTest` 未重跑（第二轮基线存在 35 项与本轮无关的既存失败） | 见下方验证命令 | `./scripts/check-mobile.sh` 退出 0；Android 定向 46/46；iOS UI 19/19；第一轮/第二轮修复相关测试全部通过 | — | **未验证**：真实 Android/iOS 设备 + Bosch GLM；完整 Android 全量仪器测试；真机性能与低内存；iOS 真机系统面板/后台恢复 |

## 实际执行的验证命令与结果

1. `JAVA_HOME="/Applications/Android Studio.app/Contents/jbr/Contents/Home" ./scripts/check-mobile.sh` → **退出 0**
   - `python3 scripts/check-localizations.py` 通过；
   - `:shared:checkSharedBoundaries`、`:shared-ui:checkSharedUiBoundaries` 通过；
   - `:shared:jvmTest` **549/549**（新增 13 项：LS-014 3、LS-015/016 5、LS-017 2、LS-018 3）；
   - `:shared-ui:jvmTest` **226/226**；
   - `:app:testDebugUnitTest` **68/68**（新增 LS-017 归档测试 1 项）；
   - `:app:assembleDebug` 成功；
   - `:shared:iosSimulatorArm64Test` **549/549**；`:shared-ui:iosSimulatorArm64Test` **237/237**（含 `IosServicesCloseTest` 3 项、`IosArchiveTest` 新增 1 项）；
   - iOS 模拟器与真机 `xcodebuild` 均 `** BUILD SUCCEEDED **`。
2. Android 定向仪器测试（隔离 AVD `LaserSketchP0Test`，`emulator-5554`）：
   `ANDROID_SERIAL=emulator-5554 ./gradlew :app:verifyInstrumentationDevice :app:connectedDebugAndroidTest --offline -Pandroid.testInstrumentationRunnerArguments.class=com.example.boschlaser.SketchActivityProjectInstrumentedTest,com.example.boschlaser.AnnotationActivityProjectInstrumentedTest,com.example.boschlaser.MeasurementScreenInstrumentedTest,com.example.boschlaser.MeasurementDeleteInstrumentedTest,com.example.boschlaser.MeasurementCsvInstrumentedTest,com.example.boschlaser.ProjectTransferInstrumentedTest,com.example.boschlaser.HomeMeasurementLayoutInstrumentedTest,com.example.boschlaser.AndroidMeasurementRepositoryInstrumentedTest`
   → **退出 0，`Finished 46 tests ... (0 skipped) (0 failed)`**。
3. iOS 全量 UI（隔离模拟器）：
   `./scripts/test-ios.sh` → **退出 0，`Executed 19 tests, with 0 failures (0 unexpected)`**，含 `testSystemPhotoPickerAndAnnotationFlow`。

## 剩余风险与未验证项

- **真机 BLE（Android/iOS + Bosch GLM）未执行**：无可用真实设备，按要求不操作真实设备。LS-012、LS-018 仅由 fake transport / 共享与 iOS 服务测试覆盖；真实 GLM 初始化期间是否发送帧、写超时、断开/重连及连续读数需真机验收，不能声明真机通过。
- **完整 Android 全量仪器测试未在本轮重跑**：第二轮记录基线 `27fb162` 与修复后均有 35 项与本轮无关的既存失败（主题/绘制/布局等旧断言），本轮仅运行相关 46 项定向测试且全部通过；建议作为独立后续任务处理既存失败。
- **LS-013 内存基准未在本轮重测**：沿用第二轮隔离 AVD 基准数据（`docs/zip-memory-benchmark.md`）；iOS 无等价内存基准；低内存真机未验证。
- **LS-017 旧归档策略**：含文件/目录冲突路径的旧 `.lsk` 现在在导入前明确拒绝，不做自动重命名或静默改照片关联；正常 UUID 资产路径工程不受影响。
- 真机 iOS 相册/文件/分享系统面板、后台/前台切换、VoiceOver、大字体/横屏等人工检查未执行。
