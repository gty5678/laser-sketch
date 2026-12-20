# Android / iOS 双端开发与验证

同一仓库生成 Android 和 iOS 两个独立应用。两端复用 `shared` 的编辑文档、几何命令、Bosch 协议、工程序列化及 `shared-ui` 的界面组件与场景绘制；平台适配分别实现。共享代码和 `.lsk` 格式保持一致，不包含云端数据自动同步。

## 当前实现

| 范围 | iOS 实现 | 自动化验证与边界 |
| --- | --- | --- |
| 工程宿主 | `iosApp/LaserSketch.xcodeproj`、共享 `LaserSketch` scheme、静态 `LaserSketchUI.framework` | Xcode 模拟器及 iPhone arm64 未签名构建；模拟器实际启动 |
| 草图 | 墙、柱、门窗、选择与拖动、放大镜、分割/测距、连接/延伸、定位线、创建参数与属性、门型和翻转、撤销重做、尺寸创建及尺寸驱动、网格与绘图设置、标注图纸比例/纸面高度设置、动态比例尺、批注高度覆盖 | 共享核心在 JVM 和 iOS Native 执行；XCTest 覆盖参数校验、墙创建/撤销/重做、提交后像素刷新、尺寸创建与驱动实际墙边、保存重启恢复。未将代表性场景视为整份绘图规范的逐项触控验收 |
| 项目 | 列表、命名/重命名、删除确认、照片分区、本地原子保存、`.lsk` 导入独立副本及导出 | 存储及分区保护测试；Android 实际导出器的 DEFLATE 样本可由 iOS 读取，iOS STORED 导出可由 Android 实际导入器读取；XCTest 验证系统文件选择器导入 Android 样本、打开草图并重启恢复，以及系统导出面板 |
| 照片标注 | 系统 PHPicker、图片方向归一化、共享 AnnotationCanvas/Editor、尺寸/文字/角度/面积、选择移动、控制点、颜色/样式、数值单位、面积顶点增删、单次/连续放置、显式接收下一次测量、保存/分享及相册写入 | XCTest 覆盖系统选择照片、四类标注创建、删除、文字输入、真实相册写入成功和重启恢复；共享核心覆盖预览取消、拖动及顶点约束。相册权限的完整真机交互仍待验证 |
| 蓝牙测距 | CoreBluetooth 扫描、服务/特征发现、通知确认、带响应写入、超时/取消、会话隔离、手动断开与前台自动重连、共享 BoschLaserDevice、持久测量历史和 CSV | 通知旧会话丢弃及溢出回归；模拟器扫描不可用时显示真实错误；iPhone + Bosch GLM 的权限、测量和断连/重连尚待真机验收。连续测量沿用 Android 当前范围，不新增入口 |

iOS 功能代码已接入，仍不能将模拟器、纯逻辑测试或未签名构建称为蓝牙真机验收或生产发布验收。

标注等比缩放、图纸比例设置、批注高度覆盖与动态比例尺在 `shared`/`shared-ui` 实现并由两端共用；iOS 宿主已接入同一设置弹窗与批注属性面板。iOS 模拟器编译已通过，但本次未执行 iOS XCTest 界面测试，因此不声明 iOS 触控或视觉回归已完成。

## 打开与运行

- Android：根目录 `./gradlew :app:assembleDebug`，产物 `app/build/outputs/apk/debug/app-debug.apk`。
- iOS：用 Xcode 打开 `iosApp/LaserSketch.xcodeproj`，选择 `LaserSketch` scheme 和 iPhone 模拟器，按 Command-R。
- iPhone：在 Xcode 的 Signing & Capabilities 选择自己的 Team，再选择已配对且开启开发者模式的 iPhone。仓库不保存个人 Team、证书或描述文件。
- Kotlin / Compose 在 Android Studio 编辑；Swift 宿主、签名及原生调试在 Xcode 编辑。

需要 macOS、Xcode、已安装的 iOS 模拟器运行时、Android SDK、Python 3 和 JDK 17+。Xcode 构建阶段调用 `iosApp/build-shared.sh`：优先使用 JAVA_HOME，其次系统 JDK，再尝试标准路径下 Android Studio 的 JBR。非标准安装可在 scheme 中设置 JAVA_HOME。首次编译需要下载 Kotlin/Native / LLVM。

支持 iPhone arm64 与 Apple Silicon 模拟器 arm64，最低部署 iOS 16；本机 UI 验证运行在 iOS 27.2。没有配置 Intel 模拟器 target。Xcode 直接集成依据 [Kotlin 官方文档](https://kotlinlang.org/docs/multiplatform/multiplatform-direct-integration.html)。

## 平台与资源边界

- `shared/commonMain` 保持无 Android、Foundation、Java、Compose 依赖。
- `shared-ui/commonMain` 提供共享组件、资源和绘制；`shared-ui/iosMain` 提供 UIKit 入口、Compose 指针适配、文件/照片/字体/导出和 CoreBluetooth。
- `IosProjectRepository` 接入同一个共享 `ProjectService`。草图保存自动过滤失效绑定，照片保存不覆盖草图、其他照片、测量与资产。已接受保存使用应用 scope，并在退后台时申请有限后台完成时间；保存失败保留页面和正式编辑文档。
- 草图和照片持久化前先取消未提交手势；绘制观察显式刷新状态，不能靠视口变化偶然刷新。字体和图片通过宿主适配进入同一场景，图片导出排除选择和预览。
- 图标唯一源位于 `shared-ui/src/commonMain/composeResources/drawable`。Android 原生宿主的 `R.drawable` 通过 app 的资源源目录继续读取这些文件，iOS 通过 Compose Resources 读取。共享矢量使用具体颜色值，不允许 `@android:color` 引用；边界检查覆盖该规则。
- Android 文案继续使用 strings.xml；iOS 使用 `iosApp/LaserSketch/{en,zh-Hans,zh-Hant,ja,ko}.lproj/Localizable.strings`，权限说明使用各语言的 InfoPlist.strings，色样使用 Palette.plist。主题使用 MaterialTheme。
- 两端单位转换共用十进制移位逻辑，保留物理量，避免把二进制浮点尾数显示为 `12.575000000000001`。

## 数据与系统操作

- 兼容第一阶段 iOS 私有 JSON：Application Support/LaserSketch/projects 下的四份语义 JSON 包装文件继续读取，不清空旧数据。
- 照片保存在项目 ID 对应的私有资产目录。新资产使用独立 ID；导入前校验容器、CRC、路径、条目数量、大小、元数据及资产集合，之后写入新项目 ID，不覆盖已有项目。失败不发布半个项目。
- `.lsk` 为标准 ZIP32，iOS 导出 STORED、读取 STORED/DEFLATE 和数据描述符，使用共享 ProjectSerializer；不把 ZIP 中的路径直接提取到文件系统。压缩包输入最多 256 MiB，条目最多 4096，单资产 128 MiB、元数据 32 MiB、解压总量 256 MiB；不支持加密、多磁盘或 ZIP64 容器。
- PHPicker 仅提供用户选择的图片，不申请读取整个照片库的权限。选择图片按方向归一化、最长边限制为 4096 像素；缩略图使用 512 像素上限。无法处理或过大的图片明确报错。内部标注坐标保持归一化 Double。
- 保存相册仅申请添加照片权限；分享使用系统 UIActivityViewController 和临时文件 URL，完成后清理临时文件。Documents/Exports 可由系统“文件”访问，私有工程与原照片继续保存在 Application Support。
- 测量历史使用独立原子文件和应用 scope，按记录 ID 更新；时间戳相同仍保留不同记录。CSV 使用共享七列协议及其指定的小数位数。测量不会自动修改草图，照片尺寸仅显式等待一次新测量时自动填入。
- CoreBluetooth 对象和回调位于主队列；连接操作串行。新连接使用新 central，队列中的通知带原始会话 ID，旧通知不可冒充新连接。通知拥塞失败断开，写入仅在原生确认后成功，实际退后台时取消扫描/连接，前台恢复已选择设备；权限弹窗造成的暂时失焦不取消蓝牙授权后的扫描。
- 不改变 Android 的包名、SQLite、工程布局、FileProvider 或 release 签名设置。iOS 未配置 App Store 发布。

## 统一验证入口

```sh
./scripts/check-mobile.sh
# 包含真实 iOS 界面测试和已连接 Android 的仪器测试：
ANDROID_SERIAL=emulator-5554 LASERSKETCH_UI_TESTS=1 LASERSKETCH_ANDROID_DEVICE_TESTS=1 ./scripts/check-mobile.sh
```

`check-mobile.sh` 执行两个边界检查、JVM 与 iOS Native 测试、Android APK、iOS 模拟器及未签名 iPhone 构建。Android 仪器测试需要已启动的专用 Android 12+ 模拟器，并通过 `ANDROID_SERIAL` 明确选择；禁止使用保存日常项目的手机。

```sh
# 创建一次性模拟器并注入合成照片和 Android 工程样本，测试后删除该模拟器：
./scripts/test-ios.sh
# 失败调查时可保留脚本自己创建的模拟器：
LASERSKETCH_KEEP_TEST_SIMULATOR=1 ./scripts/test-ios.sh
```

XCTest 仅使用 Debug 下的随机测试存储及偏好域，不依赖真实项目和测量。照片及文件导入测试还要求脚本设置的 LASERSKETCH_TEST_PHOTO_READY 标记；直接在普通模拟器中按 Command-U 时跳过这两项，避免误选用户已有内容。脚本只在自己创建的一次性模拟器中授予添加照片权限，并在系统“文件”的本地目录放入合成 Android 工程样本；相册权限弹窗组合仍留待真机。可用 `-only-testing:LaserSketchUITests/LaserSketchUITests/方法名` 选择测试，并用 `-resultBundlePath /tmp/自定义名字.xcresult` 保留截图和报告。脚本不更改已有模拟器的照片库。界面测试处理首次键盘引导，并等待键盘退出及异步重绘，保留几何与恢复结果断言。

单独运行命令：

```sh
./gradlew :shared:checkSharedBoundaries :shared-ui:checkSharedUiBoundaries \
  :shared:jvmTest :shared-ui:jvmTest :app:testDebugUnitTest :app:assembleDebug \
  :shared:iosSimulatorArm64Test :shared-ui:iosSimulatorArm64Test
xcodebuild -project iosApp/LaserSketch.xcodeproj -scheme LaserSketch -configuration Debug \
  -sdk iphonesimulator -destination 'generic/platform=iOS Simulator' \
  -derivedDataPath /tmp/laser-sketch-ios-build CODE_SIGNING_ALLOWED=NO build
xcodebuild -project iosApp/LaserSketch.xcodeproj -scheme LaserSketch -configuration Debug \
  -sdk iphoneos -destination 'generic/platform=iOS' \
  -derivedDataPath /tmp/laser-sketch-ios-device-build CODE_SIGNING_ALLOWED=NO build
./gradlew :app:connectedDebugAndroidTest
```

## 2026-11-07 验证记录

- 最终执行 `./scripts/check-mobile.sh`：两个分层检查、Android APK、iOS 模拟器及 iPhone arm64 未签名构建均通过。
- JVM：296 项共享核心、49 项共享 UI、56 项 Android 单元测试，共 401 项通过；iOS Native：296 项共享核心、64 项共享 UI 与平台测试，共 360 项通过（0 失败/错误/跳过）。新增覆盖 ZIP、真实 Foundation URL 读取、原子存储、工程分区与绑定、测量持久化与数字格式、通知会话及溢出。
- Xcode 的 8 项界面测试全部通过（0 失败/跳过），覆盖墙体重绘和保存恢复、参数草稿、尺寸驱动实际墙边、四类照片标注、实际相册写入、系统文件选择器导入 Android 工程并重启恢复、系统分享、测量入口和模拟器蓝牙不可用。
- Android 全量 217 项仪器测试已通过。旧测试按当前行为规范补齐显式等待测量、单位换算、延迟删除、分页与设置草稿的断言；柱拖动夹具明确避开墙端点命中区域，保留原移动/取消断言。
- 按用户当前确认，本阶段完成代码和模拟器验证。后续真机验收尚包括：真实 iPhone 上的相册权限组合、完整绘图/手势逐项验收、与 Bosch GLM 的权限授予/拒绝、测量及重连；当前仅有模拟器，未声称这些检查已通过。

语言资源与首页切换行为见 [国际化说明](internationalization.md)。


板工具增量：Android 与 iOS 共用两点长方形、逐点闭合多边形、白色/网格/木地板填充、选择移动、删除、差量撤销及工程保存。该增量不代表其他 iOS 功能已完整对齐。

板工具补充：两端采用三形状与三材料图形分段单选开关，新增圆心/圆周两点创建圆板；选择板后可拖角点、顶点或圆周控制点编辑轮廓，支持形状转换。木地板统一使用白底灰色板缝。

多边形板增量：两端支持选中后的边中点加点（可连续拖动定位），以及顶点选择和删除；共享校验、预览事务、差量撤销与现有工程序列化复用。

板工具：两端 OK 可提交尚未手动闭合的有效多边形，右侧独立顶点删除按钮只随顶点选择显示。共享板顶点吸附覆盖放置、角点编辑与新增顶点拖动。

楼梯工具增量：两端在板后接入直梯、U 形两跑梯、上下行、镜像、尺寸和角度编辑、选择平移、删除、差量撤销及保存导出。高于当前楼层 1.2 m 的构件线为虚线。此增量不代表 iOS 其他功能已完成完整对齐；真机与触控验收以本次实际运行记录为准。


### 2026-11-11 楼梯增量验证

使用 Android Studio 内置 JDK（`JAVA_HOME=/Applications/Android Studio.app/Contents/jbr/Contents/Home`）。执行的检查命令：

```sh
python3 scripts/check-localizations.py
./gradlew :shared:jvmTest :shared:checkSharedBoundaries :shared-ui:checkSharedUiBoundaries :shared-ui:jvmTest :app:testDebugUnitTest :app:assembleDebug :app:assembleDebugAndroidTest :shared-ui:compileKotlinIosSimulatorArm64 :shared:iosSimulatorArm64Test --console=plain
./gradlew :shared:iosSimulatorArm64Test --tests '*StairToolTest*' --console=plain
./gradlew :shared:iosSimulatorArm64Test :shared-ui:jvmTest :app:testDebugUnitTest :app:assembleDebug :shared-ui:checkSharedUiBoundaries :shared:checkSharedBoundaries --console=plain
xcodebuild -project iosApp/LaserSketch.xcodeproj -scheme LaserSketch -configuration Debug -sdk iphonesimulator -destination 'generic/platform=iOS Simulator' -derivedDataPath /tmp/laser-sketch-ios-build CODE_SIGNING_ALLOWED=NO build
git diff --check
```

- JVM 共享核心 356 项、共享 UI 60 项、Android 单元测试 59 项通过，两个分层检查、Android Debug APK 与仪器测试 APK 编译通过，五语言资源校验及 diff 检查通过。
- 首次 iOS 共享测试进程出现 Bus error；单独重跑楼梯测试及随后完整 356 项共享核心测试均通过，零失败、零跳过。
- 最终 iOS Simulator 宿主 Xcode 未签名构建通过。
- 新增 Android 楼梯仪器测试已编译，未执行：本机无 Android 模拟器组件，仅有日常真机，依仓库规则不在该真机运行仪器测试。iOS 界面手势测试和楼梯真机视觉验收也未执行。


### 2026-11-12 直梯端点编辑

- 选中直梯显示入口与出口边中心控制点；拖动任一端固定另一端，长度与角度联动，保留按下偏移、网格吸附、放大镜、有效预览和取消恢复；一次拖动一次撤销。两跑梯沿用现有行为。
- 使用 Android Studio JDK 执行下列命令通过；新增共享测试覆盖端点固定、参数保留、取消、网格吸附、无效尺寸和撤销重做，Android 宿主触控回归已编译。

```sh
./gradlew :shared:jvmTest :shared-ui:jvmTest :shared:checkSharedBoundaries :shared-ui:checkSharedUiBoundaries :app:testDebugUnitTest :app:assembleDebug :app:assembleDebugAndroidTest :shared:iosSimulatorArm64Test :shared-ui:compileKotlinIosSimulatorArm64 --console=plain
git diff --check
```

- Android 仪器测试未运行：本机缺少模拟器组件，依仓库规则不在日常真机上运行。iOS 界面手势测试未运行；本次验证包含共享 iOS 测试与 UI Kotlin 编译。


### 2026-11-13 直梯斜断符号

上行直梯跨越 1.2 m 时增加双斜断线与留白带，屏幕、预览、放大镜及 PNG/DXF 共用几何。新增回归覆盖斜线、踏步裁剪、旋转镜像、不跨剖切面及端点附近的边界尺寸。

使用 Android Studio JDK 执行并通过：

```sh
./gradlew :shared:jvmTest :shared-ui:jvmTest :shared:checkSharedBoundaries :shared-ui:checkSharedUiBoundaries :app:testDebugUnitTest :app:assembleDebug :shared-ui:compileKotlinIosSimulatorArm64 --console=plain
git diff --check
```

未执行本次手机视觉或触控仪器验收；Android 环境无专用模拟器，未在日常真机运行仪器测试。本次 iOS 验证范围为 Kotlin UI 编译。


### 2026-11-13 斜断线两侧线型修正

直梯以斜断线作为统一线型分界：低侧踏步和轮廓全部实线，高侧全部虚线。新增回归测试先复现旧实现错误，再验证跨分界踏步、旋转及镜像后的所有线段两侧线型一致。

使用 Android Studio JDK 执行并通过：

```sh
./gradlew :shared:jvmTest :shared-ui:jvmTest :shared:checkSharedBoundaries :shared-ui:checkSharedUiBoundaries :app:testDebugUnitTest :app:assembleDebug :shared:iosSimulatorArm64Test :shared-ui:compileKotlinIosSimulatorArm64 --console=plain
git diff --check
```

手机视觉及触控仪器验收未运行；本机无 Android 专用模拟器，未在日常真机执行仪器测试。

- 平面淡阴影：双端共用 1200 mm 剖切投影、墙/门窗高度与开关、光源方向/仰角设置；iOS 本机保存光源偏好，PNG 沿用当前光源，工程交换保留构件高度。此项不代表其他 iOS 预览功能已完整对齐。


### 2026-11-14 双跑楼梯斜断线

双跑上行楼梯在跨越 1.2 m 的梯段显示双斜断线与留白，另一跑及平台保留各自高度线型；剖切面落在平台时，将符号放在第一跑临近平台的内侧。回归覆盖第一/第二跑、平台等高、零梯井间隙、镜像与旋转，屏幕和导出共用几何。

使用 Android Studio JDK 执行并通过：

```sh
./gradlew :shared:jvmTest :shared-ui:jvmTest :shared:checkSharedBoundaries :shared-ui:checkSharedUiBoundaries :app:testDebugUnitTest :app:assembleDebug :shared:iosSimulatorArm64Test :shared-ui:compileKotlinIosSimulatorArm64 --console=plain
git diff --check
```

本次未进行手机视觉和触控仪器验收；Android 无专用模拟器，未在日常真机运行仪器测试。

- 绘图设置支持修改剖切高度（默认 1200 mm），本机保存；阴影、楼梯虚实线与断线、PNG 和 DXF 使用当前剖切高度。


### 2026-11-17 双跑断线中点定位

根据用户确认，双斜断线的整体中点固定在剖切高度（默认 1200 mm）对应的实际位置，去掉平台处向梯段内部的偏移；恰好位于平台连接处时保持中点不变，斜线跨度按平台深度约束。新增回归先复现旧平台偏移，再验证不同剖切高度、第一/第二跑、平台、旋转和镜像下的世界坐标中点。

使用 Android Studio JDK 执行并通过：

```sh
./gradlew :shared:jvmTest :shared-ui:jvmTest :shared:checkSharedBoundaries :shared-ui:checkSharedUiBoundaries :app:testDebugUnitTest :app:assembleDebug :shared:iosSimulatorArm64Test :shared-ui:compileKotlinIosSimulatorArm64 --console=plain
git diff --check
```

本次未进行手机视觉或触控仪器验收；未在日常真机运行仪器测试。


### 2026-11-17 装饰工具

- 两端在楼梯后增加装饰工具，第二栏提供草丛、树木、沙发、床、餐桌和椅子矢量缩略图。支持抬手放置、选中平移、旋转手柄、90° 快捷旋转、局部左右/上下镜像及尺寸角度输入，预览取消和有效操作一次撤销。
- 共享几何覆盖屏幕、放大镜、缩略图与 PNG/DXF；Android 本地保存和共享交换格式均增加可选 decorations 字段，旧工程按空集合读取。装饰不参与墙体宿主、尺寸驱动或阴影投影。
- 使用实际共享 DrawScope 生成六种装饰预览并目视检查；新增像素测试验证所有符号可见，以及沙发镜像和旋转后的绘制变化。临时预览生成代码未保留在仓库。
- 使用 Android Studio 内置 JDK 执行并通过以下验证：

```sh
./gradlew :shared:jvmTest :shared-ui:jvmTest :shared:checkSharedBoundaries :shared-ui:checkSharedUiBoundaries :app:testDebugUnitTest :app:assembleDebug :shared:iosSimulatorArm64Test :shared-ui:compileKotlinIosSimulatorArm64 --console=plain
./gradlew :shared-ui:jvmTest :app:assembleDebugAndroidTest --console=plain
xcodebuild -project iosApp/LaserSketch.xcodeproj -scheme LaserSketch -configuration Debug -sdk iphonesimulator -destination 'generic/platform=iOS Simulator' -derivedDataPath /tmp/laser-sketch-ios-build CODE_SIGNING_ALLOWED=NO build
python3 scripts/check-localizations.py
git diff --check
```

- JVM：共享核心 377 项、共享 UI 68 项、Android 单元测试 61 项通过；iOS 共享核心 377 项通过。Android 应用和仪器测试包、iOS Simulator 宿主构建通过，两项分层检查及五语言资源校验通过。
- 新增 Android 仪器回归覆盖放置、镜像旋转、保存恢复、删除与撤销，已编译但未执行；本机缺少 Android 模拟器组件，未在日常真机运行仪器测试。iOS 界面手势和手机视觉验收未执行，此增量不表示其他 iOS 功能已完整对齐。


### 2026-11-17 装饰图形精细化

- 根据 Pinterest 可检索的平面配景参考重新绘制六种参数化矢量符号：不规则双层树冠/分枝、曲线叶簇、圆角软包沙发、双枕与床品折线、圆角木纹餐桌及弧背扶手椅。轮廓和内部细节分层绘制；规范化曲线模板只计算一次并缓存，旋转、镜像、尺寸和数据格式沿用现有模型。
- 风格参考：[植物平面符号](https://www.pinterest.com/pin/575405289872311070/)、[沙发平面符号](https://www.pinterest.com/pin/sofa-symbols-for-floor-plan--47780446036014150/)、[家具平面集合](https://www.pinterest.com/pin/835769643374507794/)。参考来自 Pinterest 公开检索/可访问页面，部分原图访问返回 403；仓库内使用新绘制的几何，不内置远程图片。
- 已以实际共享 DrawScope 生成六种装饰预览并目视检查。新增测试覆盖模板可重复性、边界、主次线层次；保留旋转/镜像、持久化、命中和导出断言。

使用 Android Studio JDK 执行并通过：

```sh
./gradlew :shared:jvmTest :shared-ui:jvmTest :shared:checkSharedBoundaries :shared-ui:checkSharedUiBoundaries :app:testDebugUnitTest :app:assembleDebug :shared:iosSimulatorArm64Test :shared-ui:compileKotlinIosSimulatorArm64 --console=plain
git diff --check
```

JVM 共享核心 378 项、共享 UI 69 项、Android 单元测试 61 项及 iOS 共享核心 378 项通过。手机视觉与触控仪器验收未执行。

最终 iOS Simulator 宿主构建也通过：

```sh
xcodebuild -project iosApp/LaserSketch.xcodeproj -scheme LaserSketch -configuration Debug -sdk iphonesimulator -destination 'generic/platform=iOS Simulator' -derivedDataPath /tmp/laser-sketch-ios-build CODE_SIGNING_ALLOWED=NO build
```


### 2026-11-17 装饰库扩充至 20 种

新增灌木、棕榈、盆栽、多肉、绿篱，以及转角沙发、双人沙发、躺椅、长凳、圆桌、茶几、书桌、四人餐桌组合、衣柜，共新增 14 种。两端第二栏增加植物、座椅、桌几、卧室分类筛选，所有新图形延续共享矢量与缓存、旋转镜像、尺寸编辑、撤销和保存导出。原有类型标识及工程字段不变。

现有参数化测试已遍历全部 20 种类型，验证模板边界、线型、放置/撤销、镜像、保存恢复、导出和像素可见性；实际渲染整套 20 种配景并目视检查。临时预览生成文件未保留在仓库。

使用 Android Studio JDK 执行并通过：

```sh
./gradlew :shared:jvmTest :shared-ui:jvmTest :shared:checkSharedBoundaries :shared-ui:checkSharedUiBoundaries :app:testDebugUnitTest :app:assembleDebug :shared:iosSimulatorArm64Test :shared-ui:compileKotlinIosSimulatorArm64 --console=plain
./gradlew :shared-ui:jvmTest --console=plain
xcodebuild -project iosApp/LaserSketch.xcodeproj -scheme LaserSketch -configuration Debug -sdk iphonesimulator -destination 'generic/platform=iOS Simulator' -derivedDataPath /tmp/laser-sketch-ios-build CODE_SIGNING_ALLOWED=NO build
python3 scripts/check-localizations.py
git diff --check
```

手机视觉与触控仪器验收未执行；本次不在日常真机运行仪器测试。

### 2026-11-18 暂停放置装饰

Android 和 iOS 已移除植物和家具的放置入口与类型选择。已有装饰仍可查看、编辑、删除和导出，草图格式沿用原有字段。

Android 和 iOS 的选择工具第二排最左侧提供共享 CAD 方向框选，支持候选高亮、累加选择和可一次撤销的批量删除。具体交互见 [绘图行为规范](DRAWING_BEHAVIOR_SPEC.md#13-网格视图和撤销)。

### 2026-12-16 地板合并进板工具

Android 与 iOS 在“板”工具第二排类型开关新增第四项“地板”：轻触墙体围合的房间内部即可按当前材质（白色/网格/木地板）铺满房间内面，不依赖房间标签；再次点击替换材质，支持选中后修改材料、删除、撤销重做、工程保存。墙体修改使该房间轮廓变化、合并或打开时地板随编辑移除（可整体撤销），不会自动铺到其他围合区域或重新围合时自动恢复。两端共用共享 `Floor` 模型、`FloorTool`、`RoomPlan.floorRegions`、序列化字段 `floors` 与绘制纹路；地板模式作为 `PlacementSettings.boardFloor` 由板工具统一调度，不新增顶层工具入口。此增量不代表 iOS 其他功能已完整对齐。

二维天棚投影 P0 增量：Android 与 iOS 共用 `SketchLine`（含可选高度属性）、独立天棚投影工具（天棚图标、固定细虚线、无平面/线型切换、无第二排菜单与长度设置）、高度属性面板、始终显示的天棚几何、独立天棚淡阴影开关与场景绘制；工程交换使用可选 `lines` 字段。天棚不显示高度标注，高度仅在选中天棚的属性面板中设置。iOS 模拟器 Debug 构建与 Native 测试通过，尚未执行 iOS XCTest 界面测试及真机触控验收。

### 2026-12-18 天棚轮廓形状与多边形顶点编辑

天棚投影工具与板工具一致新增第二排形状开关（长方形 / 多边形 / 圆形）及选中属性面板的形状转换，复用共享 `LineShape`、`CeilingShapeTools` 与 `BoardSwitch`；放置支持长方形对角两点、圆形圆心加圆周点、多边形逐点闭合，圆形以 64 点采样保存并按真实圆绘制/命中/测长。闭合多边形支持边中点“＋”插入并直接拖动、选中顶点后用右侧按钮删除（至少保留 3 个顶点并拒绝自交/退化）。两端共用 `SketchPreview.Line.shape`、`UpdateLineShapeCommand`、线条控制点/边中点手势与绘制；缺失 `shape` 的旧工程按几何推断，格式版本仍为 1。前一条“无第二排菜单”描述由本条取代；其余高度属性、固定虚线、始终显示与淡阴影开关语义保持不变。iOS 模拟器 Kotlin 编译通过，尚未执行 XCTest 界面测试及真机触控验收。

### 2026-12-19 选择工具框选移到第二排最左侧

Android 与 iOS 的选择模式第二排把“框选”开关移到最左侧，位于连接、延伸之前；分割、测量仍排在连接、延伸之后。共享 `SketchEditTools` 新增 `leadingTools` 槽位承载左侧固定入口，未改变框选交互、工程格式或其他工具的第二排布局。验证：`:shared-ui:jvmTest`、`:shared-ui:compileKotlinIosSimulatorArm64`、`:app:testDebugUnitTest`、`:app:assembleDebug`、`:app:compileDebugAndroidTestKotlin` 通过，隔离模拟器 `testBoxSelectionDirectionAndUndo` 通过；Android 仪器测试未运行（仅连接日常真机，无可用隔离模拟器）。

### 2026-12-19 两墙垂直工具

Android 与 iOS 选择模式第二排新增“垂直”开关（位于延伸与分割之间），依次点选基准墙与可动墙后将可动墙绕两墙控制线交点旋转到 90°，保留基准墙与门窗约束，支持预览、原子失败、一次撤销/重做及自动保存（共享 `PerpendicularWallCommand`、`WallEditOperation.PERPENDICULAR`、`WallAngleRotation` 与 `SketchEditTools` 可选垂直入口）。平行墙、同一墙、相连墙反转或门窗冲突失败且不写历史；已垂直成功且不新增历史。iOS 错误提示沿用通用失败提示，引导文案为独立本地化字符串。验证：`:shared:jvmTest`、`:shared-ui:jvmTest`、`:app:testDebugUnitTest`、`:app:assembleDebug`、`:app:compileDebugAndroidTestKotlin`、`:shared-ui:compileKotlinIosSimulatorArm64` 及本地化键检查通过；未运行 Android 仪器测试与 iOS XCTest 真机验收。

### 2026-12-19 草图 GUI P1 双端迁移

- Android 与 iOS 共用 `SketchTopCommandBar`、`SketchMainToolbar`、`SketchContextControls` 和 `SketchToolMapping.kt`：顶部 48 dp 命令栏（返回、模式名菜单、撤销/重做、吸附、更多）、底部六格固定主工具栏（选择、墙、门、窗、尺寸、工具）、按内容构建的 48 dp 上下文/参数行；工具面板包含建筑构件（方柱/圆柱/板/楼梯）、空间（房间/地面）、投影（天棚投影）、标注（文字批注/角度）。旧的第二排、右上悬浮动作和底栏常驻吸附开关已从生产宿主移除，既有装饰仅保留选择后编辑/保存/导出。
- 选择对象只显示快捷行，主动点“属性”打开详情并替换快捷行；墙快捷行提供厚度/定位线/拉直/删除/属性，详情含高度和填充；门快捷行提供宽度/门型/两个独立翻转/属性/对象菜单，翻转按 `flipHinge` 与 `flip` 的实际结果执行并分别可撤销/重做；窗只显示有效操作；楼梯保留拉直；柱、板、地面、天棚、文字与既有装饰属性可达；多边形顶点删除与整件删除继续分流并保留菜单身份校验。
- 顶部吸附菜单分别控制网格吸附与墙端点共同移动，打开菜单不改写偏好。Android `SketchView` 新增共享 `redo()`/`canUndo()`/`canRedo()`，iOS 复用现有回调；顶部模式对应真实 `EditorState`（框选、墙编辑、地面、角度等）；草稿预览存在时禁止重做；返回先关闭详细面板，再保存/退出且不重复保存。iOS 草图根主题与共享组件统一使用浅色面板、`#007A5C` 主色和浅绿选中态。
- 验证：`python3 scripts/check-localizations.py`（524 个 Android 键、五语言覆盖）；`:shared:checkSharedBoundaries`、`:shared-ui:checkSharedUiBoundaries`；`:shared:jvmTest`、`:shared-ui:jvmTest`（含新增工具映射测试）、`:app:testDebugUnitTest`；`:app:assembleDebug`、`:app:assembleDebugAndroidTest`；`:shared-ui:compileKotlinIosSimulatorArm64`；`./scripts/check-mobile.sh`（含 Android APK、iOS 模拟器与未签名 iPhone arm64 构建及两端 Native 测试）。隔离模拟器实际执行并通过：`testToolbarOmitsDecorationPlacement`、`testBoxSelectionDirectionAndUndo`、`testCreationAndDrawingSettingsValidateDrafts`、`testDimensionDrivesWallUsingSharedCanvas`、`testReturnStairDragCommitsOneUndoablePlacement`、`testRoomLabelCalculatesQuantitiesAndSurvivesReopening`、`testSketchPngExportOpensShareSheet`、`testSketchDxfExportOpensShareSheet`；未运行完整 iOS UI 套件。Android 仪器测试未在日常真机和未经 `ANDROID_SERIAL` 选择的设备上运行（本机 `adb devices` 仅列出日常真机，无专用模拟器）；320/360/430 dp 中英文 1/1.3/1.5 倍字号的人工布局测量未执行，未将目标高度写成实测值。

### 2026-12-19 草图 GUI P1 收尾

- 起点：`1577b6945c5f893331cd2be1d55b15130e90912c`（审核基线；未改动 `.lsk` 格式、正式命令语义、照片标注、导出单位/颜色/图层、权限、蓝牙或签名）。
- F01：`SketchContextCallbacks.onObjectMenuDelete` 传递菜单打开时捕获的稳定工程/对象/顶点身份；对象菜单状态提升到共享行根节点，整行溢出菜单与行内对象菜单都走同一路径。两端在分发前用实时 `EditorState`/文档重新计算身份与可整件删除规则，不一致只关闭菜单；Android/iOS 均不再以实时选择重新构造身份。覆盖顶点删整件、门窗对象菜单及溢出菜单。
- F02：iOS `updatePlacement` 先验证后应用，仅在需要清稿的几何变更时取消指针；板材质变更使用 `cancelDraft = false`，保留多边形草稿点、正式文档和历史；真实切形状仍清稿，校验失败不丢点。
- F03：`SketchEditor` 新增只读 `canUndoPlacement`、`hasActiveEditTransaction`、`canRedoPlacement`，与 `undoPlacement` 的真实回退一致；`EditorState.wallChainStarts` 让墙链节点参与判定。重做在放置草稿、活动编辑事务和拖动中禁用；两端按钮与执行回调均读取实时判定，且 `SketchEditor.redo()` 在活动事务/拖动时直接拒绝，不打断墙拖动预览。保留“不把项目历史塞进绘墙/测距撤销”的语义。
- F04：共享新增 `QUICK_ROOM` 快捷行（名称、单位、删除、属性）；名称/单位进入独立校验编辑器，非法值不落盘，合法值一次命令；详情由“属性”主动打开，首次返回只关闭详情并保留房间选择/快捷行；未命名房间创建对话框保持原样。Android/iOS 均不再因选中已有标签房间而强制挂载完整表单。
- F05：板/天棚形状的选中位由两端实际 `boardShape`/`ceilingShape` 绑定（模型与控件同源）；开放天棚折线不显示任何闭合形状为已选，详情隐藏闭合形状开关；圆柱创建/选择显示直径、单一输入与毫米单位，方柱保留宽/深。未新增枚举或写入命令。
- F06：楼梯类型/方向/镜像/尺寸接入共享自适应溢出机制，完成按钮固定在可见端；尺寸校验提取为 `parseStairDimensions` 供详情与参数行共用，弹窗内容可滚动；新增 320/360/430 dp 楼梯点击区与溢出 Compose 仪器用例（本机未运行，见下）。
- F07：修正 iOS 墙撤销测试：undo 后明确断言 Redo 禁用，Finish 清稿后 Redo 启用并恢复墙，保留保存重开与截图断言；补充 iOS 门双翻转、撤销/重做、详情宽/门型与保存重开用例，以及 Android 对象菜单身份/溢出用例。
- F08：删除无生产调用的 `SketchToolbar.kt`、`EditorActions.kt`、`CreationPropertyTools.kt`、`DrawingWallTools.kt` 与旧 `SketchEditTools`/`SketchBottomControls`/`SelectionActions` API，移除 `SketchActivity.CreationTools`、旧 `SketchScreen` 布局参数/分支、旧布局尺寸资源；`SketchScreen` 仅保留单一生产布局，照片页、共享原子部件与既有构件属性/导出能力保持不变。旧布局/布局测试迁移到新入口。
- 验证：`python3 scripts/check-localizations.py`（525 Android keys、五语言覆盖与占位符）；`:shared:checkSharedBoundaries`、`:shared-ui:checkSharedUiBoundaries`；`:shared:jvmTest`（494 项）、`:shared-ui:jvmTest`（149 项）、`:app:testDebugUnitTest`（65 项，均由本机离线 Gradle 2.2.20/Android Studio JBR 执行）；`:app:assembleDebug`、`:app:assembleDebugAndroidTest`；`:shared-ui:compileKotlinIosSimulatorArm64`；`:shared:iosSimulatorArm64Test`（494 项）与 `:shared-ui:iosSimulatorArm64Test`（147 项）；`git diff --check`。隔离模拟器由 `./scripts/test-ios.sh` 实际执行并全部通过：`testWallPlacementUndoAndSavedProjectSurvivesRelaunch`、`testRoomLabelCalculatesQuantitiesAndSurvivesReopening`、`testDoorFlipsAreIndependentUndoableAndSurviveRelaunch`、`testReturnStairDragCommitsOneUndoablePlacement`。Android 仪器测试（含新增楼梯窄屏溢出用例与迁移后的 `SketchScreen` 布局用例）已编译但未运行：本机 `adb devices` 仅有日常真机 SM-A5460，无可用隔离模拟器或 AVD 系统镜像，未触碰该真机；320/360/430 dp × 中英文 × 1.0/1.3/1.5 字号真实宿主布局测量、TalkBack/VoiceOver、设备键盘/手势区和整条合成户型链路未验证；未将目标值写成实测值。

### 2026-12-19 GUI P2 双端迁移

- P2-01：共享 `DimensionLabelHitTest` 以旋转文字区域计算精确命中和可编辑数字短边 40 dp 的扩展补偿（4 dp 精确余量保持），扩展仅作未命中补偿，最近距离优先、同距按稳定绘制次序；扩展轻触进入输入，拖动超过阈值仍平移/导航。共享 `DimensionInputModel` / `DimensionInputPanel` 从图上数字打开紧凑底部输入面板并临时替代底部主工具栏（键盘出现时确认/取消/错误固定可见、内容可滚动，支持单次提交、同值不增历史、非法/几何失败保留错误、取消/点外部/目标失效不写入）。面板显示当前值、单位及实时解析的固定/移动对象与实际参考方向；同墙两端、正反选墙净距和角度范围按真实移动侧解析，角度隐藏全部距离入口。Android 与 iOS 均以稳定测量 ID 横排显示最近记录（最新在左、窄屏横滑），手动、最近和接收新值共用同一草稿。
- P2-02：共享 `MeasurementAcquisitionState` 在现有采集入口为事件分配会话内递增序号并在原保存成功后发布一次不可重放结果；Android `MeasurementServices` 暴露应用级就绪状态/会话/失败，MainActivity 在连接、断开、错误、重连与销毁时更新，iOS 由既有设备状态更新并使用 `LaserDevicePhase.READY`。共享 `DimensionMeasurementWait` 绑定工程、编辑会话、尺寸 ID 或临时参考对、实际移动侧与连接会话，按原始序号处理连续/乱序保存，排除等待前已排队值、重复 ID、旧会话和迟到事件；保存失败/非法值给出原因并保留草稿。草图等待只填输入草稿，显式应用才校验并改墙；照片标注继续沿用原有接收与历史快照语义。
- P2-03：`AnnotationScreen` 把原 52 dp 放置行与 22 dp 状态行合并为 `AnnotationContextBar` 常高区（默认 48 dp，按窗口宽度与字体缩放统一计算高度），放置模式显示单次/连续与优先状态，移动模式显示当前对象或手势说明，长文案可打开完整查看；切换工具/选择不改变照片矩形。手动矫正改为旋转/水平/垂直/镜头四项切换加一根滑杆，显示原值与单位，保留其它参数，过期异步预览结果不再覆盖新预览；四点模式保持独立。规范已同步移除旧 52/22 dp 和移动模式空行条款。
- P2-04：共享 `projectCatalogProjection` 以稳定 ID 去重并按更新时间倒序、ID 次序投影“全部/草图/照片”，混合工程只出现一次并显示两种内容标记与打开选择；Android 首页改为单次目录投影，iOS 保留详情、多照片和向已有工程追加照片。共享 `HomeScreen` 从上到下呈现精简设备状态（点击展开管理）、最新读数（未连接明确显示上次测量且禁用测量）、最新读数测量按钮、项目筛选卡片及单独测量历史入口与导入/语言入口；`ProjectScreen` 使用紧凑卡片、更多菜单和含项目 ID/更新时间/内容类型/照片 ID 的异步缩略图键。`MeasurementScreen` 改为惰性列表，单笔延迟删除状态提升到列表外按稳定 ID 计时并保持 5 秒撤销与清空保护。
- P2-05：`DrawingSettingsDialog` 统一为绘图、标注与比例、光影与显示三组可折叠标题与摘要，首次展开常用绘图组，各组草稿共享同一提交；应用时统一校验，错误组自动展开并聚焦首个错误，取消或失败不应用任何组；关闭标注停用自动尺寸但保留偏好，关闭阴影仍可改剖切高度。工程内比例/纸面样式与本机偏好保存位置不变。
- P2-06：新增共享 `UiTokens` / `appLightColorScheme()`，统一主色 `#007A5C`、选中浅底 `#DFF2EB`、危险操作 `#BE3737` 与浅色面板/中性色；Android 资源映射相同值，屏幕草图画布使用近白底，导出颜色与项目图元设置未被改写。更新绘图、照片、测量、BLE 与双端说明。iOS 与 Android 的平台图片/文件/字体、测量单位转换、蓝牙实现与权限仍保持各自平台适配，不声明完整功能对齐。
- 验证：`python3 scripts/check-localizations.py`（572 个 Android 键、五语言覆盖与占位符）；`:shared:checkSharedBoundaries`、`:shared-ui:checkSharedUiBoundaries`；`:shared:jvmTest`（新增测量采集、乱序等待与扩展命中测试）、`:shared-ui:jvmTest`（新增尺寸输入/等待/目录投影/常高区测试）、`:app:testDebugUnitTest`；`:app:assembleDebug`、`:app:assembleDebugAndroidTest`；`./scripts/check-mobile.sh` 通过（含 `:shared:iosSimulatorArm64Test`、`:shared-ui:iosSimulatorArm64Test` 及 iOS Simulator / 未签名 iPhone arm64 构建）；隔离模拟器实际执行并通过 6 项定向回归：`testHomeLanguageSwitchAndPersistence`、`testMeasurementAndDevicePanelsAreReachableWithoutRequestingBluetooth`、`testSimulatorBluetoothScanReportsUnavailable`、`testDimensionDrivesWallUsingSharedCanvas`、`testCreationAndDrawingSettingsValidateDrafts`、`testSystemPhotoPickerAndAnnotationFlow`（首次因状态文本被可点击语义暴露为按钮导致断言未找到，改为独立详情入口后重跑通过）。未运行完整 iOS UI 套件、Android 仪器测试、320/360/430 dp 人工视觉测量和真实 GLM 蓝牙硬件验收；不将合成测试或模拟器结果表述为真机 BLE 通过。

### 2026-12-19 GUI P2 收尾修复

- LS2-01：iOS 草图尺寸面板对永久和临时尺寸统一提交 `DriveWallFaceDistanceCommand` 的定向引用，永久尺寸仍按原 ID 和原存储引用次序恢复，不再按存储 ID 重新读旧顺序导致反向选墙移动错墙；共享 JVM 回归同时证明按保存 ID 会移动存储第二侧（左墙 x=400、右墙 x=3000），定向命令移动当前选中侧（左墙 x=0、右墙 x=2600），撤销恢复原文档、重做与标注表不变。
- LS2-02：共享等待归约器改用距离输入有效范围 1～1000000 mm，0、0.5、超上限、NaN 与保存失败不覆盖合法草稿并允许后续合法读数或手动输入继续。Android/iOS 都通过共享有界 `MeasurementSaveQueue` 在到达边界、可能挂起上一笔保存前预留序号；iOS 原有单一 `device.events` 订阅只把记录交给串行写者，乱序/连续/旧会话/重复 ID/取消/后台/断连重连已有回归；结果流缓冲压力通过 `overflowCount` 显式终止等待并提示重试，不盲取下一条或永久卡缺号。共享 JVM 用真实 `BoschLaserDevice`/协议帧与挂起保存测得点击时已解析两笔序号为 1、2，点击后新读数序号 3 且仅该值成为等待后首个结果，写入仍按 m1→m2→m3 各一次。
- LS2-03：`DimensionInputState` 分离精确业务值与显示文本，未编辑草稿、最近记录、实时接收值保留原始 Double，只有真实手动改字解析输入；回归覆盖 1234.56 直接确认、最近同值、手输、角度非整数和非法值隔离。iOS 设置以 `editableNumberText` 显示并可精确回读网格/倍率，宿主只更新明确改变的字段，未调整的光源参数保留初始精确值；新增 `IosSettingsPrecisionTest` 验证只改显示/无关项不重写 250.25 网格和 3.25 倍率。
- LS2-04：iOS `renderAnnotatedPhotoExport` 先绘制完整解码源图到独立输出位图，再绘制确认标注（`showControls = false`、`showPreviews = false`）；新增 `IosAnnotationExportTest` 对合成四色源图断言输出尺寸、四角色块透明/像素与源一致且中央确认尺寸线可见。
- LS2-05：iOS 首页工程打开路由改用共享 `projectOpenRoute` 目的地投影；照片筛选仅打开该稳定项目/照片资产 ID 列表（单照直达，多照仅弹出照片选择，不出现草图入口），全部保持原详情及追加照片，草图筛选直达。`ProjectCatalogTest` 覆盖空工程、纯草图、纯单照、纯双照、混合双照在三筛选下的路由。
- LS2-06 验证：`python3 scripts/check-localizations.py` 通过（573 个 Android 键、五语言占位符与 iOS 登记）；`:shared:checkSharedBoundaries`、`:shared-ui:checkSharedUiBoundaries`、`:shared:jvmTest`、`:shared-ui:jvmTest`、`:app:testDebugUnitTest`、`:app:assembleDebug`、`:app:assembleDebugAndroidTest`、`:shared:iosSimulatorArm64Test`、`:shared-ui:iosSimulatorArm64Test` 通过；`./scripts/check-mobile.sh` 通过（含 Android APK、iOS 模拟器与未签名 iPhone arm64 构建）。隔离 iOS 模拟器实际通过 6 项定向 UI 回归：`testHomeLanguageSwitchAndPersistence`、`testMeasurementAndDevicePanelsAreReachableWithoutRequestingBluetooth`、`testDimensionDrivesWallUsingSharedCanvas`、`testCreationAndDrawingSettingsValidateDrafts`、`testSystemPhotoPickerAndAnnotationFlow`、`testImportFromSystemFilePicker`。
- 遗留限制：本机 `adb devices` 仅列出日常真机，无专用可丢弃 Android 模拟器，因此 `app` 仪器测试未执行（仅编译）；320/360/430 dp、默认/1.5 倍字号、中英文矩阵的人工布局/读屏/焦点恢复与完整 iOS UI 套件未执行；真实 Bosch GLM 测量、断连与重连未做物理设备验收。Android/iOS 正规工程数据路径与真机蓝牙结果均未以合成测试替代宣称通过。

### 2026-12-20 照片标注 GUI 与草图一致化

- P0-04：iOS 沿用 LS2-04 的独立输出位图与完整源图导出（`IosAnnotationExportTest` 继续通过）；Android `ImageAnnotationView` 导出显式使用已确认 `editor.document`，新增 `AnnotationExportInstrumentedTest` 覆盖四角源色、正式标注与排除拖动预览。
- P0-01/P0-02：新增共享 `EditorTopCommandBar`（返回/工具与状态/撤销/重做/更多）、`EditorBottomToolbar` 五格固定工具与 `AnnotationBottomContext`/`AnnotationPropertyPanel`；`AnnotationScreen` 改为与草图一致的叠加布局，画布铺满页面。两端默认模式统一为选择（`MOVE`），提示使用 `AnnotationNoticeState` 与 `AnnotationChromeProjection` 结构化投影，工具切换清除旧“已创建”提示。属性文字/角度/数值/单位/样式/颜色进入绑定标注 ID 与页面会话的 `AnnotationPropertyDraft`，仅“应用”提交一次命令，等值不写；取消/外点/切换/返回/后台化丢弃。顶部接通撤销/重做并复用 `AnnotationEditor` 栈：草稿、拖动、面积/角度待放置点优先取消草稿/手势/最后一点，Redo 相应禁用；面积顶点插入/删除要求明确选中顶点，双击边兼容，整件删除与顶点删除分开。
- P0-03：新增 `AnnotationMeasurementKey`/`AnnotationMeasurementWaitState`，两端改用应用级 `MeasurementAcquisitionState.outcomes` 与连接会话；键只含 projectId/photoAssetId/annotationId/editorSession/connectionSession/acquisitionStart。新尺寸线标签为空；收到读数、“使用上次”或点击稳定 ID 最近三条只填当前草稿，“应用”才改标签并可一次撤销；断线、会话变化、关闭编辑、手填/选历史取消等待。尺寸属性面板显示等待/取消/错误/最近三条；文字、角度、面积不显示测距入口。旧非数值/空标签保留原样，单位切换失败不改草稿。
- P1：新增共享 `PhotoViewportState`（适配、平移、围绕手指缩放、尺寸变化时保持照片中心），两端画布显示、命中、反投影与放大镜共用同一变换；未选对象/空白首拖只导航，已选标注/控制点拖动才预览，双指加入取消当前拖动/尺寸待放置段并保留已放置的面积/角度点，整段多指序列只导航；照片外不增加角/面积点。四点/手动矫正与 `.lsk`/资产格式未改。
- 验证（本机 Android Studio JBR 17）：`python3 scripts/check-localizations.py` 通过（589 个 Android 键与五语言占位符）；`:shared:checkSharedBoundaries`、`:shared-ui:checkSharedUiBoundaries`、`:shared:jvmTest`、`:shared-ui:jvmTest`、`:app:testDebugUnitTest`、`:app:assembleDebug`、`:app:assembleDebugAndroidTest`、`:shared-ui:compileKotlinIosSimulatorArm64`、`:shared:iosSimulatorArm64Test`、`:shared-ui:iosSimulatorArm64Test` 均通过。
- 未执行：Android 仪器测试仅编译通过，本机无专用可丢弃 Android 模拟器/设备；iOS XCUITest 界面流程已更新但未运行；320/360/430 dp × 默认/1.5 倍字号 × 中英文人工布局与读屏、真实 Bosch GLM 测距/断连重连仍待真机验收。共享状态/几何/草稿/等待/投影回归与合成导出像素测试不等同于真机触控、相册权限或 BLE 硬件验收。

### 2026-12-20 首页与蓝牙 P0

- P0-01：共享 `HomeScreen` 改为浅灰页面/白色内容的固定顶栏（`Laser-Sketch`、设备胶囊、设置图标，触控区至少 48 dp；窄屏胶囊只保留状态并保留完整 semantics 描述）、项目标题行右侧导入、紧凑测量卡（上次/最新读数、测量与带本地化无障碍名称的历史图标按钮）、真实 Column 底部操作区（主按钮新建草图/次按钮标注照片，窄屏与大字体纵向重排）及 `ModalBottomSheet` 设备管理；移除固定 96 dp 底部预留与两颗悬浮胶囊。Android 隐藏重复 ActionBar 并统一浅色系统栏与 `appLightColorScheme()`；语言仍在设置内一层进入，恢复既有持久化与返回策略。导入、项目筛选/打开/重命名/导出、历史、草图/照片创建回调与现有项目横向插槽保持原语义。
- P0-02：新增共享 `HomeDevicePresentation.kt`（`HomeDevicePhase`、`HomeDeviceDetail`、`HomeDeviceActions`、`HomeDeviceInput`、`projectHomeDevice`）纯只读投影；只有 `LaserDevicePhase.READY` 产生 ready，`BlePhase.CONNECTED`/transport READY 但协议初始化未完成仍为连接中，READY 优先于旧 failure，重连、权限、蓝牙关闭、扫描候选等待与错误为 typed 状态，宿主本地化标签，不比较翻译字符串。Android `BoschBleManager` 在现有两处 collector 内维护 `connectionState` 只读快照并保留原 Listener 方法与调用点，新增默认回调 `onScanEmpty`/`onBleFailure`；`MainActivity` 用本地事件补充候选选择、无结果、权限拒绝与重连超时，`onConnected(name,address)` 与 `savedName` 分别传入设备简称，完整名称/地址仍在设备弹层。iOS 首页读取既有 transport/device/busy/connectionRequested/connectionFailure 投影，`canMeasure` 仍仅取 `LaserDevicePhase.READY`；设备详情继续读取 `found`、busy 与原有扫描/断开条件。原业务门控（Android `deviceUi.connected`/`ble.send` 二次校验，iOS `canMeasure`）未改，写命令失败不会将仍 READY 的设备判为断开。
- P0-03：共享 `DeviceScreen` 改为无嵌套 Card 的弹层内容：状态/原因卡、设备名称与按状态突出的操作；Android 原扫描/连接上次/断开门控与 iOS 原 busy、connectionRequested、found 条件全部保留。`HomeScreen` 使用明确的 `onOpenDevice`/`onDismissDevice` 与 `showDevice`，关闭拖动柄/遮罩/关闭键/Back 仅收起显示，不调用扫描、断开、取消重连或清空候选；离开首页的历史、设置、导入、创建与打开项目均关闭临时弹层。Android 候选原生选择窗出现前先隐藏 Compose 弹层、关闭/选择后恢复并保持选择链，权限窗与初始 `ensurePermissions()` 时机未改；手动断开仍停止自动重连并保留保存设备策略，iOS 手动断开仍清除 wanted/偏好。
- P0-04：紧凑测量卡在正常宽度为单行（360×800 dp、默认字体下实测顶栏 56 dp + 测量卡约 68 dp，项目起点约在安全区上方 136 dp 内），窄屏/大字体重排；读数保持 24 sp 等宽数字、宿主原毫米格式与空值占位，连接状态只切换“最新/上次测量”标签，未连接仍显示持久化最后值并禁用测量，历史入口始终可用；未新增 measurement service 或修改历史/CSV/删除/撤销/编辑器/几何/工程格式。新增 `ic_history`、`ic_close` 共享矢量及五语言 `home_brand`/`home_device_*` 文案。
- 测试与验证：新增共享 `HomeDevicePresentationTest` 覆盖 scanning/connecting/transport ready≠protocol ready/READY/failed/permission/蓝牙关闭/旧 failure/Android 重连与超时/iOS 重连/扫描忽略旧 failure/本地扫描事件/操作门控；更新 `HomeScreenInstrumentedTest`（顶栏、胶囊阶段与进度、非颜色错误标签、弹层显示/关闭、关闭不触发断开、重复打开不重复扫描、实时状态更新）、`AppLanguageInstrumentedTest`（设置图标→语言→重新创建）和 iOS `LaserSketchUITests`（设置→语言五语言与重启、蓝牙不可用、弹层关闭/重复打开、导入）。`AndroidBleDevicePickerInstrumentedTest` 增加取消回调断言，并保留原选择/取消语义。
- 实际执行（Android Studio JBR 17 / macOS）：`python3 scripts/check-localizations.py`（598 Android keys）；`./gradlew :shared:checkSharedBoundaries :shared-ui:checkSharedUiBoundaries :shared:jvmTest :shared-ui:jvmTest :app:testDebugUnitTest :app:assembleDebug` 通过（JVM 509 共享核心 / 210 共享 UI / 61 Android 单元测试，0 失败）；`./scripts/check-mobile.sh` 通过（五语言检查、JVM/iOS Native 测试、Android APK、iOS Simulator 与未签名 iPhone arm64 构建）。隔离 AVD `LaserSketchP0Test`（API 37，`ANDROID_SERIAL=emulator-5554`）执行 `:app:verifyInstrumentationDevice :app:connectedDebugAndroidTest` 定向通过 `HomeScreenInstrumentedTest`、`DeviceScreenInstrumentedTest`、`AndroidBleDevicePickerInstrumentedTest`、`AndroidBleTransportInstrumentedTest`（12 tests，0 failed）；`AppLanguageInstrumentedTest` 经同一 APK 直接 instrument 通过（1 test）。完整 269 项 Android 仪器套件两次尝试均未全部通过：一次因手动切换模拟器 density 导致几何断言偏移（已 `wm density reset`），另一次在系统中文 locale 下大量既有 Annotation/Sketch 断言失败并在 AppLanguage 附近 instrumentation 进程崩溃，非本次 P0 定向范围；未修改的 `MeasurementScreenInstrumentedTest` 在本地环境仍存在分页未滚动项与重复显示当前值两处既有失败，未为通过而放宽断言。隔离 iOS 模拟器通过 `testHomeLanguageSwitchAndPersistence`、`testSimulatorBluetoothScanReportsUnavailable`、`testMeasurementAndDevicePanelsAreReachableWithoutRequestingBluetooth`、`testImportFromSystemFilePicker`（4 tests，0 failed）；17 项完整 iOS UI 套件因本机后台任务被重启中断未跑完，不声明全套通过。Android 360×800 dp 模拟器截图核对与 iOS XCTest 截图见 [首页 P0 截图](assets/home-p0/android-home.png)、[Android 设备弹层](assets/home-p0/android-device-sheet.png)、[Android 设置](assets/home-p0/android-settings.png)、[iOS 首页](assets/home-p0/ios-home.png)、[iOS 设备弹层](assets/home-p0/ios-device-sheet.png)、[iOS 导入结果](assets/home-p0/ios-import-project.png)。
- 未验证/边界：真实 Bosch GLM 的权限拒绝/授予、扫描手选、初始化未就绪→READY、READY→断开、保存重连、重连超时、无设备离线新建两类项目与 iOS 真机行为仍需物理设备人工验收（模拟器扫描不可用只证明失败反馈）；Android `onScanCandidates` 与原生选择窗返回的 Activity 集成由代码路径、picker 回调测试和手动模拟器路径覆盖，未进行真实 GLM 候选选择；未修改几何内核、测量协议、持久化格式、历史数据、项目筛选/导航语义、照片/草图编辑器、导出和平台 BLE 策略。另已观察到既有测试存在环境依赖（部分测试硬编码中文资源字符串、分页 LazyColumn 断言），未在本 P0 范围内修改。

### 2026-12-20 首页与蓝牙 P0 双路验收收尾（R-01–R-04）

- R-01：共享投影新增 `HomeScanRound`/`HomeScanOutcome`，以扫描操作代次记录 idle/scanning/completed-empty/await-choice/failed/cancelled；Android `BoschBleController` 与 `MainActivity` 用扫描代次和面板交互标识区分“为原生 picker 暂藏”“已关闭/离开首页/暂停后台/销毁”“旧扫描”。仅当前首页 resumed、面板仍打开且扫描交互未失效时，当前结果才展示原生 picker；其他情况保留候选，用户在设备弹层主动重开查看并从候选列表选择（`DeviceScreen` 可选候选行）。`showBleDevicePicker` 改为明确在窗口 dismiss 后回调选中/取消，选择只触发一次连接，取消清除“请选择设备”并投影真实断开状态；收起面板不取消扫描、不清候选、不改连接/重连，已匹配设备由 `onScanMatched` 结束本轮扫描并沿用原连接路径。
- R-02：Android `MainActivity` 在返回前台（`onResume`）和扫描/连接明确动作前读取实际蓝牙权限、同步 `permissionsGranted` 与保存设备按钮；仅真实授权后清除已被失效的权限拒绝提示/旧权限扫描失败，不自动请求权限、不重启、不触发扫描或连接。就绪状态不经过 `updateDisconnectedControls()` 降级；仍拒绝时保持拒绝与按钮禁用。权限失败回调同步更新保存设备按钮状态。
- R-03：共享投影把本轮扫描结果与陈旧 `connectionFailure` 分离：扫描中/等待候选/未找到不读取上一轮失败，等待选择不再映射“连接中”，本轮的权限/蓝牙/扫描失败仍按类型显示，READY 继续优先；仅 `reconnecting` 真实活动时标重连，闲置旧请求不标重连。新增胶囊与详情文案 `home_device_scan_empty`/`home_device_awaiting_choice` 五语言键。iOS `IosAppServices` 增加带代次的 `scanRound` 与真实 `reconnecting` 状态：扫描开始/完成/失败/取消、连接或断开结束本轮，后台取消扫描、旧完成回调不得覆盖新代次；手动扫描不继承旧失败，保留 wanted/自动连接与手动断开清偏好策略。`IosBleBackend` 可注入 fake；`IosHomeDeviceFlowTest` 通过 fake backend 覆盖 0/2 候选、旧权限失败后的新扫描、本轮蓝牙关闭、连接 READY、旧回调晚到、闲置旧请求、断开清除偏好与标签映射。
- R-04：共享 `MeasurementCard` 用 `TextMeasurer` 按真实本地化读数/按钮文字与当前字体缩放决定单行或上下重排，优先保证 `latestValue` 完整显示；读数保持 24 sp 等宽数字、原毫米文本/精度/单位/占位，历史按钮保持 48 dp 独立可用，测量仍只由 READY 门控，两个创建入口不变。
- 验证：`python3 scripts/check-localizations.py` 通过（600 Android keys，五语言占位符与 iOS 资源）；`./scripts/check-mobile.sh` 通过（`:shared` 509、`:shared-ui` 212 JVM 测试，`:app:testDebugUnitTest` 61，`:shared-ui:iosSimulatorArm64Test` 214，Android APK，iOS Simulator 与未签名 iPhone arm64 构建）；`:app:compileDebugAndroidTestKotlin` 通过。隔离 AVD `LaserSketchP0Test`（API 37，`ANDROID_SERIAL=emulator-5554`）定向通过 `MainActivityDeviceFlowInstrumentedTest`（取消/选择/关闭离开历史/后台销毁/旧回调交错/匹配设备）、`MainActivityPermissionSyncInstrumentedTest`、`HomeMeasurementLayoutInstrumentedTest`（320/332/360/430 dp × 1.0/1.5 字号、五语言、`— mm`/`1234.5 mm`/`12345.6 mm`、READY/断开、`TextLayoutResult` 无省略且保留完整字符/单位）、`HomeScreenInstrumentedTest`、`DeviceScreenInstrumentedTest`、`AndroidBleDevicePickerInstrumentedTest`、`AppLanguageInstrumentedTest`，共 20 项通过；完整 `:app:connectedDebugAndroidTest` 同轮执行 280 项，52 项失败均为未改动的既有 Annotation/Sketch/Measurement/Editor 等渲染、属性或分页用例（例如 `WallJointRenderingInstrumentedTest`、`SketchScreenInstrumentedTest`、`AnnotationActivityProjectInstrumentedTest`、`MeasurementScreenInstrumentedTest`），本轮改动涉及的主页/设备/权限/布局用例全部通过；未做 parent 与 follow-up 的同条件父子复跑，因此不将这 52 项归因为既有或回归，仅记录未通过。隔离 iOS 模拟器 XCUITest 定向通过 `testSimulatorBluetoothScanReportsUnavailable`、`testMeasurementAndDevicePanelsAreReachableWithoutRequestingBluetooth`、`testHomeLanguageSwitchAndPersistence`、`testImportFromSystemFilePicker`（4 tests，0 failed）；`IosHomeDeviceFlowTest` 以 fake backend 覆盖宿主状态、胶囊/详情标签与候选一致（不等同于真机 BLE）。真实 Bosch GLM 权限/扫描/重连矩阵仍未做物理设备验收，本轮未将模拟器或 fake 结果表述为物理硬件通过。

### 2026-12-20 首页 P1 响应式项目网格与视觉收口（LS-01–LS-05）

- LS-01：共享 `HomeScreen` 只保留一个 `LazyVerticalGrid`，测量卡、项目标题/筛选与卡片同为有界内容，底栏固定在滚动区之外；`ProjectGridPolicy` 按可用宽度（扣左右 16 dp、间距 10 dp、起始卡宽 156 dp）与 `fontScale` 计算 1–5 列，纯策略覆盖 320/360/390/600/840/1024/1600 dp、1.3/1.5/2.0 字号与极窄/无效宽度。卡片保持 4:3，双徽标改为非交互标识；整卡单一可点/读屏名称节点，缩略图不再朗读重复名称，更多菜单保持独立并按项目 ID 命名且热区 48 dp。`LazyGridState` 提升到 Android `MainActivity` 与 iOS `IosApplication` 宿主层：筛选切换回到顶部，同筛选数据/测量/BLE 重组不跳顶，离开项目/历史返回与 Android 旋转按稳定项目 key 恢复，Android 同时保存筛选枚举。
- LS-02：共享 `ProjectLoadState`（LOADING/LOADED/FAILED）与项目目录数据分离；Android `ProjectServices.projectsLoadState`、iOS `IosApplication.loadState` 仅在首轮读取成功后进入 LOADED，失败结束加载并显示「无法加载项目 / 重试」状态，不再显示空库；后续刷新失败保留已有目录。空库、筛选空（一键查看全部）与失败态共用 `ProjectEmptyState`，导入与底栏新建入口保持唯一；新增失败标题/说明/重试五语言 Android 与 iOS 文案，并修正 iOS 简繁中文导入入口名称为「导入项目/匯入專案」。
- LS-03：iOS 照片缩略图改用共享 `thumbnailCoverCrop` 等比居中裁剪（保留后台解码、项目/更新时间/内容/资产 key 与 `CancellationException` 传播）；两端统一 `ProjectThumbnailPlaceholder` 作为加载/失败占位，Android 保持 180 dp 有界解码与 Bitmap 回收。新增 `ThumbnailSlot` 最新请求胜出闸门，两端缩略图任务使用同一槽位，迟到的旧请求结果不会覆盖新结果；纯测试覆盖 1:2/2:1 等比例裁剪、圆形不变形、无效尺寸与取消/迟到结果。
- LS-04：首页卡片、筛选、测量卡、设备弹层与底部主次操作统一复用 `UiTokens` 语义色/圆角/间距/字号与 `HomeStyle` 默认值，两端不再各自散落默认样式；新增 `HomeTokenContrastTest` 断言正文/按钮/次级文字/危险色对比度 ≥ 4.5:1。
- 验证（2026-12-20，工作树）：`python3 scripts/check-localizations.py` 通过（611 Android keys 与 iOS 五语言资源）；`scripts/check-mobile.sh` 通过：`:shared` 边界检查与 JVM 509 项、`:shared-ui` 边界检查与 JVM 224 项（含新增 `ProjectThumbnailCropTest` 3、`HomeTokenContrastTest` 1、`ThumbnailSlotTest` 3）、`:app:testDebugUnitTest` 61 项、`:shared:iosSimulatorArm64Test`、`:shared-ui:iosSimulatorArm64Test` 226 项、`:app:assembleDebug`、iOS 模拟器与未签名 iPhone arm64 Xcode 构建全部成功。隔离 AVD `LaserSketchP0Test`（API 37，`ANDROID_SERIAL=emulator-5554`）定向通过 `ProjectScreenInstrumentedTest`（含真实纵滑到达第 14 项且主区域仅纵轴语义、同名 ID 菜单/取消/确认删除、筛选复位与同筛选重组保持位置、宿主返回恢复滚动、1000 项懒加载与缩略图请求有界、卡片单一语义节点与 48 dp 菜单、失败态重试等 17 项）、`HomeScreenInstrumentedTest` 4 项、`HomeMeasurementLayoutInstrumentedTest` 3 项（320/332/360/430 dp × 1.0/1.5 字号、五语言完整读数与短横屏大字底栏可达），另 `AppLanguageInstrumentedTest` 1 项通过，共 25 项 0 失败。隔离 iOS 模拟器（iPhone 18 Pro，iOS 27.2，402 dp 宽，系统字体）通过 `testEmptyLibraryAndFilteredEmptyStateUseControlNames`、`testHomeLanguageSwitchAndPersistence`、`testMultipleProjectsScrollVerticallyAndMenuTargetsStableProject`（含菜单取消不打开/不删除、离开项目返回保留滚动位置）、`testWallPlacementUndoAndSavedProjectSurvivesRelaunch`（旧项目保存重开）与 `testImportFromSystemFilePicker`（旧 `.lsk` 导入保留内容）；`testSystemPhotoPickerAndAnnotationFlow` 在既有标注维度拖拽步骤（`LaserSketchUITests.swift:635`）失败，未到达首页照片卡片断言，与本轮首页改动无直接关联但仍记为失败。完整 Android 仪器套件与完整 iOS 套件未全量重跑；360/390 dp 与平板原生设备、短横屏大字的 iOS 端、iOS 加载失败冷启动未在物理/模拟器设备上单独验证，仅由共享纯策略与 Android Compose 约束测试覆盖，不将其表述为双端原生全矩阵通过。
