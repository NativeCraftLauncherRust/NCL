# 第七阶段 · Mac 构建与 iPhone 卡顿诊断

从 [native-metal](https://github.com/NativeCraftLauncherRust/NCL/tree/native-metal) 构建。保留原设备数据、签名和存档。宿主 JIT 保持关闭，移除 -NCLMetalTriangle。游戏单独下载。

## 在 Mac 上更新三部分

1. 按 Kernarium/README.md 准备依赖和预编译内核。[下载 ARM64 镜像](https://github.com/NativeCraftLauncherRust/NCL/actions/runs/51928363782/artifacts/17904391649)，将 ncl-runtime.erofs 与其校验文件解压到 ncl-direct/out/。若过期则在仓库根目录执行 bash ncl-direct/build.sh。不能混用旧版镜像、Runtime 和 App。
2. 已发布镜像解压后的 SHA-256 为 145bfd55c3243242031345c786bf7968f301e62dffe7f254cf37ef6d1d62e261。用 shasum -a 256 ncl-direct/out/ncl-runtime.erofs 核对。自行重建的文件使用随附的新校验值。
3. 执行 bash Kernarium/scripts/package-ios-frameworks.sh，核对 PackagedFrom.json。执行 open Kernarium/Kernarium.xcodeproj，清理构建缓存，按原方式签名归档并导出 IPA。保留提交号和 Xcode 日志。

## 真机怎么测

保留 Stats 勾选。先用 OpenGL 测原路径，再重启分别测试 Metal display 和 Metal direct (test)。每次保持相同分辨率、视距、画质、种子与温度条件。用新世界测生成，用同一存档测加载，两者分开记录。主菜单停留 30 秒，进入世界后静止 30 秒再转动视角。各录一小段包含右上角指标的画面。不要上传令牌或游戏文件。

| 指标 | 含义 |
|---|---|
| FPS / gap | 主帧缓冲每秒输出次数和采样期最长间隔，含当前未结束的停顿。屏幕实际刷新率可能更低 |
| CPU | 客体 Java 进程 CPU 时间增量，100% 相当于占用一个核，? 表示不可用 |
| Heap | Java 已用堆与最大堆，单位 MiB，不含 Metal、客体内核或其他进程 |
| JIT | 客体 JVM 累计编译毫秒数。正数说明观测到编译，pending 是计时仍为零，off 是解释模式，? 表示缺少计时。不能据此判断某个方法或宿主 JIT |
| SW / GL | SW 表示识别到 llvmpipe 或 softpipe。GL 表示其他名称，不能证明已启用硬件加速。完整名称见 NCL: GL_RENDERER 日志 |
| loading / world | 从本地世界加载请求到首次进入世界绘制的时间，包含读盘、等待等工作。取消加载可能留下未结束计时 |
| ACK / drop / err | 从启动起的收包数、队列替换及宿主忙丢帧数、传输错误。ACK 不等于已显示。纯 OpenGL 的帧传输计数应为零 |

面板超过 4 秒收不到数据会隐藏。若无面板，核对三个组件版本并查看客体标准错误中的 NCL perf 和 NCL monitor 日志。对比时用相同模式取消 Stats 再测一次，排除监控开销。

## 实现与测试范围

异步队列使用三个独立 GEM 映射，后台线程负责校验、提交与等待回执，满载时替换最旧的未提交帧。监控单独使用一个小映射。直接模式三槽最多约 48 MiB。Metal 按完整内容复用不可变纹理与顶点缓冲，缓存分别按 36 MiB 和 12 MiB 预算淘汰，包含键和资源的估算大小。正在执行的命令仍可能持有已淘汰的资源。

没有取消客体 GL 读回和 CPU 顶点变换。相机移动会降低顶点命中率，缓存无法省去跨端传输。主菜单仍使用原路径或整帧显示。第六阶段的光照与图元限制仍存在。对照测试覆盖 Java 8 编译和解释模式、慢消费者、校验、缓存命中与像素结果，无法替代 iPhone 实测。
