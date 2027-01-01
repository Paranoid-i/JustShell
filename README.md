<p align="center">
  <img src="docs/screenshots/icon.png" width="112" alt="Just Shell icon">
</p>

<h1 align="center">Just Shell</h1>

<p align="center"><b>给截图套上真实设备外壳的离线 Android 工具。</b></p>

<p align="center">  
把手机 / 平板截图一键合成为带真实机身边框与可调留白的展示图，保存到相册或直接分享给好友。
</p>

<p align="center"><code>3.1.2</code> · <code>versionCode 105</code> · Android 5.0+（API 21） · 约 3.8MB · 无广告 · 无联网权限</p>

<p align="center">
  <a href="https://github.com/Paranoid-i/JustShell/releases/latest">
    <img src="https://img.shields.io/badge/Download-JustShell%203.1.2-3B82F6?style=for-the-badge&logo=android&logoColor=white" alt="Download APK">
  </a>
  <a href="https://github.com/Paranoid-i/JustShell/blob/main/LICENSE">
    <img src="https://img.shields.io/badge/License-MIT-111827?style=for-the-badge" alt="License: MIT">
  </a>
</p>

<p align="center">
  <img src="docs/screenshots/demo_portrait.jpg" width="560" alt="竖屏套壳成品">
</p>

<p align="center">
  <img src="docs/screenshots/demo_landscape.jpg" width="760" alt="横屏套壳成品">
</p>

## 特性

- **6 款可选机型模板**：OPPO Pad mini、Xiaomi 17、Xiaomi 18 Pro、Xiaomi 15 Ultra、vivo S30 Pro mini、Xiaomi Pad 7 Ultra。
- **自动适配**：自动识别本机机型与截图比例，横竖屏均可套壳；导入后自动切换对应模板；Xiaomi 18 Pro 背屏按设备机型与 909×596（≈1.525）横向屏幕比例自动匹配，不新增菜单选项，并优先避免与 3:2 平板冲突。
- **精细合成**：按机型 R 角、挖孔、刘海与机身轮廓裁切，保留摄像头与镜头细节；Pad 7 Ultra 刘海矢量平滑重绘。
- **三种留白底色**：智能取色（从截图边缘延伸柔和渐变）、纯白、纯黑；导出时可选择留白大小。
- **高倍清晰导出**：按输入截图分辨率同步放大渲染，高倍缩放导出无损 PNG，文字不压缩发虚。
- **保存与分享**：一键保存到相册；应用内直接分享给微信好友，支持小米互传 / OPPO 互传等局域网互传；也可从相册 / 其他 App 分享图片到 Just Shell，自动套壳并拉起分享面板。
- **3.0 AGSL 光学玻璃界面**：暗色采用统一 Dark Optical Glass（`#161B24` 55%~68% 暗透底 + 20dp 背景模糊 + 0.75dp 菲涅尔细边 35%/5%/15%），浅色采用轻透冷白玻璃；导入截图后底部工具栏悬浮在预览取色环境光晕上并被真实模糊/折射。机型弹窗采用 30dp 窗后模糊 + 深灰蓝微透面板与 16dp 投影。
- **按压微动效**：所有玻璃按钮、留白圆钮、机型胶囊与菜单选项按下立即缩小并提亮描边，抬起过冲回弹。
- **完全离线**：未申请 `INTERNET` 权限，图片只在本地处理。

## 下载与安装

1. 前往 [Releases](../../releases/latest) 下载最新 `JustShell.apk`（当前为 `3.1.2`，`versionCode 105`）。
2. 在 Android 设备上允许安装未知来源应用后安装。
3. 首次打开默认进入工作台；点击右上角机型胶囊可切换设备外壳，点击「选择截图」导入图片。

> 系统要求：Android 5.0（API 21）及以上。Android 13（API 33）及以上启用 AGSL 玻璃渲染；
> 低版本、无硬件加速或 shader 不可用时自动使用软件缓存玻璃回退，功能不受影响。

校验值（3.1.2 APK）：

```text
SHA-256  d06b9a915560c2c41eab14aa695db31e64fc2363204da506cb6bf3a90e942bee
Size     3,865,168 bytes
```

## 使用方法

1. **选择截图**：点击底部「选择截图」或中央占位区，从系统相册选择一张截图；从其他 App 分享图片到 Just Shell 也会直接进入套壳流程。
2. **选择机型**：顶栏右侧点击机型名称展开列表；应用会按截屏比例自动推荐，也可手动切换。
3. **调整留白**：点击底部圆钮在三态间切换——智能取色 / 纯白 / 纯黑。
4. **保存或分享**：点击「保存到相册」导出；点击圆形分享按钮直接拉起系统分享面板，可选微信好友或局域网互传。
5. **深浅色**：跟随系统深浅色自动切换界面与玻璃材质。

## 支持机型

| 机型 | 模板 | 说明 |
| --- | --- | --- |
| OPPO Pad mini | 平板横 / 竖屏 | 圆角与屏幕孔适配，柔白环境投影 |
| Xiaomi 17 | 手机 | 居中挖孔，支持白 / 黑两套壳色外观 |
| Xiaomi 18 Pro | 手机 | 居中挖孔，白 / 黑模板；自动识别背屏比例时可套用 1:1 正方形白色背面 + 909×596 横向背屏壳（底部与图片齐平、背屏+Logo 视觉区块居中，双摄压在屏幕上、不随横图旋转机身） |
| Xiaomi 15 Ultra | 手机 | 居中挖孔，白 / 黑模板 |
| vivo S30 Pro mini | 手机 | 居中挖孔，按真机比例对齐 |
| Xiaomi Pad 7 Ultra | 平板横 / 竖屏 | 刘海区域平滑重绘，屏幕孔连通域蒙版与内侧抗锯齿处理 |

## 构建

项目刻意不依赖 Gradle、AndroidX 或任何第三方运行时库，使用 Android SDK 自带命令行工具即可构建。

### 环境要求

- Linux / macOS，Bash、`zip`、JDK 11+
- Android SDK Build-Tools（包含 `aapt2`、`d8`、`zipalign`、`apksigner`）
- Android 35 的 `android.jar`
- 仓库自带 `tools/ecj.jar`（Eclipse ECJ 编译器，用于 `-source 8 -target 8` 编译）

### 构建命令

```bash
export ANDROID_HOME=/path/to/android-sdk
export BUILD_TOOLS="$ANDROID_HOME/build-tools/34.0.0"
export ANDROID_JAR="$ANDROID_HOME/platforms/android-35/android.jar"

bash build.sh
# 输出: JustShell.apk
```

默认会读取环境变量 `KEYSTORE`、`KS_PASS`、`KEY_ALIAS`、`KEY_PASS`；若未提供则自动生成
`keystore/release.jks` 本地测试签名（密码默认 `justshell`）。发布正式版本时请使用自己的签名并妥善保管，
**不要**把正式 keystore 提交到仓库。本项目 `build.sh` 也兼容当前仓库使用的自定义目录参数
`BUILD_TOOLS=.../bt/android-14` 与 `ANDROID_JAR=.../pf/android-35/android.jar`。

## 项目结构

```text
.
├── app/src/main/
│   ├── AndroidManifest.xml
│   ├── java/com/shell/padmini/
│   │   ├── MainActivity.java          主界面、布局、保存 / 分享流程
│   │   ├── ShellComposer.java         6 可选机型套壳合成核心（含自动背屏识别）
│   │   ├── GlassSpec.java             3.0 玻璃材质参数（颜色 / 模糊 / 折射 / 柔光）
│   │   ├── GlassBackdrop.java         工作台背景底图与控件裁剪采样
│   │   ├── AgslGlass.java             API 33+ AGSL RuntimeShader 渲染器
│   │   ├── GlassDrawable.java         玻璃 Drawable（AGSL 优先 + 软件回退）
│   │   ├── GlassButtonView.java       自绘玻璃胶囊 / 圆形按钮
│   │   ├── DevicePlaceholderView.java 空状态占位
│   │   ├── MockupPreviewView.java     样机预览
│   │   ├── WorkbenchLayout.java       工作台背景（渐变光晕 + 点阵）
│   │   ├── ImageDecoder.java          图片方向与分辨率处理
│   │   ├── ShareFileProvider.java     分享临时文件 Provider
│   │   ├── ShareRelayActivity.java    外部分享静默中转
│   │   ├── LauncherActivity.java      桌面启动入口
│   │   └── LinearIcons.java           线性图标绘制
│   └── res/                           图标、样式与各机型透明壳素材
├── docs/                              截图与开发记录
├── tools/ecj.jar                      ECJ 编译器
├── build.sh                           无 Gradle 构建脚本
├── LICENSE
└── NOTICE.md
```

## 3.0 技术说明：AGSL 柔光 / 折射玻璃

3.0 系列把原来依赖局部软件位图与少量系统模糊的界面材质，统一改为应用层 AGSL 渲染；3.0.4 起收敛为「极暗通透底 + 0.75dp 菲涅尔细边 + 可见折射背景」的统一光学玻璃规范：

- **`GlassSpec`**：按深 / 浅色、普通 / 主按钮 / 选中 / 浮层面板 / 禁用、按压态生成统一材质参数
  （低透明基底、对角菲涅尔描边三段透明度、暗蓝环境光、按压提亮、模糊半径、折射强度与倒角宽度）。
- **`GlassBackdrop`**：以 1/3 分辨率缓存玻璃采样底图，包含工作台背景、中央舞台（预览卡片 / 占位样机）
  以及底部可见的低透明环境色晕；每个玻璃控件按其在屏幕上的位置裁出一张带安全边距的小采样图，
  不创建全屏大图，也不会把按钮自身内容采样进去形成“自折射”。
- **`AgslGlass`**：通过 `RuntimeShader` 编译 AGSL 着色器，在 `main(float2 fragCoord)` 中完成：
  1. 圆角矩形 SDF 与 1px 抗锯齿覆盖率；
  2. 边缘折射：按到边缘的距离计算透镜权重，沿法线向外偏移采样坐标；
  3. 17 点双环模糊采样背景；
  4. 叠加暗色 White 6%~10% 低透明基底、极微弱冷灰蓝渐变与底部环境蓝光；
  5. 0.75dp 菲涅尔细描边（左上 White 35% → 中段 5% → 右下 15%）与克制的按压提亮；
  6. 暗色模式对高亮背景做亮度自适应压暗，避免白色留白截图导致白字难读；
  7. 按压时整面微亮、描边增强；按钮同步做 0.94~0.97 的按下缩放与过冲回弹。
- **`GlassDrawable`**：API 33+ 且硬件加速时优先走 AGSL；否则回退到原软件缓存磨砂玻璃。
  机型弹窗是独立 `PopupWindow`，3.0.2 起改为「窗后模糊 + 半透明磨砂底」：API 31+ 为弹窗窗口开启
  `FLAG_BLUR_BEHIND` 与 26dp 模糊，叠加约 78%~80% 半透明底、细微霜面颗粒与对角描边，
  呈现真实微透磨砂且不影响文字可读性。
- 自绘按钮与开关不再强制 `LAYER_TYPE_SOFTWARE`，改由硬件加速 Canvas 直接绘制；
  同时规避了部分 MIUI / HyperOS 版本在软件层、ColorMatrix 上的矩形色块问题。

## 隐私

- 无 `INTERNET` 权限；所有图片处理与合成均在设备本地完成，详见 [PRIVACY.md](PRIVACY.md)。
- 分享缓存只保留最近 1 份文件，由 `FileProvider` 临时授权给目标应用读取。

## 已知说明

- 部分机型壳素材来自厂商公开产品渲染，仅用于个人截图美化与样机展示；商标与素材版权归相应厂商所有，
  详见 [NOTICE.md](NOTICE.md)。
- 若 Android 13+ 设备上个别控件仍呈现旧版软件磨砂质感，说明当前运行环境未成功启用 AGSL（例如硬件加速被禁用），
  应用会自动回退且不影响套壳、保存、分享功能。
- 应用不修改系统、不涉及 root；包名保持 `com.shell.padmini` 以兼容已有数据与分享目标。

## License

原创代码采用 [MIT License](LICENSE)。设备外观素材、商标与第三方编译器不适用 MIT，详见 [NOTICE.md](NOTICE.md)。
