# 2048 双生 · 原生 Android 版

一个**不套 WebView**的 2048：纯 Java + 自绘 Canvas，单 Activity，两套皮肤（鸿蒙风 / 液态玻璃苹果风），
玻璃浓度与背景色随时可调。安装包约 100 KB，最低 Android 6.0（API 23）。

| 鸿蒙风格 | 液态玻璃 |
| --- | --- |
| ![鸿蒙](native/shots/app-hos.png) | ![玻璃](native/shots/app-glass.png) |

| 设置（换肤 / 背景 / 玻璃浓度） | 统计（步数、最大块、用时、曲线） |
| --- | --- |
| ![设置](native/shots/app-settings.png) | ![统计](native/shots/app-stats.png) |

| 深色背景（自动换浅色字） | 5×5 |
| --- | --- |
| ![深色](native/shots/app-glass-dark.png) | ![5x5](native/shots/app-5x5.png) |

> 以上六张图是**由本工程的 Activity 真实渲染**出来的（Robolectric 原生图形后端把 View 树画成 PNG），
> 不是设计稿，也不是网页截图。

## 功能

- **两套皮肤**：鸿蒙（纯色卡片 + `#0A59F7` 蓝）与液态玻璃（半透明卡片、糖果色方块、背景光斑）。
- **玻璃浓度**：0–100% 实时滑动，卡片与棋盘一起变，拖动过程中就能看到效果。
- **背景色**：7 个预设（跟随主题 / 雾白 / 暖沙 / 薄荷 / 瓷蓝 / 樱粉 / 深夜），深色背景自动切浅色文字。
- **统计**：步数、最大块、用时、分数曲线、历史对局（最近 10 局）。
- **尺寸与目标**：3×3 / 4×4 / 5×5；目标 512 / 1024 / 2048 / 4096 / 8192。
- **每日挑战**：按日期做种子的 `mulberry32` 式随机，同一天所有人同一套出块；当日不可撤销。
- **AI 演示**：expectimax（2–4 层迭代加深 + 空格抽样），搜索在后台线程，主线程不掉帧；每步间隔 60–600 ms 可调。
- **轻玩法**：撤销次数（禁用 / 3 / 5 / 无限）、连击倍率（连续有合并累加，最高 ×2.0，空推清零）。
- **手感**：110 ms 位移动画 + 合并淡出 + 新块弹入；方向键 / WASD / 滑动；震动与提示音可关。
- **适配**：方形棋盘 + 按真实可用宽度二次校正，分屏 / 折叠屏 / 平板不溢出；设置页显示实测刷新率。

## 构建

```bash
cd native
export ANDROID_SDK=$HOME/Android/Sdk     # 需要 build-tools 34.0.0 + platforms/android-34
./build.sh                                # 产出 2048-dual-v2.0.0.apk
```

aapt2 → javac → d8 → zip → zipalign → apksigner 的手工流水线，不依赖 Gradle。
默认用 `~/.android/debug.keystore`（不存在会自动生成），可用 `KEYSTORE` / `KS_PASS` / `KS_ALIAS` 覆盖。

## 测试

```bash
cd native/uitest && gradle test
```

`SmokeTest` 在 Robolectric 的 Android 13 运行时里真正启动 Activity：跑 160 次移动、打开全部四个面板、
换肤、改玻璃浓度、切深色背景、撤销、重开、AI 跑 1.2 秒后销毁，全程无异常。
`ScreenshotTest` 负责出上面那几张图。详见 `native/uitest/README.md`。

## 和上一版（WebView 壳）的区别

| | v1.x（WebView） | v2.0（本工程） |
| --- | --- | --- |
| 渲染 | H5 + WebView，依赖系统内核版本 | 原生 Canvas，无 WebView |
| 体积 | 133 KB | 99 KB |
| 打不开的风险 | 旧内核不认 `inset`/`dvh`/`color-mix` 会白屏 | 无 JS / 内核依赖 |
| 玻璃 | `backdrop-filter` 真模糊 | 半透明 + 描边 + 背景光斑近似（见下） |

## 已知差异（不吹牛版）

1. **没有实时高斯模糊**。Android 12 以下没有便宜的 `RenderEffect`，这里用「半透明卡片 + 1px 高光描边 + 背景彩色光斑」近似，
   观感接近但不是像素级 blur；v1 网页版靠 `backdrop-filter`，模糊这一项网页版更"真"。
2. **只在 JVM 的 Android 运行时验证过**（Robolectric + 真实 View 绘制），没有在真机上跑过；
   APK 用调试证书签名，能直接装，上架需换正式 keystore。
3. 每日挑战的"同一天所有人同一局"依赖设备日期正确；改系统时间会影响当天种子。

## 仓库结构

```
native/              原生工程（本版交付物）
  src/com/doubao/g2048/   Engine / Ai / Theme / BoardView / Widgets / MainActivity
  res/  AndroidManifest.xml  build.sh
  shots/              真实渲染截图
  uitest/             Robolectric 冒烟测试 + 截图测试
  release/            已编译的 APK
legacy-webview/      v1.x 的 WebView 版本（H5 + Java 壳），仅作存档
```

## 版本

- **v2.0.1**（2026-12-26）截图为真实渲染补深色与 5×5；分段控件加轨道、色板加描边、加分飘字限定在棋盘内、深色底方块与文字重调。
- v2.0.0（2026-12-26）原生重写：纯 Java 自绘、双皮肤、玻璃浓度 / 背景色实时可调、统计曲线、每日挑战、expectimax AI、撤销与倍率、3/4/5 尺寸与自定义目标。
- v1.0.1 / v1.0.0 WebView 版本，已归档到 `legacy-webview/`。
