# 童听启蒙 TV（TongTing TV）

> 专为儿童护眼启蒙与家长科学管控打造的 **Android TV 原生桌面与启蒙播放器**（包名：`com.tongting.tv`，当前版本 `v1.4.2`）。  
> 深度适配 **雷鸟 / FFALCON（`tcl_mt5879_cn`，Android 11）** 等国产电视固件，支持开机直进、待机秒睡秒醒、夸克网盘原画/HLS 直连、庆爸式 7 天轮播计划、一键关屏熏听（磨耳朵），以及局域网手机端免遥控器管理。

---

## 核心特性

### 1. 极简护眼桌面（Aerial 风格 + 深烟熏莫兰迪磁贴）
- **必应每日精选壁纸 + 5 套柔和渐变壁纸**：内置必应每日 1080p 高清壁纸缓存（`cn.bing.com`）与护眼柔光渐变背景，无商业广告、无瀑布流诱导。
- **底部悬浮磨砂玻璃 Dock（固定 5 槽位 16:9 卡片）**：
  - `今日启蒙`：直达当日学习课表
  - `启蒙片库`：进入本地/U盘与夸克网盘合集片库（导入上百个合集也不会把电视应用挤出视野）
  - `关屏熏听`：一键开启纯黑屏音频熏听模式
  - 2 个常驻第三方电视应用快捷入口
- **深烟熏莫兰迪满铺引擎**（[TileColorExtractor.kt](app/src/main/java/com/tongting/tv/domain/apps/TileColorExtractor.kt)、[TileArtBuilder.kt](app/src/main/java/com/tongting/tv/domain/apps/TileArtBuilder.kt)）：自动提取第三方 App 品牌色相并压低至广色域电视友好的低饱和哑光莫兰迪渐变，默认隐藏雷鸟系统杂项应用（可在家长后台随时恢复）。

### 2. 计划模式（庆爸 7 天循环）+ 自由片库
- **本地 / U 盘扫描**（[MediaScanner.kt](app/src/main/java/com/tongting/tv/domain/MediaScanner.kt)）：自动识别本机存储与外接 U 盘中的视频/音频目录，按自然集数智能排序（`E01`、`第1集`、`1.` 等）。
- **夸克网盘直连**（[QuarkAuthService.kt](app/src/main/java/com/tongting/tv/domain/quark/QuarkAuthService.kt)、[QuarkDriveClient.kt](app/src/main/java/com/tongting/tv/domain/quark/QuarkDriveClient.kt)）：
  - 支持扫码登录 / Cookie 导入，浏览器浏览文件夹一键单集/批量导入，随时一键同步新增剧集。
  - 优先使用 **VIP 原画直链**，失败或不支持时自动降级到 **HLS 转码流**，基于 Media3 `ExoPlayer` + `OkHttp` 携带鉴权请求头稳定播放。
- **学习计划调度器**（[PlanScheduler.kt](app/src/main/java/com/tongting/tv/domain/PlanScheduler.kt)）：支持「每天 N 集新内容 + 循环复习周期 + 7 天周末复习」，每日自动生成 `今日启蒙` 课表。

### 3. 一键「关屏熏听」（磨耳朵模式）
- 在桌面或播放器中一键切换至**关屏熏听**：
  - 释放视频渲染 Surface，仅保留音频解码，大幅降低功耗并保护视力。
  - 屏幕亮度压至最低并在 5 秒后进入纯黑防烧屏遮罩，支持遥控器盲操（上/下切集、左/右快进退、确认键暂停/继续）。
  - **退出需验证 4 位方向键密码**，防止孩子自己点亮屏幕偷看动画。

### 4. 科学用眼配额 & 第三方 App 分时段管控
- **4 位方向键盲按家长锁**（默认密码：`↑ ↑ ↓ ↓`，支持在家长后台/手机端修改）：屏幕不显示箭头明文，防孩子偷看记忆。
- **每日观影时长上限 + 睡眠宵禁时段 + 老人一键延时长按**：超时自动弹出温和锁定界面，支持家长密码临时加时（+5 / +15 / +30 分钟）或手机端远程加时。
- **第三方电视应用分时段锁定**（[AppSchedulePolicy.kt](app/src/main/java/com/tongting/tv/domain/apps/AppSchedulePolicy.kt)）：默认全天锁定所有第三方 App（仅可观看配置好的启蒙视频），可按星期与精确分钟时段配置开放窗口，或将特定应用设为「永不开放」。

### 5. 双轨学习统计 + 手机局域网管理后台（`:8899`）
- **双轨心跳统计**（[StatsRecorder.kt](app/src/main/java/com/tongting/tv/domain/StatsRecorder.kt)）：每 10 秒分别记录「看视频（`WATCH`）」与「关屏熏听（`AUDIO_LISTEN`）」时长，单集进度 ≥80% 自动计为完播。
- **局域网手机管理页**（[LocalAdminServer.kt](app/src/main/java/com/tongting/tv/web/LocalAdminServer.kt)）：
  - 电视启动后内置 HTTP 服务（端口 `8899`），家长后台展示连接二维码，手机浏览器扫码即可管理：
  - 夸克网盘登录/导入/同步、本地目录扫描、每日学习计划编排、第三方 App 开放时间段配置、远程临时加时、学习报表查看与 **CSV 导出**。

### 6. 雷鸟 / FFALCON（`tcl_mt5879_cn`）开机直进与待机守护
- 参照 [aerial-tv](https://github.com/pengchujin/aerial-tv) 的 `guard` 方案设计，**不声明 `CATEGORY_HOME`**（避免触发 TCL `LauncherStrategy` 签名校验拦截安装）。
- 结合 TCL 原生 `boot_app_mode = boot_launcher` + `APP_AUTO_START` + 轻量级无障碍守护 [TongTingHomeGuardService.kt](app/src/main/java/com/tongting/tv/guard/TongTingHomeGuardService.kt) + 通知监听复活 [TongTingRevivalListener.kt](app/src/main/java/com/tongting/tv/guard/TongTingRevivalListener.kt)：
  - **禁用按键过滤**（`canRequestFilterKeyEvents="false"`）并在收到 `ACTION_SCREEN_OFF` 时通过 `disableSelf()` **自动退出守护**，避免触发雷鸟 `TclPowerManagerService.interceptStrWakeup` 拦截遥控器红外开机，确保待机/唤醒秒级响应；
  - 亮屏唤醒后自动重新挂载守护并切回童听桌面（同时严格保留雷鸟自带语音助手 `com.tcl.walleve`）。

---

## 技术栈与项目结构

- **语言与框架**：Kotlin + Jetpack Compose（Compose BOM `2024.09.03` + `androidx.tv:tv-material` + Material 3）
- **媒体播放**：AndroidX Media3 `ExoPlayer`（`1.4.1`，含 HLS 与 OkHttp DataSource）
- **持久化存储**：Room（`2.6.1`，含数据库迁移）+ DataStore Preferences
- **网络与内置服务端**：OkHttp `4.12.0` + NanoHTTPD `2.3.1` + Gson + ZXing
- **构建环境**：compileSdk `34` / targetSdk `34` / minSdk `28` / Java `17` / Gradle `8.7`

```text
app/src/main/
├── assets/web/index.html           # 局域网手机管理控制台（UTF-8 单页应用）
├── java/com/tongting/tv/
│   ├── data/db/                    # Room 实体、DAO 与数据库迁移
│   ├── data/prefs/                 # DataStore 家长配置
│   ├── domain/
│   │   ├── apps/                   # 已安装应用目录、开放时段策略、莫兰迪磁贴生成
│   │   ├── quark/                  # 夸克网盘鉴权、Cookie 合并、目录浏览、选流
│   │   ├── wallpaper/              # 必应每日壁纸抓取与本地缓存
│   │   └── *.kt                    # 媒体扫描、7天循环调度、配额与统计
│   ├── guard/                      # 无障碍防逃逸守护、待机自动退出与唤醒恢复
│   ├── launcher/                   # 开机自启广播与系统设置跳转
│   ├── ui/                         # 首页、今日计划、片库、选集、播放器、锁屏、家长后台
│   └── web/LocalAdminServer.kt     # 局域网 HTTP + JSON API 服务（:8899）
└── test/java/com/tongting/tv/      # 9 组 JVM 单元测试
scripts/
├── build_apk.ps1                   # 便携工具链单元测试与 APK 打包脚本
├── install_ffalcon.ps1             # 常规 ADB 安装脚本（非 TCL 拦截机型可用）
├── setup_ffalcon_guard.ps1         # 雷鸟开机直进与守护授权脚本（保留 walleve）
└── restore_ffalcon.ps1             # 一键无损还原雷鸟原厂桌面与权限
```

---

## 快速构建与部署

### 1. 运行单元测试并打包 APK
本项目默认支持使用项目内 `.toolchain/`（JDK 17 + Android SDK 34 + Gradle 8.7）隔离构建，不影响系统全局 `JAVA_HOME`：

```powershell
# 运行全部 JVM 单元测试并构建 Debug APK
.\scripts\build_apk.ps1 -RunTests
```

输出文件：`app/build/outputs/apk/debug/app-debug.apk`（也可在 Android Studio / 标准 Gradle 环境下直接 `./gradlew testDebugUnitTest assembleDebug`）。

### 2. 在雷鸟 / FFALCON（`tcl_mt5879_cn`）电视上安装与授权
> 注意：雷鸟系统 `PmStrategy` 会直接拦截 `adb install`，因此**安装/升级包需通过电视文件管理器安装**，权限与开机守护通过 ADB 一次性授权。

1. **推送安装包到电视下载目录**：
   ```powershell
   adb connect <电视IP>:5555
   adb push app\build\outputs\apk\debug\app-debug.apk /sdcard/Download/tongting-tv-v1.4.2.apk
   ```
2. **在电视上安装**：打开电视自带的「电视文件管理器」→ 进入 `Download` → 点击 APK 完成安装/覆盖升级。
3. **一次性授权开机直进与待机守护**（只需在首次安装后运行一次，后续覆盖升级自动保留）：
   ```powershell
   .\scripts\setup_ffalcon_guard.ps1 -TvIp <电视IP>
   ```
4. **如需恢复雷鸟原厂桌面**：
   ```powershell
   .\scripts\restore_ffalcon.ps1 -TvIp <电视IP>
   ```

---

## 默认操作说明

- **默认家长方向键密码**：`上、上、下、下`（`↑ ↑ ↓ ↓`，可在家长后台随时修改）
- **进入家长后台**：在首页按遥控器右上角锁定图标，输入 4 位方向键密码即可进入
- **手机端管理**：进入家长后台查看局域网地址（例如 `http://192.168.x.x:8899`），手机与电视同一 Wi-Fi 下扫码即可配置片库与课表

---

## 致谢

- 雷鸟 `tcl_mt5879_cn` 固件特性分析、开机直进及待机退出守护思路参考了开源项目 [pengchujin/aerial-tv](https://github.com/pengchujin/aerial-tv)。
