# `.lsk` ZIP 内存基准（LS-013）

环境：macOS arm64 宿主；隔离 AVD `LaserSketchP0Test`（Android 17 / API 37 arm64，4 核，`hw.ramSize=2G`，`vm.heapSize=228M`，应用 `Runtime.maxMemory()=201,326,592` 字节，约 192 MiB）；不含真实设备、照片或用户工程。

夹具：`ProjectArchiveBenchmarkInstrumentedTest` 生成 4 个不可压缩合成资产（每资产目标总大小的 1/4）及 4 份 JSON 元数据，经 `ZipOutputStream` 流式写入内部工程目录；每项操作开始前 `System.gc()`，后台线程每 2 ms 采样 `Runtime.totalMemory() - freeMemory()`（峰值 Java 堆）与 `Debug.MemoryInfo.totalPss`（峰值 PSS），同时记录耗时。运行命令：

```bash
ANDROID_SERIAL=emulator-5554 ./gradlew :app:connectedDebugAndroidTest \
  -Pandroid.testInstrumentationRunnerArguments.class=com.example.boschlaser.ProjectArchiveBenchmarkInstrumentedTest \
  -Pandroid.testInstrumentationRunnerArguments.archiveBenchmark=true \
  -Pandroid.testInstrumentationRunnerArguments.benchmarkSizesMb=16,64,128
```

## 修复前（基线 `a9870e7`）

| 工程总资产 | 操作 | 结果 | 耗时 | 峰值 Java 堆 | 峰值 PSS |
| --- | --- | --- | --- | --- | --- |
| 16 MiB | open | OK | 122 ms | 74.22 MiB | 117.46 MiB |
| 16 MiB | save | OK | 428 ms | 82.26 MiB | 129.68 MiB |
| 16 MiB | export | OK | 406 ms | 82.26 MiB | 116.22 MiB |
| 16 MiB | import | OK | 371 ms | 66.25 MiB | 113.94 MiB |
| 64 MiB | open | OOM：`ByteArrayOutputStream.grow` 申请 134,217,744 字节，`AndroidProjectArchive.readBounded` | — | 崩溃前约 77.8 MB footprint | — |

64 MiB 容器仅约 67 MB；全量缓冲、ZIP 条目、归档对象防御性复制与 getter 复制叠加导致约 5 倍于内容的内存放大。

## 修复后（本提交）

| 工程总资产 | 操作 | 结果 | 耗时 | 峰值 Java 堆 | 峰值 PSS |
| --- | --- | --- | --- | --- | --- |
| 16 MiB | open | OK | 62 ms | 26.26 MiB | 85.35 MiB |
| 16 MiB | save | OK | 292 ms | 2.73 MiB | 62.17 MiB |
| 16 MiB | export | OK | 258 ms | 2.72 MiB | 61.87 MiB |
| 16 MiB | import | OK | 406 ms | 26.61 MiB | 83.70 MiB |
| 64 MiB | open | OK | 176 ms | 98.30 MiB | 150.15 MiB |
| 64 MiB | save | OK | 1050 ms | 2.73 MiB | 59.77 MiB |
| 64 MiB | export | OK | 980 ms | 2.73 MiB | 59.87 MiB |
| 64 MiB | import | OK | 1294 ms | 82.67 MiB | 139.90 MiB |
| 128 MiB | open | OK | 423 ms | 162.28 MiB | 219.12 MiB |
| 128 MiB | save | OK | 2259 ms | 2.72 MiB | 60.00 MiB |
| 128 MiB | export | OK | 2031 ms | 2.78 MiB | 60.23 MiB |
| 128 MiB | import | OK | 2758 ms | 162.68 MiB | 220.10 MiB |
| 224 MiB（4×56 MiB） | open | 明确拒绝 `SIZE_LIMIT`（不崩溃） | — | 2.23 MiB | 58.72 MiB |
| 224 MiB | save | OK | 4437 ms | 2.81 MiB | 60.14 MiB |
| 224 MiB | export | OK | 3573 ms | 2.73 MiB | 59.62 MiB |
| 224 MiB | import | 明确拒绝 `SIZE_LIMIT`（不崩溃） | — | 2.33 MiB | 59.27 MiB |

说明：

- 保存与导出改为从旧 ZIP 流式复制资产并校验大小/CRC，运行内存常量级；保存元数据保持原文件原子替换，不重写损坏资产。
- 打开与导入逐条目校验并释放资产缓冲，不再构造完整解压映射或重复资产副本；容器加单个解压条目超出当前堆预算（`maxMemory × 0.9`）时在分配前明确返回 `SIZE_LIMIT`，不覆盖旧工程、不崩溃。
- 16/64/128 MiB（默认格式限制内的代表性多资产工程）在该 192 MiB 堆模拟器通过完整校验、往返与数据完整性检查；224 MiB 在 192 MiB 堆上打开/导入被明确拒绝，这是设备堆资源限制而格式容许范围；更大堆设备可按同一策略处理更多内容。
- 基准测试默认被 `Assume` 跳过，不影响普通仪器测试；未在真实低内存设备上采样，也未对 iOS 端执行等价采样。
