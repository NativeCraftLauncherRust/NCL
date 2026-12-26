# NCL 第六阶段 · 1.16.5 直接绘制实验

## Mac 构建

检出 [native-metal](https://github.com/NativeCraftLauncherRust/NCL/tree/native-metal)。保留签名和存档。按 Kernarium/README.md 备好内核和依赖。[下载本次 ARM64 镜像](https://github.com/NativeCraftLauncherRust/NCL/actions/runs/51925147924/artifacts/17902997250)，将镜像和校验文件解压到 ncl-direct/out/。ncl-runtime.erofs 的 SHA-256 为

    bd738a27552fb24e150c536545589174c8976a9bf65e57ec430c74b547d25541

产物过期可在仓库根目录运行 bash ncl-direct/build.sh 重建。同步更新 Runtime 和 App，禁止混用第五阶段镜像。执行以下命令，然后在 Xcode 里归档、签名、导出 IPA。

    bash Kernarium/scripts/package-ios-frameworks.sh
    open Kernarium/Kernarium.xcodeproj

## iPhone 验收

关闭宿主 JIT，取消 -NCLMetalTriangle。启动后先选 OpenGL 建立基线。重启后选 **Metal direct (test)**，通过 Play demo 或 Microsoft sign-in 进入原版世界。首次需要单独下载游戏。Metal display 是第五阶段整帧显示。不要用 OpenGL → Metal 测试按钮代替游戏验收。

1. 菜单可能仅显示 Metal。进入世界后应显示 **Metal Direct** 和递增序号。在日志查找 NCL: direct Metal VBO= 和 client=，记录 textures、omitted 和 direct disabled。VBO 与 client 是两种缓冲来源，计数无法单独证明区块或实体正确显示。
2. 先用 854×480、低视距、快速画质测试。确认地形、树叶透明边缘、动物、手持物、HUD、暂停菜单和转动视角。对比同一存档、同一视角的帧率及内存，记录缺失画面和回退。退出世界检查菜单恢复。若黑屏，请重启选 OpenGL 并提供脱敏日志。
3. 若启动时仍报 ubda errno = 1，保留 iOS 崩溃报告及镜像路径日志。这发生在运行游戏之前。

## 路径与限制

Java Agent 在 dzz 的世界渲染入口开始记录，替换 dfp 的 VBO 和 dfi 的客户端数组绘制，在 deg 主帧输出前提交。命中主帧缓冲的固定功能三角形、四边形直接生成带裁剪坐标、RGBA、UV 和纹理的绘制包。Metal 完成光栅化、深度测试、基础混合与透明裁剪。已接管的调用不再执行 Linux glDrawArrays，也不使用第五阶段的整帧读回。

仍依赖 Linux GL 上下文、矩阵、VBO 和纹理读回。纹理仅在帧内复用。每帧约 16 MiB、1024 批、单纹理最大 2048×2048。超出预算或布局不兼容会停用直接路径，切换帧可能不完整。未接管的线条、其他图元、离屏通道不会自动合入 Metal。多纹理光照、雾、特殊混合和后处理仍不完整。不能据此推断真机性能提升或完整替代 Mesa。

