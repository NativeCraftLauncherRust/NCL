# NCL 原生 Metal 第一阶段

此原型在 Apple 宿主直接用 Metal 绘制，尚未连接 Minecraft、Linux 或 LWJGL。正常启动和游戏图形路径保持原样。

## 真机

- 在 Kernarium 设置页打开 Diagnostics → Native Metal Triangle。返回即可关闭。此方式可能有正在运行的客体。
- 独立测试时，在 Xcode 的 Kernarium Scheme → Run → Arguments Passed On Launch 添加 -NCLMetalTriangle。启动后跳过 ContentView 和客体启动。取消参数恢复正常启动。构建完整 App 仍需按 ncl-direct/README.md 准备内置系统镜像和 Runtime。
- 预期看到循环旋转的红绿蓝三角形和设备名称。Pause / Resume 可暂停和继续。横竖屏切换时应保持比例。5 pixel checks passed 表示离屏纹理采样通过，仍需肉眼确认屏幕显示。

## Mac 独立运行

在仓库根目录执行以下命令，无需打包 IPA 或启动虚拟机。

```bash
xcrun swiftc -parse-as-library Kernarium/Kernarium/NCLMetalEngine.swift native-metal/TriangleCheck.swift -o /tmp/ncl-triangle
/tmp/ncl-triangle
```

退出码 0 表示 GPU 真实绘制后，背景、中心和三处顶点附近的 BGRA 颜色通过检查。77 表示没有 Metal 设备，其他非零值表示失败。GitHub Actions 对无 GPU 的环境报告跳过。

## 范围

MTKView 与 128×128 离屏测试使用相同的 Metal 管线、顶点缓冲和编码方法。每帧直接提交到 drawable，仅自检时同步读回。着色器来自应用内固定的 MSL 字符串，首次建立管线时编译。没有引入 CPU JIT、OpenGL 或 Vulkan 依赖。下一阶段再接入客体命令传输。
