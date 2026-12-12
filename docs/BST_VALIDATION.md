# 蓝石驱动验证记录

Android 回归验证（2026-12-12）覆盖蓝石实时数据解析、BLE 扫描注册、连接生命周期和设置入口。原始设备捕获回放测试验证 878 条实时帧，其中 53 条跨 ATT 通知边界；解析器重组分片后通过帧校验并解码已确认字段。

| 检查 | 结果 |
|---|---|
| `BSTControllerDriverTest` | 17 项通过 |
| `AccessoryScanTest` | 12 项通过 |
| Release Kotlin 编译 | 通过 |
| iOS/Xcode | 暂未验证 |

在 `AndroidApp` 目录运行（使用仓库中已生成的 What's New 源文件，跳过需要 Python 生成器的同步任务）：

~~~powershell
.\gradlew.bat -x syncWhatsNew :core:test --tests com.zyfzsi.ninebotdash.core.BSTControllerDriverTest --tests com.zyfzsi.ninebotdash.core.AccessoryScanTest
.\gradlew.bat -x syncWhatsNew :app:compileReleaseKotlin
~~~

测试覆盖握手、只读轮询、分片与合帧、校验失败、无效数值过滤、状态重置、重连及设备匹配。负电流检查使用合成样本，不能据此确认实车能量回收方向。尚未在新驱动版本上做额外实机验收，也未覆盖其他 BST 型号或密码模式。
