# 第九阶段 · Metal only 无 OpenGL 上下文实验

## Mac 构建

使用 [native-metal 分支](https://github.com/NativeCraftLauncherRust/NCL/tree/native-metal)，保留设备签名、存档和旧 IPA。先按 Kernarium/README.md 备好预编译内核和构建依赖。客体 Agent、Runtime 命令校验和 iOS 着色器都已修改，三者需要同步更新。

1. [下载本次 ARM64 客体镜像](https://github.com/NativeCraftLauncherRust/NCL/actions/runs/51930640368/artifacts/17904374282)。把 ncl-runtime.erofs 和校验文件解压至 ncl-direct/out/。下载的镜像解压后 SHA-256 为 5f984bac66c65770e35afcf1478ce66ed5ea02ce73346f03c315c33161ff52f3。若产物过期，在仓库根目录执行 bash ncl-direct/build.sh，用本次生成的校验值。
2. 从同一份源码执行 bash Kernarium/scripts/package-ios-frameworks.sh，核对 PackagedFrom.json，再执行 open Kernarium/Kernarium.xcodeproj。清理旧构建缓存，重新签名、归档并导出 IPA。不要加入游戏客户端、资源或账号数据。
3. 关闭 iOS 宿主 JIT，取消 -NCLMetalTriangle。冷启动后选 **Metal only (test)**，勾选 **Stats**。默认选中的 OpenGL 与 Metal direct 均不会启用本阶段后端。选择 Play demo 或 Microsoft sign-in，游戏资源按需独立下载。

## 真机验收

- 在客体标准错误中查找 NCL Metal only: GLFW_NO_API backend installed 和 NCL: GL_RENDERER=NCL Metal only。该名称来自桥接程序，仅用于识别模式。右上角 Stats 应显示 Metal only，ACK 应递增。左上角显示的是共享的 Metal Direct 绘制序号。
- 若有客体终端，在游戏运行时执行以下命令检查 **Java 进程** 的映射。先核对进程号，避免把合成器或测试程序当成游戏。没有输出且 maps 可读时，表示采样时没有发现这些 GL 驱动。不能仅凭此判断画面完整。

      for p in /proc/[0-9]*; do
          [ "$(cat "$p/comm" 2>/dev/null)" = java ] || continue
          echo "$p"
          grep -E 'liblwjgl_opengl|libGL(X|dispatch)?[.]so|libEGL|_dri[.]so' "$p/maps"
      done

- 检查首次启动、主菜单背景与文字、按钮、创建世界、地形、实体、背包、暂停、返回菜单。用相同分辨率与视距对比 Metal direct。记录相同场景的 FPS、gap、CPU、堆占用、ACK 和 drop。提交脱敏日志、录屏、设备型号与构建提交。
- 黑屏或缺图时收集 NCL Metal only: unsupported、omitted、Metal transfer unavailable 以及游戏日志。该模式没有 Linux GL 回退，受影响的绘制可能缺失。退出并重启选回 Metal direct 或 OpenGL，无需卸载或删除存档。

## 实现范围

仅适配原版 Java 1.16.5。GLFW 使用 GLFW_NO_API 建窗处理输入。Java Agent 重定向固定功能矩阵、顶点布局、纹理单元、缓冲区和帧缓冲状态。上传的基础层纹理、局部更新与 VBO 保留在客体内存，通过共享命令和 iOS Metal 缓存绘制。游戏类路径排除 lwjgl-opengl 的 ARM64 原生库，保留 Java 类型声明供原版签名解析。系统镜像仍包含其他模式和桌面组件使用的 GL 依赖。

只支持主目标上的部分固定功能绘制。未实现的调用会被跳过或返回不支持的结果，首次遇到时记录日志。GLSL 着色器、复杂混合、离屏后处理、雾和光照、读回截图等功能仍不完整，可能导致缺图或加载失败。单帧约 16 MiB，单张纹理上限 2048×2048。尚未在 iPhone 上验证完整游戏或性能提升。

## 测试边界

ARM64 工作流用独立窗口夹具和测试数据，在 Xvfb 下断言无 GL 上下文，检查进程映射、上传、状态和绘制包。macOS 工作流使用合成输入执行 Metal 像素测试。两者都不运行完整 Minecraft。

可在 Mac 用 Java 8 JDK 离线扫描单独安装的原版 JAR。CP 包含本版 ncl-agent.jar、asm.jar 及 LWJGL Java 依赖，CLIENT 指向 SHA-1 为 37fd3c903861eeff3bc24b71eed48f828b5269c8 的原版客户端。

    javac -cp "$CP" -d "$TMPDIR" native-metal/VerifyNoGL.java
    java -cp "$TMPDIR:$CP" VerifyNoGL "$CLIENT"

扫描会检查转换后的直接调用并列出未支持项，无法覆盖反射、外部模组及运行时行为。
