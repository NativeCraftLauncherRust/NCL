# NCL 第五阶段 · Mac 构建与 iPhone 验收

使用 [native-metal](https://github.com/NativeCraftLauncherRust/NCL/tree/native-metal)，保留现有签名与存档。此版本默认关闭实验选项。原版 1.16.5 仍在 Linux 通过 OpenGL 绘制世界和界面。Java 8 Agent 在主帧缓冲输出前读取 RGBA，经 virtio-gpu 传给 iOS，由 Metal 纹理和两个三角形显示。保留原窗口处理输入和回退。额外读回和复制可能降低性能，尚未验证真机帧率。

## 构建

1. 检出此分支。按 Kernarium/README.md 准备内核和依赖。将 [ARM64 Linux image](https://github.com/NativeCraftLauncherRust/NCL/actions/runs/51924015597) 的 ncl-arm64-base-no-game 解压到 ncl-direct/out/，确认包含 ncl-runtime.erofs 与校验文件。产物过期或修改客体源码后在仓库根目录运行以下命令中的第一行重新生成。IPA 不包含游戏文件。
2. 更新 Runtime 与 iOS App。检查 PackagedFrom.json，打开工程后重新 Archive、签名并导出 IPA。不要混用旧版 Runtime 或镜像。

~~~bash
bash ncl-direct/build.sh     # 已下载对应镜像时跳过
bash Kernarium/scripts/package-ios-frameworks.sh
open Kernarium/Kernarium.xcodeproj
~~~

[下载本次镜像](https://github.com/NativeCraftLauncherRust/NCL/actions/runs/51924015597/artifacts/17902289119) · 解压后 ncl-runtime.erofs 的 SHA-256 为

    833f76bdd508af6775f347b5d850dcb3a08a12c6e4c7f0f2cd84a677498d6554

## 真机验收

1. 移除 -NCLMetalTriangle，关闭宿主 JIT，冷启动 Linux。若看到 ubda 打开 ncl-runtime.erofs 报 errno = 1，记录完整启动日志和 iOS 崩溃报告。此时尚未进入游戏或测试 Metal。
2. 先不勾选，使用 Play demo 或 Microsoft sign-in 进入游戏，记录基线。重启后勾选 **Metal presentation (experimental)**，使用同一入口与存档。OpenGL → Metal 按钮只运行旧测试。
3. 检查日志中依次出现 NCL: 1.16.5 RenderTarget blit connected 和 NCL: Metal accepted main framebuffer。后者只确认宿主收包。确认左上角 Metal 序号递增，菜单和世界画面方向正确，移动视角、点击菜单、旋转屏幕均正常。对比同一场景的帧率、延迟与内存。不要上传帐号令牌或游戏资源。
4. 默认 854×480，每秒最多采集 30 帧。V4 按需分配多页，单纹理上限 2048×2048，整包上限 16 MiB 加 4096 字节。超限跳过采集。连续 1.5 秒无帧时覆盖层隐藏。出现 retaining OpenGL presentation 时检查客体 /dev/dri/renderD*、libNCLPresent.so 和 Runtime 版本。取消勾选并重启可停用采集。

## 测试边界

StreamCheck.cpp 检查分片、截断和校验失败。FrameSmoke.java 在 Xvfb 中检查 LWJGL 读回及 GL 状态恢复。TriangleCheck.swift 在可用 Metal 设备上验证合成帧上蓝下红。以上测试不包含完整 IPA 启动和真机游戏过程。
