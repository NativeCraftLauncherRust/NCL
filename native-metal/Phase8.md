# NCL 第八阶段 · 主菜单与世界直接绘制

## Mac 构建

检出 [native-metal](https://github.com/NativeCraftLauncherRust/NCL/tree/native-metal)。保留签名与存档，按 Kernarium/README.md 备好内核和依赖。此版本同时修改 Java Agent、Runtime 协议校验和 Metal 着色器，三个组件必须一起更新。

1. [下载 ARM64 客体镜像](https://github.com/NativeCraftLauncherRust/NCL/actions/runs/51929314630/artifacts/17904129897)，解压到 ncl-direct/out/，保留 .sha256 文件。下载产物中的 ncl-runtime.erofs SHA-256 为 d11270de831ac99f304c421abacd0a32d6f09b3dbc2801898176b90a70a0d3cc。过期时在仓库根目录运行 bash ncl-direct/build.sh 自行构建，用新生成的校验文件。
2. 执行 bash Kernarium/scripts/package-ios-frameworks.sh 更新 Runtime，核对 PackagedFrom.json。执行 open Kernarium/Kernarium.xcodeproj，清理旧构建缓存，按原方式签名归档、导出 IPA。保留提交号和构建日志。不要将客户端或凭据打包。
3. 不开启宿主 JIT，移除 -NCLMetalTriangle，冷启动。选 **Metal direct (test)** 并勾选 **Stats**。初次运行单独下载游戏。Metal display 仍是整帧读回对照组。

## 验收顺序

- 在原版 1.16.5 主菜单停留 30 秒。检查左上角 Metal Direct 序号和右上角 ACK 是否递增。确认全景旋转、文字、按钮悬停、设置页、返回菜单与输入位置。只看 ACK 无法确认画面正确。
- 新建世界，观察 loading 与 world。检查地形、实体、HUD、转动视角、暂停、返回标题画面。用同一分辨率和视距对比普通 OpenGL。按 [性能指标说明](Phase7.md) 记录 FPS、gap、CPU、Heap、JIT 和 drop。第七阶段关于主菜单的限制在此版本已更新。
- 日志出现 GL fallback for 30 frames 时记录后面的原因。布局缺失、资源未镜像或超出预算会放弃本帧并在 30 帧后重试。切换时可能短暂缺图或显示上一帧。持续回退时重启选择 OpenGL。回传脱敏日志与实机录屏。

## 数据路径与边界

在原版渲染器外层 a(FJZ)V 开始记录，主菜单和世界共用这一路径。直接模式不再调用 glReadPixels、glGetBufferSubData 或 glGetTexImage 取回游戏画面、顶点或纹理。普通 GL 仍保留资源上传与状态管理，绘制时仍查询矩阵、颜色、绑定等 GL 状态。固定功能矩阵按列发送，Metal 顶点着色器执行投影矩阵乘以模型视图矩阵变换后的顶点，并转换深度范围。

客体保留最多 96 MiB 的上传副本（只计有效载荷）。支持原版基础层 VBO、二维纹理和局部更新。GPU 内复制会使目标副本失效。菜单全景单面最长边限制为 512，文字和按钮不套用该缩放。单帧传输预算仍约 16 MiB，跨端仍要发送数据。复杂光照、离屏渲染和非标准资源包不保证兼容。未验证真机性能提升。

## 可选离线插桩检查

用 Java 8 JDK 和独立安装的原版客户端执行。CP 为 ncl-agent.jar、asm.jar 与 LWJGL 依赖组成的类路径，CLIENT 为本地 1.16.5 客户端 JAR（SHA-1 为 37fd3c903861eeff3bc24b71eed48f828b5269c8）。检查只读取本地文件，不运行游戏。

    javac -cp "$CP" -d "$TMPDIR" native-metal/VerifyHooks.java
    java -cp "$TMPDIR:$CP" VerifyHooks "$CLIENT"
