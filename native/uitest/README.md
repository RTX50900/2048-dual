# 冒烟测试 / 截图

在 JVM 上用 Robolectric 真正启动 `MainActivity`，不是静态检查：

- `SmokeTest`：启动 → 160 次方向键 → 打开统计/每日/AI/设置 → 换肤、调玻璃浓度、换深色背景 → 撤销、新游戏 → AI 跑 1.2 秒 → 正常销毁，全程不抛异常。
- `ScreenshotTest`：以 xxhdpi、411×891dp 的规格把真实 View 树画成 PNG（`native/shots/`）。

```bash
cd native/uitest
./gradlew test          # 或本机 gradle test
```

依赖说明：Robolectric 4.11 需要一个 `androidx.test:monitor` 的 classes.jar（AAR 里的），
本项目把它放在 `libs/monitor.jar`；如果缺失，用下面的命令补：

```bash
curl -L -o /tmp/monitor.aar https://dl.google.com/dl/android/maven2/androidx/test/monitor/1.6.1/monitor-1.6.1.aar
unzip -o /tmp/monitor.aar classes.jar -d /tmp/monitor && cp /tmp/monitor/classes.jar libs/monitor.jar
```
