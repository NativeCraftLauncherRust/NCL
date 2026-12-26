[第九阶段 Metal only 无上下文后端与真机验收](Phase9.md)

[第八阶段 主菜单、上传缓存和 GPU 矩阵验收](Phase8.md)

[第七阶段 JVM 诊断、异步传输与 Metal 缓存验收](Phase7.md)

[第六阶段 1.16.5 直接绘制与真机验收](Phase6.md)

[第五阶段 Minecraft 1.16.5 主帧缓冲接入 Metal 与真机验收](Phase5.md)

[第四阶段 OpenGL 接口、构建与真机验收](OpenGL.md)

# NCL · 第三阶段原生 Metal 测试与 Mac 构建交接

使用 [native-metal 分支](https://github.com/NativeCraftLauncherRust/NCL/tree/native-metal)。本阶段用 Linux 测试程序发送真实网格和纹理，尚未接入 Minecraft 绘制调用。普通游戏仍走原有图形路径。

## 构建和真机验收

1. 保留原工程、设备数据和签名。必须同时更新系统镜像、Runtime 和 iOS 应用。用新分支的 ARM64 Linux image 作业产物解压到 ncl-direct/out/，或在 Mac 仓库根目录执行 bash ncl-direct/build.sh 重新构建。不要使用第二阶段镜像。
2. 按 Kernarium/README.md 备齐依赖，执行 bash Kernarium/scripts/package-ios-frameworks.sh。检查 PackagedFrom.json，打开 Kernarium/Kernarium.xcodeproj，重新归档和签名。
3. 独立验收时在 Xcode 启动参数加入 -NCLMetalTriangle，跳过 Linux。也可从 Diagnostics → Native Metal Triangle 进入。选 Texture + depth，暂停旋转后切换 Depth test。开启时薄荷绿与金色棋盘盖住紫红棋盘，关闭时紫红棋盘盖住前者。旋转屏幕测试深度附件的尺寸更新。切回 Triangle 检查旧模式。
4. 端到端验收时取消 -NCLMetalTriangle，关闭宿主 JIT，冷启动内置 Linux。在启动页点击 Texture + depth test，无需登录或下载游戏。应在左上角看到带序号的旋转双层棋盘，约 4 秒后停止，约 2 秒后隐藏。也可在客体用 uml 用户运行 /opt/ncl/ncl-probe --mesh。记录 accepted、busy 与实际画面，重新测试旧版 Metal bridge test。
5. 若没有第四个按钮，检查镜像版本。若返回 status=0，检查 Runtime 是否嵌入了本分支构建和 /dev/dri/renderD*。status=2 表示数据不合法或宿主版本不匹配。status=3 表示宿主忙。回执不代表已显示。交付 IPA 和脱敏的真机结果，不要上传游戏文件或凭据。

## Mac 独立测试

无需游戏、签名或 Linux 镜像。以下步骤从客体 C 代码生成二进制场景，执行接收端校验，再读取同一份数据进行 Metal 像素测试。

```bash
set -eu
d=$(mktemp -d)
clang++ -std=c++20 -Wall -Wextra -Werror native-metal/BridgeCheck.cpp -o "$d/bridge"
"$d/bridge" "$d/scene.bin"
xcrun swiftc -parse-as-library Kernarium/Kernarium/NCLMetalEngine.swift \
  Kernarium/Kernarium/NCLScene.swift Kernarium/Kernarium/NCLGLRenderer.swift native-metal/TriangleCheck.swift -o "$d/metal"
"$d/metal" "$d/scene.bin"
```

退出码 77 表示无 Metal 设备。成功时需看到 10,000 次跨进程往返、贴图与深度 ON/OFF/ON、非法索引拒绝和三角形像素测试通过。该测试使用共享内存及模拟通知，不验证实际 iPhone 上的 DRM 和 Virtio-GPU 通道。

## 协议与范围

- 复用 [第二阶段共享页](SharedMemory.md)。版本 1 的 64 字节控制包保持兼容。版本 2 每次传 512 字节，包含 64 字节控制头和固定 448 字节场景。单生产者，每次一个未完成请求。
- 场景为小端序。偏移 0 存放顶点数、索引数、宽、高四个 UInt16。偏移 8 为 8 个紧密排列的 Float32 xyzuv，偏移 168 为 12 个 UInt16 索引，偏移 192 为 8×8 RGBA8 纹理。宿主复制快照，验证载荷校验字、范围、有限浮点及索引。校验字只用于发现误传。
- Metal 缓存相同场景的顶点、索引和纹理资源。每帧清空 Depth32Float，使用 less 比较和深度写入，先绘制近层再绘制远层。固定测试场景不支持任意尺寸纹理、区块网格流或完整 OpenGL API。
