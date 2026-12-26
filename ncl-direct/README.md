# NCL Direct 1.16.5

实验路径为 iOS → Kernarium ARM64 Linux gadgets → Cage/XWayland → Java 8 → 原版试玩。无需 Android、FCL 或 Plasma 会话。复用上游 KDE 镜像和 SDDM，未删除磁盘中的桌面包。仍需解释执行客体 ARM64 指令。仅覆盖原版试玩，无账号登录。项目仍保留上游其他产品源码。

在 Mac 单独检出 linux-direct-1165，按 Kernarium/README.md 构建 Linux Runtime 和 Kernarium App。冷启动 ARM64 Linux，确认设备日志 MC1165 host engine=gadgets jit_budget=0。先检查镜像写入能否跨重启保留，临时覆盖层需要将配置做进自定义镜像。不要覆盖 Android 磁盘。

1. 将本目录复制到 Linux 客体 /home/uml/ncl-direct，使用 uml 用户。将已有合法的原版 1.16.5 安装的 versions/1.16.5、libraries、assets 放到 /home/uml/.minecraft。不要复制账号文件。用 Linux ARM64 HotSpot Java 8 作为默认 java。需要 bash、curl、unzip、sha1sum。
2. chmod +x *.sh 后执行 ./prepare.sh，从 Maven Central 取匹配的 LWJGL 3.3.3 ARM64 依赖和 Log4j 2.24.3。也可以先在 Mac 执行后复制含 lib 的目录。原版依赖列表来自 Mojang 1.16.5 清单，仅替换图形绑定和日志库。未附带游戏或资产。
3. 在已有图形终端执行 ./launch.sh --check，再执行 ./launch.sh。检查 F3 的版本和渲染器，进入试玩世界。可选 ./launch.sh --jit-log > ~/ncl-jit.log 2>&1 检查一级方法编译，常规测试关闭此选项。日志不代表已成功渲染。
4. 确认启动成功后安装 cage 和 xwayland，先运行 cage -- ./launch.sh 试用。再执行 ./session.sh，将 SDDM 自动登录切换到单应用会话。需 Cage 支持 XWayland 和客体 GPU。退出游戏后回到登录器。恢复时选择 Plasma 登录并用 sudo rm /etc/sddm.conf.d/zzz-ncl-direct.conf /usr/share/wayland-sessions/ncl-direct.desktop 删除本脚本新增的两个文件。
5. 默认堆上限 1024m。NCL_HEAP、JAVA8_HOME、MC_HOME 可临时覆盖。自动会话用默认路径，需确保图形登录时也能找到 Java 8。世界保存在 ~/.ncl/1165-demo。尚无 iOS 实机或性能数据。
