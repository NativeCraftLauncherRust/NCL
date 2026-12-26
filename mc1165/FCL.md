# Android FCL · Minecraft Java 1.16.5

直接沿用已能运行 1.8.9 的 Android 客体和 FCL APK。无需安装 Linux、Prism、probe.jar 或导入原版存档。此实验保留 Android，仍未裁剪系统。

1. 现有构建可先试游戏。脱离调试器冷启，关闭宿主 JIT。原实验分支旧版只强制 Linux 解释执行，不能用它的日志认定 Android 强制免 JIT。要取得新版标记，请从 NCL 的 fcl-android-1165 分支（源码位于仓库根目录）重新打包 Android Runtime，再构建 App。不要覆盖正在构建的目录。保留现有签名、应用标识及磁盘，先备份存档。
2. FCL 内新建隔离的原版 1.16.5，使用已登录账号，选择 ARM64 Java 8 HotSpot，先沿用 1.8.9 渲染器。第一次保留默认 JVM 参数，尝试进入主菜单、新建超平坦世界，视距 4，记录 F3 渲染器和帧率。遇到 GLFW/OpenGL 错误先排查渲染器。
3. 第二次仅给这个实例追加 fcl-options.txt 一行到 JVM 参数，移除冲突的 -Xint、-XX:-UseCompiler。不要填到游戏参数。若 JVM 不识别参数，撤回该行并核对 FCL Java 运行时。该配置限制到 C1 一级，输出量大，完成后移除，勿用来测常规帧率。
4. Mac 上分别保存同一次冷启动的设备控制台和 FCL 的 JVM 标准输出（只有 latest.log 可能缺编译输出），运行 sh mc1165/check-fcl.sh host.log fcl.log。只统计记录，不打印原日志。不要公开含令牌的启动行。
5. 首项 1 表示该运行时请求 gadgets，C1 记录大于零表示日志包含一级编译。混淆类名可能导致 net.minecraft 统计为零。脚本无法验证日志归属、游戏版本或画面，需同时核对实际引擎和 F3。无编译记录可能是 FCL 没有转发输出。退出码 1 代表证据不足，2 代表调用错误。
