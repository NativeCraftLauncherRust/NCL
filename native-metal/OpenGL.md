# 第四阶段 · 固定功能 OpenGL → Metal

NCLGL 是 Linux 客体内的独立 C ABI 实验库。只有 /opt/ncl/ncl-probe --gl 链接它，保留 Mesa 作为游戏原有路径。没有替换系统 libGL、GLX 或 GLFW。不要用 LD_PRELOAD 强行将它注入游戏。

## Mac 构建和 iPhone 验收

检出 [native-metal](https://github.com/NativeCraftLauncherRust/NCL/tree/native-metal)。保留旧数据与签名。同时更新 Linux 镜像、Runtime 和 iOS App，详情见 ncl-direct/README.md 和 Kernarium/README.md。准备上游预编译内核和依赖后，在仓库根目录执行以下步骤。若已从本版本 ARM64 工作流取得 ncl-runtime.erofs 及其 .sha256 并解压至 ncl-direct/out，可跳过第一行。

```bash
bash ncl-direct/build.sh
bash Kernarium/scripts/package-ios-frameworks.sh
open Kernarium/Kernarium.xcodeproj
```

重新签名构建真机 IPA。关闭宿主 JIT，移除 -NCLMetalTriangle，正常启动内置 Linux。选择 OpenGL → Metal，不需要登录或下载游戏。预期左上角显示旋转的四色贴图和紫色底板，中心有半透明白色方块。检查序号更新、120 次提交结果、停止后隐藏及再次启动。还需确认旧的三角形、纹理和游戏入口仍可用。ACK 只表示接收，不能替代画面检查。无按钮时核对镜像，status=0 时检查 Runtime，status=2 时检查协议版本及包校验。

## 已覆盖接口及限制

- 每线程一个独立上下文。nclGLReset 重置状态，glClear 同时清颜色和深度开始一帧，nclGLSubmit 将一帧提交到调用方提供的 4 KiB 对齐共享页。调用方通过现有 Virtio-GPU 通知宿主并等待回执。
- 模型视图和投影矩阵、矩阵栈、平移旋转缩放及正交投影。保留裁剪空间 w，宿主将 OpenGL 的 z 转为 Metal 深度。
- GL_TRIANGLES 和 GL_QUADS，立即模式、VBO、EBO、顶点/颜色/UV 客户端状态，支持 glDrawArrays 和 glDrawElements。指针只接受已绑定缓冲区中的偏移，位置和 UV 为 Float32，颜色另支持无符号字节。每类最多 15 个具名对象，单缓冲上限 16 KiB。
- 仅单元 0 的 RGBA8 二维纹理，最大 16×16，最近邻、边缘钳制、基础层，支持局部更新。深度比较八种，支持深度写开关、标准源 Alpha 混合及不混合。未支持完整 GLSL、FBO、Mipmaps、任意视口、完整状态查询或 LWJGL 函数解析。
- 协议 V3 一次提交 4096 字节，前 64 字节为控制头，后 4032 字节放多次绘制及其状态快照。顶点和索引在客体展开，多个绘制共用帧容量。超出时记录错误并拒绝提交。仅用于小场景验收，大型区块与图集仍需分帧资源传输。
- C 接口实现见 ncl-direct/image/ncl_gl.c，独立示例见 ncl_demo.c。主机由 darwin/device/gpu/ncl_bridge.hpp 校验，NCLGLRenderer.swift 按顺序绘制。正常游戏的渲染器未切换。

## 测试方法

两端运行同一段 nclDrawDemo。Linux 使用真实 Mesa OSMesa 参考绘制；Mac 使用兼容库生成共享页，经 C++ 解码后由 Metal 离屏绘制。各自检查相同的七处 RGBA 样本，每通道允许误差 1。还覆盖范围检查、损坏包、状态错误、旧协议和 120 帧循环。云端不模拟真实 Linux 到 iPhone 的 Virtio-GPU 设备链路。

Mac 本地测试可直接在仓库根目录执行以下命令。

```bash
set -eu
d=$(mktemp -d)
cc -std=c11 -O2 ncl-direct/image/ncl_gl.c ncl-direct/image/ncl_demo.c native-metal/GLCheck.c -o "$d/gl"
"$d/gl" "$d/page.bin"
clang++ -std=c++20 native-metal/GLBridgeCheck.cpp -o "$d/decode"
"$d/decode" "$d/page.bin" "$d/gl.bin"
clang++ -std=c++20 native-metal/BridgeCheck.cpp -o "$d/mesh"
"$d/mesh" "$d/scene.bin"
xcrun swiftc -parse-as-library Kernarium/Kernarium/NCLMetalEngine.swift Kernarium/Kernarium/NCLScene.swift Kernarium/Kernarium/NCLGLRenderer.swift native-metal/TriangleCheck.swift -o "$d/check"
"$d/check" "$d/scene.bin" "$d/gl.bin"
```

## 本次构建

[下载第四阶段 ARM64 镜像](https://github.com/NativeCraftLauncherRust/NCL/actions/runs/51920890774/artifacts/17901193564) · [Linux 构建与 Mesa 参考测试](https://github.com/NativeCraftLauncherRust/NCL/actions/runs/51920890774) · [Metal 采样测试](https://github.com/NativeCraftLauncherRust/NCL/actions/runs/51920890792)

镜像对应 d659843 的 ncl-direct，约 350 MiB。该产物 SHA-256 为 e6cb0516fe45e77021c29eae9b8341f9b1d16003e976635987e655b6fb21bc5d。若过期请重新构建，哈希值可能变化。请交付 IPA、设备型号、系统版本、回执统计、真机画面与脱敏日志。
