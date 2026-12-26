# 第二阶段 · Linux → iOS 共享内存测试

请在 Mac 使用 https://github.com/NativeCraftLauncherRust/NCL 的 native-metal 分支，先保留上次成功的工程、签名、设备数据和缓存。本次必须同时更新 Linux 镜像和 Runtime。不能混用 main 的镜像或旧框架。

## 构建

在仓库根目录按 ncl-direct/README.md 与 Kernarium/README.md 准备依赖，执行以下命令。也可用 native-metal 分支本次 ARM64 Linux image 作业生成的 ncl-arm64-base-no-game 替代第一步，解压到 ncl-direct/out。确认镜像和 .sha256 同时更新。

```bash
bash ncl-direct/build.sh
bash Kernarium/scripts/package-ios-frameworks.sh
open Kernarium/Kernarium.xcodeproj
```

核对 PackagedFrom.json，构建签名 IPA。保留原 Bundle ID 和数据盘，勿卸载旧 App。不要开启宿主 JIT，不要加 -NCLMetalTriangle，该参数会绕过 Linux。选择内置 ncl-runtime.erofs 正常冷启动。

## 真机验收

1. 启动器应显示 Microsoft sign-in、Play demo 和 Metal bridge test。点击第三项，无需微软账号或下载游戏。也可在客体以 uml 用户运行 /opt/ncl/ncl-probe。
2. 左上角应显示 Linux → Metal、变化的序号和旋转三角形。120 次提交，每次间隔约 33 ms。停止接收后约 2 秒隐藏。记录 accepted 和 busy，并单独确认实际画面。重复运行，验证第二次仍可绘制。
3. 依次检查 /dev/dri/renderD*、uml 用户 render 组、virtio_gpu、Runtime 和镜像版本。没有节点或无法创建资源时先核对 VirGL 3D 和 DRM 权限。status=0 代表未收到回执，2 代表包不合法，3 代表主线程仍在处理上一个请求。发生错误时保留宿主日志、journalctl -b -u ncl.service 和测试输出。若启动先报 ubda errno=1，检查内置镜像只读修复和框架版本。

## 实现范围

Linux 通过 DRM Virtio-GPU 创建 4096 字节 PIPE_BUFFER，使用 VIRGL_BIND_CUSTOM 固定客体页并用 MAP_SHARED 映射。客体在页首写 64 字节控制包，通过带 fence 的 TRANSFER_TO_HOST_3D 通知宿主。C++ 在现有 backing 的有效期内检查类型、长度、序号、角度和校验字，只将复制出的数值交给 iOS 主线程，再在原页写回状态和序号。客体等待 DRM fence 并以 acquire 读取响应。单生产者，每次只有一个未完成的请求。主线程最多一条待处理消息，忙时返回 3。未识别的传输走原渲染器。

回执仅表示主线程队列接收，不代表 GPU 已完成或画面已显示。此次只传输三角形角度，未传 Minecraft 顶点或纹理，也未替换游戏的 OpenGL 渲染路径。独立测试使用两个进程的 POSIX 共享页，管道只模拟通知和 fence，不覆盖真机 Virtio-GPU 和系统权限。

```bash
clang++ -std=c++20 native-metal/BridgeCheck.cpp -o /tmp/ncl-bridge
/tmp/ncl-bridge
```

## 本次验证记录

[ARM64 Linux 构建](https://github.com/NativeCraftLauncherRust/NCL/actions/runs/51918720422) · [下载匹配 cbc71c9 的镜像](https://github.com/NativeCraftLauncherRust/NCL/actions/runs/51918720422/artifacts/17900541692) · [Metal 测试](https://github.com/NativeCraftLauncherRust/NCL/actions/runs/51918720451)

此镜像的 SHA-256 为 9fd6a4403b50f66c3d79aee95b0538b6c01ab9d60220c6d22b8295c3b219f5ae。产物过期后在 Mac 重新生成即可，新构建的哈希值可能不同。两个系统均通过 10,000 次跨进程往返。未在 iOS 真机验证客体与宿主端到端运行。
