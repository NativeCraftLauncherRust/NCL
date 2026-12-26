# MC 1.16.5 实验分支

以 4c56c33 为基线。仅修改 ARM64 Linux 启动请求，强制 gadgets，保留原有桌面镜像和 GPU 通道。未裁剪内核、未实现独立启动器。使用全新冷启动，不恢复快照。

1. 在 Mac 上检出本分支，按 ../docs/testing.md 和 ../Kernarium/README.md 准备预构建内核、依赖及 KDE 镜像，执行仓库根目录的 Kernarium/scripts/package-ios-frameworks.sh。按上游流程签名并安装 Kernarium，使用新打包的框架。脱离调试器启动 ARM64 Linux。查看设备日志 MC1165 host engine=gadgets jit_budget=0，此行仅代表请求配置，另核对运行时引擎日志。
2. 把 guest.zip 解压到客体的 ~/mc1165，chmod +x ~/mc1165/*.sh。使用 Linux aarch64 HotSpot JDK 8，确认 java -version。可选 bash build.sh 从源重建。执行 ~/mc1165/run.sh /完整路径/bin/java。检查新日志目录 int 和 c1。前者应有 RESULT=218527594，后者还应有 Probe::hot 的编译事件。
3. 在客体使用支持 ARM64 的 Prism Launcher，登录拥有 Java 版的账号，新建原版 1.16.5 实例，选同一个 Java 8，确认 LWJGL、OpenAL 等本地库是 Linux ARM64。实例设置的 Wrapper command 填 run.sh 的绝对路径，不加参数。不要设置 -Xint 或其他编译器覆盖参数。脚本会清除 Java 环境变量注入的参数。仅在测试实例启用。
4. 启动后在客体终端查看最新 ~/mc1165.*/game。必须看到 Linux aarch64、Probe::hot 编译记录和正确 RESULT。探针只证明该 JVM 编译了测试方法。另检查 net.minecraft 编译记录、主菜单、进入世界及实际操作，记录渲染器和帧率。启动器若另起 JVM，须在真正游戏进程加载代理。未看到编译记录视为未确认。不要公开完整启动器日志或令牌。
5. 当前仅 Windows x64 Zulu 8 本地探针测试。没有验证设备、游戏、图形、账号、Prism 或 Swift/Objective-C++ 构建。C1 为诊断配置，非性能优化结论。
