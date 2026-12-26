# NCL · ARM64 Linux 直启 Minecraft Java 1.16.5

在 Mac 上安装并启动支持 Linux ARM64 的 Docker。先通过正版启动器运行一次原版 1.16.5，以备齐客户端、依赖和资源。仓库根目录执行

```bash
bash ncl-direct/build.sh
```

默认读取 ~/Library/Application Support/minecraft。自定义安装目录可执行

```bash
bash ncl-direct/build.sh "/路径/.minecraft" "$HOME/NCL-out"
```

首次生成 ncl-direct/out/ncl-1165.erofs 和校验文件。已有同名文件时拒绝覆盖，重建请使用新的输出目录。把 .erofs 放入 Kernarium 的 Documents，选择 ARM64 Linux 和此文件，关闭宿主 JIT 并冷启动。无需替换 Android 磁盘。内核和启动 ramdisk 由 Kernarium 提供，镜像只包含用户空间。

## 启动与限制

- Debian trixie slim、Temurin ARM64 Java 8 JRE、Mesa、Cage/XWayland、PulseAudio。systemd 以 uml 普通用户在 tty1 启动游戏，不启动 Android、FCL、KDE 或 SDDM。默认 Java 堆上限 1024m，窗口 854×480。
- 自动进入原版试玩主菜单，未实现微软账号登录或自动进入世界。Kernarium 默认每次重新创建 Linux 可写层，勿依赖其保存世界。镜像包含私人游戏资源，请勿公开分发。
- 从本机只读挂载 versions/1.16.5、libraries、assets，断网导入。按 Mojang 1.16.5 清单和 1.16 索引验证文件。替换 LWJGL 为 3.3.3 Linux ARM64、Log4j 为 2.24.3。原版清单来源 https://piston-meta.mojang.com/v1/packages/fba9f7833e858a1257d810d21a3a9e3c967f9077/1.16.5.json
- bash ncl-direct/build.sh --smoke 只生成无游戏基础镜像，供检查打包链路。GitHub Actions 只跑该路径，不接收游戏目录。基础镜像不能启动游戏。
- 出现黑屏时检查控制台及 journalctl -b -u ncl.service。需要 ARM64 Java 检查通过、Cage 获得 DRM 设备、XWayland 和 OpenGL 可用。F3 查看版本及实际渲染器。未验证 iOS 真机、GPU 加速或游戏性能。旧的 session.sh 仅适用于桌面镜像，本镜像无需执行。
