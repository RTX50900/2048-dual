# 2048 双生 · 2048 Dual

一个纯本地的 Android 2048 游戏，同一套代码里装了两套皮肤：**鸿蒙风格**与**液态玻璃（苹果风）**，可随时切换，玻璃浓度也能实时拖动调节。

- 安装包：[Releases](../../releases) 里的 `2048-dual.apk`（约 126 KB，minSdk 23 / Android 6.0+）
- 无网络权限、无账号、无广告、无统计上报，所有数据只存在手机本地

![液态玻璃主题](docs/shot-glass.png)

## 功能

| 模块 | 说明 |
| --- | --- |
| 双主题 | 鸿蒙风格（纯色、克制、深蓝高光）/ 液态玻璃（磨砂、糖果色方块、柔和反光），切换保留棋局 |
| 玻璃浓度 | 设置里 0–100% 实时调节，同步驱动青音液态玻璃组件的磨砂强度 |
| 尺寸变体 | 3×3 / 4×4 / 5×5，切换即开新局 |
| 目标值 | 512 / 1024 / 2048 / 4096 / 8192 与自定义输入 |
| 统计面板 | 步数、最大块、用时、本局分数曲线（Canvas）、历史对局记录 |
| 每日挑战 | 按日期生成固定随机种子，同一天所有人同一局；每日不可撤销，成绩单独记录 |
| AI 演示 | expectimax（期望最大化）自动打，迭代加深 + 概率采样，界面显示实时前瞻深度 |
| 轻玩法 | 撤销次数限制（禁用 / 3 次 / 5 次 / 无限）、连击分数倍率（最高 ×2.0）、音效与震动 |
| 适配 | 手机竖屏、横屏双栏、平板居中；`rAF` 驱动动画，跟随屏幕刷新率（设置里显示实测 Hz） |

## 截图

| 鸿蒙风格 | 统计面板 | 5×5 |
| --- | --- | --- |
| ![鸿蒙](docs/shot-hos.png) | ![统计](docs/shot-stats.png) | ![5x5](docs/shot-5x5.png) |

## 排错

如果装上后打不开，App 现在会把原因直接显示在屏幕上（黑底白字）：

- **黑底白字的错误页**：说明网页层没起来，页面上会写出错的文件、行号和 WebView 版本，截图就能定位；
- **只有启动图不动**：6 秒后启动图会自动撤掉，露出下面的页面或错误信息；
- **系统直接闪退**：说明是原生层的问题，重装 1.0.1 后再试，异常会被接住并显示堆栈。

1.0.1 针对「打不开」做了三件事：兼容旧内核（去掉 `inset` / `aspect-ratio` / `dvh` / `color-mix` 这些新特性依赖）、原生层全链路 try-catch + 错误页、启动页改为原生图片而不是主题里的 layer-list 位图。

## 安装

1. 打开 [Releases](../../releases)，下载 `2048-dual.apk`；
2. 手机上允许「安装未知来源应用」后安装；
3. 首次启动约 1 秒进入游戏。

APK 使用调试证书签名，可直接安装；若日后需要上架商店，请用 `build.sh` 里的 `apksigner` 换成自己的正式 keystore。

## 构建

不依赖 Gradle，一条命令出包：

```bash
# 需要 JDK 17 与 Android SDK（build-tools 34.0.0、platforms/android-34）
export ANDROID_SDK=/path/to/Android/Sdk
export JAVA_HOME=/path/to/jdk17
./build.sh          # 产物：build/2048-dual.apk
```

脚本流程：`aapt2 compile` → `aapt2 link`（含 assets）→ `javac` → `d8` → 装 dex → `zipalign` → `apksigner`。

## 结构

```
www/                 前端（WebView 里跑）
  index.html         单页结构：棋盘、工具条、5 个底部面板
  app.css            双主题变量、方块色阶、响应式与暗色
  app.js             UI 逻辑、主题挂载、统计曲线、AI 循环、手势
  engine.js          通用内核：尺寸/目标/每日种子/撤销/倍率/存档
  ai.js              expectimax
  glass.css core.js button.js tabs.js track.js switch.js   青音液态玻璃 2.0.0
android/             Java 壳
  AndroidManifest.xml
  java/com/doubao/g2048/MainActivity.java   WebView + JS 桥（震动/刷新率/系统栏配色）
  res/               图标、启动页、主题
build.sh             手工构建脚本
```

## 技术说明

- **为什么不写原生 Compose**：棋盘逻辑、双主题 CSS、青音玻璃都已经在 Web 端验证过，WebView 壳能原样复用，包体只有 126 KB；`rAF` 动画天然跟随屏幕刷新率。
- **数据存储**：`localStorage`，命名空间 `g2048.app.`，键为 `prefs / state / best / history / daily`。
- **撤销语义**：每日挑战不可撤销；经典/自由模式按设置次数扣除，棋盘状态整份快照入栈。
- **倍率语义**：连续「有合并」的步数累积倍率 `1 + 0.2 × min(combo, 5)`，上限 ×2.0，空推一步清零；只影响得分，不影响棋盘。
- **每日种子**：`hashStr(YYYY-MM-DD)` + `mulberry32`，保证同一天同一天所有人的出块序列一致。

## 许可

代码可自由使用与修改；青音液态玻璃（qyin-liquid-glass）遵循其自身许可。