# NCL · 单 IPA 启动 Minecraft Java 1.16.5

IPA 内置只读 ARM64 Linux、Temurin Java 8、Mesa、Cage/XWayland、LWJGL 和启动器。游戏客户端、原版依赖与资源首次运行时从官方服务器获取，不从构建者的 .minecraft 导入。只支持原版 1.16.5。此版本是实验构建，未经过 iOS 实机验证。

## Mac 构建

1. 检出 linux-direct-1165。Mac 上启动 Docker Desktop，在仓库根目录执行下方命令。也可从本提交的 ARM64 Linux image 工作流下载 ncl-arm64-base-no-game，把 ncl-runtime.erofs 和 ncl-runtime.erofs.sha256 解压到 ncl-direct/out/，跳过 Docker 步骤。不要使用之前的 ncl-base-test.erofs 或包含游戏的旧镜像。
2. 按 Kernarium/README.md 及 docs/testing.md 准备 Runtime 依赖、预编译内核及 ramdisk。本次更改了 Runtime 的磁盘参数，必须从新提交重新打包。用 Xcode 签名构建 Kernarium 设备目标。Embed NCL runtime 阶段强制校验并复制系统镜像到 App 中，缺少输入应停止构建。
3. 导出后用 unzip -l NCL.ipa 确认 Payload 下有 ncl-runtime.erofs。仅向使用者提供已签名 IPA，不需要再复制 Linux 镜像到 Documents。公开发行前另核查所用开源软件许可、源码提供及 Microsoft 应用授权范围。

```bash
bash ncl-direct/build.sh
bash Kernarium/scripts/package-ios-frameworks.sh
open Kernarium/Kernarium.xcodeproj
```

## 首次使用

全新安装默认选择内置 ncl-runtime.erofs。覆盖安装若保留了旧版镜像选择，切换至该名称。关闭 iOS 宿主 JIT，脱离调试器冷启动。登录界面运行在 Linux 的单应用会话中，保留英文以减小字体依赖。

- Microsoft sign-in 使用 NCLR ios/main_l1.m 的公共应用 ID 和消费者设备码流程。在另一台设备上打开微软页面，核对应用并输入自己的设备码，保持 NCL 前台运行。仅在 Xbox、Minecraft 权益和玩家资料检查通过后启动正式模式。令牌只在本次运行中使用，不保存刷新令牌。不要分享设备码、启动参数或完整日志。
- Play demo 使用独立试玩目录，仅传入试玩标识。首次下载前确保有充足空间及网络。重新启动会复核本地 SHA-1 并重试缺失或损坏项。已完成的文件复用，未完成的单个文件重下。校验依据为 Mojang 版本清单和固定的 1.16 资源索引，取代旧版 LWJGL 和 Log4j 的依赖由镜像提供。
- 独立稀疏盘 Library/NCL1165/game.img 逻辑上限 4 GiB，客体 /dev/ubdc 挂载于 /mnt。只有带新建标记的盘允许首次格式化。游戏和存档在 /mnt/ncl，按 UUID 或 demo 分开。不要删除 App 或 game.img，卸载可丢失存档。不要把数据盘或含游戏的镜像分发给别人。
- 通过 journalctl -b -u ncl.service 和设备控制台排查启动。真机需分别确认首次登录与下载、进入世界、重启复用、存档、F3 渲染器和帧率。云端测试只模拟登录和文件下载，并用 Xvfb 做图形检查。

[版本清单](https://piston-meta.mojang.com/v1/packages/fba9f7833e858a1257d810d21a3a9e3c967f9077/1.16.5.json) · [NCLR](https://github.com/NativeCraftLauncherRust/NCLR/blob/main/ios/main_l1.m)
