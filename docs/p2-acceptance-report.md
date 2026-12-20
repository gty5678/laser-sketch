# LaserSketch Home GUI P2 验收报告

- 基线：`main` `bab8010` → P1 收尾 `08bab3c`；本轮从 `08bab3c` 开始。
- 环境：macOS arm64；JDK 17（Android Studio JBR）；隔离 Android AVD `LaserSketchP0Test`（API 37，`emulator-5554`）；Xcode 27.3 / iOS 27.2 模拟器（`scripts/test-ios.sh` 临时创建并删除）；仓库未附加真实设备或用户数据。
- 本轮改动集中在共享首页/设备面板与 Android/iOS 宿主状态处理，未新增依赖、未改协议、存储 schema、几何或编辑器。

## 结果总表

| 任务 ID | 状态 | 修改文件与行号 | 证据 | 剩余风险 |
|---|---|---|---|---|
| P2-01-1 首屏创建/历史/空态；未 READY 不可测量 | 通过（模拟器 + 单元） | `shared-ui/.../HomeScreen.kt:101-118,270-282,460-464`；`HomeMeasurementLayoutInstrumentedTest.kt:235-315`；`HomeScreenInstrumentedTest.kt:246-295` | 360x640dp/English 实测：顶栏 56dp、测量卡 68dp（本轮压缩前同夹具为 128dp）、首排项目起点 328dp（压缩前 388dp）、底栏 72dp、首屏项目 2/14；全部非 READY phase 下 Measure 禁用并给出 `stateDescription` 原因，强制 `canMeasure=true` 也不能绕过 | 无 |
| P2-01-2 扫描、弹层、Android/iOS 候选与原生 picker 上下文 | 通过（模拟器；真机 BLE 未验证） | `IosDeviceScreen.kt:49,108-116`（仅 AWAITING_CHOICE 显示候选、稳定 tag、48dp）；`MainActivityDeviceFlowInstrumentedTest.kt:127-258`；`HomeScreenInstrumentedTest.kt:207-244,350-386`；`HomeScreenInstrumentedTest.kt` 重开 sheet 无重复扫描 | Android：picker 取消/选中各恢复一次 sheet、stale 回调拒绝、关闭 sheet 后候选保留；iOS 流程单测（`IosHomeDeviceFlowTest`）覆盖生成号、候选、选中；iOS UI 测试模拟器蓝牙失败提示通过 | iOS 候选列表滚动/点选未用 UI 自动化（模拟器无 BLE），仅由共享状态测试 + 代码审查覆盖；真机 GLM 未验证 |
| P2-01-3 READY 写错误、手动断开、后台/前台 | 通过（模拟器与 iOS 单测；真机未验证） | `MainActivityDeviceFlowInstrumentedTest.kt:276-318`；`IosHomeDeviceFlowTest.kt:201-230` | Android：READY 下 WRITE 失败不误报断开、测量仍可用并显示真实错误文案；手动断开后等待 1.3s 无自动重连且保留保存设备；iOS：后台释放链路、前台恢复重连且不依赖 sheet | 仅 fake transport；真实 GLM 的连接/断开时序未人工验证 |
| P2-01-4 重建/语言切换、回退/关闭、快速设备状态变化 | 通过（部分静态） | `MainActivity.kt:668-672`（移除按本地化 status 推测权限状态）；`MainActivityDeviceFlowInstrumentedTest.kt:320-340`；`HomeScreenInstrumentedTest.kt:297-348,350-386` | Activity 重建关闭临时 sheet、保留 filter、无新扫描/连接命令；返回键与关闭按钮只触发 dismiss；滚到第 14 项后切换 8 种 phase，卡片 bounds/项目菜单 ID 不变 | pending permission action / pending export id 在重建中的恢复仅为既有 `onSaveInstanceState` 静态审查，未端到端模拟系统文件选择器 |
| P2-02-1 共享视觉、UI/Token 与首页预算 | 通过（360dp 双端截图；全矩阵未截图） | `HomeScreen.kt:420-431`（窄屏下测量按钮两行自适应，宽屏恢复单行）；`docs/p2-evidence/*.png` | `android-home-360dp.png`（空库，English）、`android-home-360dp-device-sheet.png`、`ios-home-iphone18pro.png`（空库，中文）显示同一顶栏/设备 pill/测量卡/项目筛选/底栏顺序与 token；Android 弹层打开不移动底层卡片 | 未重新截取 `bab8010` 旧基线同屏对照；320/390/430/600/840dp 与 1.3/1.5/2.0 字体未逐一截图（由测试断言覆盖部分） |
| P2-02-2 Insets、动态字号、多语言 | 部分完成 | 未新增布局常量；`HomeScreen.kt` 既有 `systemBarsPadding`/响应式分支；`HomeMeasurementLayoutInstrumentedTest.kt:153-233` | `python3 scripts/check-localizations.py` 通过（611 keys，5 语言占位符/数组一致）；320/332/360/430dp × 1.0/1.5 读数不裁切；五语言长文案与 320dp/2.0 字体底栏测试通过；iOS 五语言切换+重启 UI 测试通过 | 横屏、系统键盘、刘海/小窗、真实安全区叠加未做双端人工截图；超大字体下个别语言未截图逐项检查 |
| P2-02-3 无障碍与触控 | 通过（自动化）；屏幕阅读器未人工听读 | `HomeScreen.kt:270-282,460-464`（phase 文案 + 禁用原因 stateDescription）；测试 `HomeScreenInstrumentedTest.kt:390-418`、`DeviceScreenInstrumentedTest.kt:51-67`、`ProjectScreenInstrumentedTest.kt:441-473` | 主要控件≥48dp；筛选 chip 选中态断言；装饰图标 `contentDescription=null`；项目菜单描述带项目名；`HomeTokenContrastTest` 全部 ≥4.5；量值均带 mm | TalkBack/VoiceOver 真机听读与开关朗读顺序未人工验证 |
| P2-02-4 动画克制/依赖 | 通过（静态审查） | 无新动画/依赖 | 仅使用 Material3 默认弹层过渡与真实 busy 时的进度指示；未引入第三方库 | “减少动画”系统偏好未在真机专项验证 |
| P2-02-5 项目网格 0/1/14/100/1000、同名、混合、失败、筛选空、删除最后一项、缩略图与滚动恢复 | 通过（模拟器 + JVM） | `ProjectScreenInstrumentedTest.kt:62-108,110-137,217-265,267-339,341-439,510-533`；`ProjectScreen.kt:66-116`；共享 `ProjectGridPolicyTest`/`ThumbnailSlotTest`/`ProjectThumbnailCropTest` | 懒加载初始不组合末项、真实纵滑到第 14 项、100/1000 项组合数有界、同名项目按 ID 操作、删除最后一项显示空态、失败可重试、筛选与滚动状态不同重组、返回/旋转后位置恢复；Android catalog 实时改名/删除 | 1000 项 1000 张真实图片解码性能未做设备基准；iOS 大目录仅靠共享投影/单测，未跑 1000 项 UI 测试 |
| P2-03-1 HomeScreen/DeviceScreen/ProjectScreen 既有测试语义 | 通过 | `HomeScreenInstrumentedTest.kt:60-244`；`DeviceScreenInstrumentedTest.kt:22-76`；`ProjectScreenInstrumentedTest.kt` 全文件 | 保留 import/settings(语言)/history/filter/photo/sketch/measure 回调链；scan/connectSaved/disconnect enabled 条件与一次回调；所有 `HomeDevicePhase` 投影（含 transport READY 但协议未 READY）；垂直网格/类型标识/菜单/空库 | 无 |
| P2-03-2 MeasurementScreen / CSV 语义 | 通过 | `MeasurementScreenInstrumentedTest.kt:51-87`；`MeasurementCsvInstrumentedTest.kt:18-31` | 分页后滚动至最旧记录可见；Double 精度值同时出现在“当前读数”与“最新历史行”并断言精确字符串；同时间戳按 ID 删除；CSV 表头改用当次资源（不再硬编码中文），精度/格式断言未放宽；5 项相关仪器测试通过 | 无 |
| P2-03-3 iOS UI 回归 | 部分完成 | `LaserSketchUITests.swift:327-345`（项目快滚/菜单取消/删除/改名）；`IosHomeDeviceFlowTest.kt:201-230`；`IosDeviceScreen.kt` | 隔离模拟器：`testHomeLanguageSwitchAndPersistence`、`testSimulatorBluetoothScanReportsUnavailable`、`testMeasurementAndDevicePanelsAreReachableWithoutRequestingBluetooth`、`testMultipleProjectsScrollVerticallyAndMenuTargetsStableProject`、`testEmptyLibraryAndFilteredEmptyStateUseControlNames` 5/5 通过；`testImportFromSystemFilePicker`、`testNativeProjectExchangeSheets` 通过 | `testSystemPhotoPickerAndAnnotationFlow` 在既有标注步骤 `LaserSketchUITests.swift:662` 失败（Add photo 入口可达后，标注编辑器拖拽 Dimension 未产生 Annotations: 1），与本轮首页/设备改动无关；未跑完整 iOS UI 套件 |
| P2-03-4 既有草图/标注回归定位 | 既有失败，未修复（不属本轮） | 本轮 diff 未触及 Sketch/Annotation 编辑器、几何或导出实现 | 42 项历史仪器测试批次中 14 失败：3 项为测量/CSV 旧断言（已修正并通过），余 11 项位于 `SketchActivityProjectInstrumentedTest`（7）与 `AnnotationActivityProjectInstrumentedTest`（4），均为既有断言/语义差异，P1 记录已列为未触及旧测试失败 | 按任务书不重写几何/导出；需单独基线回归处理 |
| 验证命令 | 通过（见下） | — | `./scripts/check-mobile.sh` 退出 0；`:app:connectedDebugAndroidTest` 定向 59 项全通过；最终微调后再跑 Home 12 项、MainActivity/Device 16 项全通过；`scripts/test-ios.sh` 选定 5 项 Home/语言/空态通过，另 3 项中 2 项通过 | 未运行全量 Android `connectedDebugAndroidTest`（含既有 11 项草图/标注失败）与全量 iOS UI |

## 实际执行记录

1. `./scripts/check-mobile.sh` → 退出 0：五语言检查、边界检查、`:shared:jvmTest`、`:shared-ui:jvmTest`、`:app:testDebugUnitTest`、`:app:assembleDebug`、`:shared:iosSimulatorArm64Test`、`:shared-ui:iosSimulatorArm64Test`（含新增 iOS 前后台连接测试）、iOS 模拟器/真机构建全部成功。
2. `ANDROID_SERIAL=emulator-5554 ./gradlew :app:verifyInstrumentationDevice :app:connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=<Home,Device,Project,HomeMeasurement,MainActivityDeviceFlow,MainActivityPermissionSync,AndroidBleDevicePicker,Measurement,MeasurementCsv,AndroidBleTransport,AppLanguage,ProjectTransfer>` → `Starting 59 tests`，59/59 通过。
3. 最终微调（宽屏保留单行测量按钮）后复跑：`HomeMeasurementLayoutInstrumentedTest,HomeScreenInstrumentedTest` → 12/12 通过；`MainActivityDeviceFlowInstrumentedTest,MainActivityPermissionSyncInstrumentedTest,DeviceScreenInstrumentedTest` → 16/16 通过。
4. `./scripts/test-ios.sh -only-testing:...`（隔离模拟器）→ 首页 5 项：`testHomeLanguageSwitchAndPersistence`、`testSimulatorBluetoothScanReportsUnavailable`、`testMeasurementAndDevicePanelsAreReachableWithoutRequestingBluetooth`、`testMultipleProjectsScrollVerticallyAndMenuTargetsStableProject`（含改名）、`testEmptyLibraryAndFilteredEmptyStateUseControlNames` 全部通过；导入/导出 3 项批次：`testImportFromSystemFilePicker`、`testNativeProjectExchangeSheets` 通过，`testSystemPhotoPickerAndAnnotationFlow` 在既有标注断言失败（同上）。
5. 历史测试批次（42 项）中修正后复跑 `MeasurementScreenInstrumentedTest,MeasurementCsvInstrumentedTest` → 5/5 通过；剩余 11 项草图/标注旧测试失败保留记录，未修改其断言。

## 实测布局指标（360x640dp，English fixture，14 项混合项目）

```
topBar=56.0dp  measurementCard=68.0dp  firstProjectTop=328.0dp  bottomActions=72.0dp  visibleProjects=2/14
```

- 本轮压缩前（P1 代码同一夹具）：测量卡 128dp、首排项目 388dp；改为窄屏两行按钮 + 紧凑间距后测量卡 68dp，回到 64–80dp 预算，且按钮文案两行完整无省略。
- 打开设备 sheet 前后项目卡片 `boundsInRoot` 完全一致；sheet 为上层覆盖，不推移底层网格。
- 截图证据：`docs/p2-evidence/android-home-360dp.png`、`android-home-360dp-device-sheet.png`（Android 12+ 隔离模拟器，`wm size 945x1680` / density 420）、`ios-home-iphone18pro.png`（临时隔离 iPhone 18 Pro 模拟器，最终构建）。

## 未验证与人工清单

- 真实 Android 12+ 设备 + 真实 Bosch GLM：权限拒绝/授予、扫描、候选选择/取消、READY 测量、写命令错误、手动断开不自动重连、后台/前台、旋转期间权限/导出、持续记录。
- 真实 iOS 设备 + 真实 Bosch GLM：同上 + 后台/前台重连 + 原生照片/文件/分享切换。
- 完整视觉矩阵：320/360/390/430/600/840dp × 1.0/1.3/1.5/2.0 字号的双端截图；本轮只实际截取 Android 360dp 与 iPhone 18 Pro 中文首页及 Android 设备弹层，其余由语义/布局测试覆盖。
- Android 旋转中的 pending permission action / pending export id 端到端验证（仅静态审查保存与恢复路径）。
- 全量 Android `:app:connectedDebugAndroidTest` 与全量 iOS UI 套件：因既有草图/标注旧失败未清零，未宣称全量通过。
- TalkBack/VoiceOver 真机人工听读、系统“减少动画”偏好与横屏/键盘/刘海安全区人工检查。

## DeepSeek 收尾（LS-P2-01～04）

| 任务 | 处理与代码位置 | 验证 |
|---|---|---|
| LS-P2-01 同会话重建不反转手动断开 | `MainActivity.kt`：新增 `manualDisconnectPaused` 会话标记，仅在显式「断开」置位，仅随 `onSaveInstanceState` 保存该标记而非整个 `autoReconnectEnabled`；重建 `onCreate` 恢复为 `autoReconnectEnabled=false` 且 `ensurePermissions()` 不再自动连接；显式 `CONNECT_SAVED`/`onConnected` 清除暂停并恢复正常重连。权限回调改为 `onPermissionResult()`：仅在 `permissionRequestInFlight` 时消费一次，按 `hasPermissions()` 真实状态而非返回 map 的 `values.all` 决定是否执行；取消/缺项且实际未授权时不扫描/不连接。`onSaveInstanceState` 保存 `permissionRequestInFlight`，重建时不再重发同一原生权限请求。导出回调抽取为 `onExportDocumentResult()`，取消 URI 只清空 pending id、不触发出文件；pending 导出 id 随 Bundle 恢复。 | `MainActivityDeviceFlowInstrumentedTest`：`manualDisconnectPauseSurvivesRecreationAndExplicitConnectResumesOnce`、`cancelledOrPartialPermissionResultDoesNotActAndFullGrantRetryRunsOnce`、`emptyPermissionMapStillActsOnceWhenSystemPermissionsAreActuallyGranted`、`pendingPermissionRequestSurvivesRecreationWithoutRelaunch`、`exportCancelAfterRecreationPreservesPendingIdAndNeverExports` 全部通过；独立 `MainActivityColdStartReconnectInstrumentedTest.coldStartWithoutManualPauseStillAutoConnectsSavedDeviceOnce` 验证无暂停冷启动仍自动连接已保存设备一次。 |
| LS-P2-02 未就绪测量可读禁用原因 | 复用 `HomeDevicePhase` 派生 `homeDevicePhaseLabel` 作为 `home-measure` 的 `stateDescription`（`HomeScreen.kt:101-120,457-469`），不解析展示文案；READY 清除旧原因。 | `HomeScreenInstrumentedTest.measureButtonDisabledReasonCoversDisconnectedInitializingDeniedAndStaysQuietWhenReady` 覆盖 DISCONNECTED/CONNECTING(initializing)/PERMISSION_DENIED/READY 的原因、enabled 与清除；既有全 phase 用例通过。TalkBack/VoiceOver 真机听读仍未人工验证。 |
| LS-P2-03 按在途操作防重并允许完成后重试 | `DeviceScreenState` 增加 `scanInFlight`/`connectSavedInFlight`，`DeviceScreen` 在扫描/连接保存进行中禁用对应按钮；`MainActivity` 由 `scanRound.outcome == SCANNING`、pending 权限动作与 `connectRequestInFlight` 派生门控，`requirePermissionThen` 对同类在途请求直接返回；失败/结果/取消/断开/销毁时释放；显式「连接已保存设备」与扫描在完成后仍可再次触发。新草图：`createSketchInFlight` 锁定一次导航，`HomeScreen(createSketch)` 按钮禁用，完成/失败/取消在 `finally` 释放，不跨会话保存。iOS 保留现有 `busy` 与 P0 迟到回调语义，仅补 busy 断言。 | Android：`repeatedScanTapWhileInFlightDoesNotReplaceTheActiveScan`、`repeatedConnectSavedTapDoesNotRestartInFlightConnection`、`repeatedCreateSketchTapWhileSavingCreatesAndNavigatesOnce`（阻塞 `ProjectServices.createSketchGate` 验证仅 1 次入队/1 个工程/1 次导航）通过；`DeviceScreenInstrumentedTest` 验证在途标记禁用对应按钮；iOS `IosHomeDeviceFlowTest` 增加 scanning/busy 与失败释放断言（`scripts/check-mobile.sh` 含 `iosSimulatorArm64Test` 通过）。 |
| LS-P2-04 P2 独有集成证据（本轮可执行部分） | `HomeScreenInstrumentedTest` 新增 `verticalSwipeReachesFourteenthProjectAndBleChangesKeepFilterAndMenuIdentity`：360×480dp 初始不组合第 14 项，用真实 `swipeUp` 手势到达后切换 8 种 BLE phase，校验 selected filter、首可见项目 key/偏移、第 14 项 bounds 与同名菜单 ID 不变；`sheetSwipeDownAndOutsideTapDismissOnlyOnce` 校验下滑与遮罩点击只触发 dismiss；`createSketchActionDisablesWhileHostReportsPendingNavigation` 校验新建按钮门控。iOS UI 测试在设备面板用例追加下滑关闭且无 BLE 失败提示断言。 | Android 定向：Home/Device/MainActivityPermissionSync 19 项通过；HomeMeasurementLayout/ProjectScreen/MainActivityDeviceFlow/AppLanguage 40 项通过；DeviceScreen 6 项与冷启动 1 项通过。iOS 隔离模拟器 `testMeasurementAndDevicePanelsAreReachableWithoutRequestingBluetooth` 通过（含下滑关闭）。iOS 模拟器共享测试与双端构建见 `check-mobile.sh` 记录；完整 P2 视觉矩阵截图、真实 GLM 与 TalkBack/VoiceOver 仍属未人工验证项。 |

6. 收尾复跑：Android 隔离 AVD `LaserSketchP0Test` 上 `MainActivityDeviceFlowInstrumentedTest` 17/17、`HomeScreen/DeviceScreen/MainActivityPermissionSync` 19/19、`HomeMeasurementLayout/ProjectScreen/MainActivityDeviceFlow/AppLanguage` 40/40、`DeviceScreenInstrumentedTest` 6/6、`MainActivityColdStartReconnectInstrumentedTest` 1/1 通过；iOS 隔离模拟器设备面板 UI 测试通过。
