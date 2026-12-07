<div align="center">

# ColorOS 图标工坊

面向 ColorOS / OxygenOS / Realme UI 的第三方应用图标生成、横幅剥离与重绘工具

<p align="center">
  <img src="https://img.shields.io/badge/release-v1.1-0066CC?style=flat-square" width="84" height="20" align="middle" alt="Release">&nbsp;
  <img src="https://img.shields.io/badge/Android-13%2B-3DDC84?style=flat-square&logo=android&logoColor=white" width="103" height="20" align="middle" alt="Android 13+">&nbsp;
  <img src="https://img.shields.io/badge/arch-arm64--v8a-555555?style=flat-square" width="104" height="20" align="middle" alt="arm64-v8a">&nbsp;
  <img src="https://img.shields.io/badge/license-MIT-blue?style=flat-square" width="78" height="20" align="middle" alt="License">
</p>

</div>

---

## 简介

在 ColorOS 系系统中开启暗色图标、ART+ 图标或莫奈取色后，未提供对应资源的第三方应用会回退为默认样式或简单缩放；部分国内应用图标附带的底部活动横幅与角标也会残留在新图层中。

**ColorOS 图标工坊（CosIcons）** 在设备端完成 APK 原始图标解析、显著主体分割、角标剥离、多风格重绘与安装部署，同时提供 **免 Root 动态图标包** 与 **ColorOS 15–17 Root 系统目录/模块** 两种工作模式。

## 界面与生成效果

![应用界面与桌面实机效果](docs/screenshots/preview_ui_overview.png)

![多风格重构、横幅剥离与灵动大图标对比](docs/screenshots/preview_icon_styles.png)

## 功能特性

### 多风格图层重构
- **暗色图标**：剥离亮色前景层附带的半透明长投影，重构深色底板；基于 OKLCH 明度对深灰、藏青等低对比度色块做提亮补偿，保留原生深底图标的双色点缀细节。
- **ART+ 图标**：移除底部横幅或异色边栏后，采样顶部纯净主色重建平滑底板渐变；前景字标经双三次插值与有向距离场（SDF）水平集重构抗锯齿边缘。
- **莫奈图标**：输出符合系统规范的多阶不透明度通道，应用内预览直接读取当前系统壁纸的动态色板（`system_accent1` / `system_neutral1`）。

### 端侧分割与横幅剥离
- **本地离线推理**：内置 `U²-Netp` 显著性分割模型（约 `4.4 MB`），通过 ONNX Runtime 在设备端离线运行。
- **角标与底栏剔除**：结合色彩跳变检测与几何轮廓拟合，剔除底部促销横幅、波浪/扇形底栏、45° 斜角标及局部贴纸，对遮挡缺口做对称补全并按像素重心重新光学居中。
- **底层资源扫描**：直接通过 `AssetManager` 解析目标 APK 的自适应图标与 `<activity-alias>` 资源，绕过系统 `OplusUXIconLoader` 缓存干扰；同时支持无损提取系统 `/my_product` 预置官方图层，并为未适配的官方预装应用补全暗色与莫奈图标。

### AI 辅助重绘与参数微调
- **本地精修**：支持通过自然语言指令执行几何变换与色阶调整（缩放、贴边、局部裁切、镂空、莫奈色阶反转等）；支持按需下载多语言 `CLIPSeg` INT8 量化模型，实现离线开放词表文本条件分割。
- **云端重绘**：支持接入自定义 OpenAI 兼容接口或 Google Gemini 接口生成矢量 SVG 或位图；按 `(本地/云端 × 暗色/ART+/莫奈)` 划分 6 个独立的提示词、预览草稿与多轮对话上下文，支持上传参考图与四规格同步生成。
- **手动微调与导图**：支持按风格独立设置主体安全区比例（默认 `72%`），支持从相册导入自定义图片裁剪替换 `1×1`、`1×2`、`2×1`、`2×2` 任意槽位。

### 界面与数据管理
- 基于 Jetpack Compose 与 `compose-coui-ui` 构建，适配 ColorOS 17 超椭圆曲率、材质模糊、预见式返回手势（Predictive Back）及 LTPO 动态刷新率调节。
- **双轨原生适配识别**：普通模式与 ROOT 模式统一展示两种角标，区分 ColorOS 官方适配与应用安装包自带的暗色或莫奈图标。点击角标可查看说明气泡和自定义覆盖状态；长按多选底栏支持一键将所选已修改应用恢复默认。
- **问题反馈与诊断**：在「设置 → 关于」中查看、复制、分享或导出自动脱敏的本地诊断日志。点击「问题反馈」可一键打开 GitHub Issue 填写页，并预填机型与脱敏异常摘要。
- 支持普通模式图标包数据与 ROOT 模式图标目录的本地打包备份与恢复。

## 工作模式

应用内置两种部署机制，可在「设置 -> 工作模式」中切换：

- **普通模式（免 Root）**：本应用自身声明为标准桌面图标包（兼容系统「图标风格」及 ADW / Nova / Go 协议，支持系统日历 `1–31` 号动态日期图标）。内置二进制 `resources.arsc` 构建器与 APK Signature Scheme v1/v2/v3 签名模块，直接在手机本地将生成的图标编译进自身 APK 并覆盖安装；利用 `uiMode` 资源限定符实现随系统深浅色模式自动切换图标，支持全局圆角遮罩裁剪。
- **ROOT 模式（ColorOS 15–17）**：面向已授予 Root 权限（KernelSU / APatch / Magisk）的 ColorOS 15–17 设备。支持写入 `/data/oplus/uxicons` 扩展目录并仅清理 `app_icons.db` 刷新图标缓存（不触碰 `launcher.db` 桌面布局），兼容 ColorOS 16 `nsd.png` 与 ColorOS 17 `rec_night.png` 暗色规格，支持四尺寸灵动大图标以及导出独立刷机模块 `.zip`。

| 对比项 | 普通模式（免 Root） | ROOT 模式 |
| :--- | :--- | :--- |
| 权限要求 | 无需 Root（需允许覆盖安装自身） | KernelSU / APatch / Magisk |
| 适用系统 | Android 13+（不限 ROM 版本） | ColorOS 15–17 及同架构 OxygenOS / Realme UI |
| 暗色 / ART+ / 莫奈生成 | 支持 | 支持 |
| 随系统深浅色自动切换 | 支持（亮色 ART+ ↔ 暗色，或浅深莫奈） | 系统原生支持 |
| 全局圆角遮罩 | 圆角矩形 / 超椭圆 / 圆形 | 跟随系统图标风格设置 |
| `1×2 / 2×1 / 2×2` 大图标 | 不支持（受桌面图标包协议限制） | 支持 |
| 导出刷机模块 (`.zip`) | — | 支持（含开机校验脚本） |

> [!NOTE]
> ROOT 模式的 `/data/oplus/uxicons` 目录结构兼容 ColorOS 15–17（其中 `1×2 / 2×1 / 2×2` 大图标在支持灵动大图标的系统版本生效）。其他系统版本请使用普通模式。

## 使用说明

### 普通模式
1. 从 [Releases](https://github.com/zopulus/colorosicons/releases/latest) 安装 APK，确认「设置 -> 工作模式」为**普通模式**。
2. 在「图标补全」或「AI重绘」页面选择目标应用，生成并暂存图标。
3. 前往「设置 -> 图标包」选择图标风格（亮暗双色 / 莫奈取色）与圆角预设，执行更新并按提示完成覆盖安装。
4. 打开系统「设置 -> 壁纸与个性化 -> 图标风格」，选用 **ColorOS 图标工坊**。后续更新重装图标包后，在系统图标风格页面切换一次其他样式再切回即可刷新桌面缓存。

### ROOT 模式
1. 在 Root 管理器中授予本应用超级用户权限，并在「设置 -> 工作模式」切换至 **ROOT 模式**。
2. 在「图标补全」页面按分类（暗色 / ART+ / 莫奈）单选微调或批量勾选应用：
   - **直接写入**：点击「写入并刷新」，直接部署至系统目录并重载图标缓存；
   - **模块打包**：点击「加入模块」，完成后在「设置 -> 模块与还原 -> 导出图标模块」生成 `.zip` 包刷入 Root 管理器，停用或移除模块即可还原。

## 构建

环境要求：**JDK 21**、**Android SDK 37**（`minSdk = 33`，`arm64-v8a`）。

```bash
git clone https://github.com/zopulus/colorosicons.git
cd colorosicons
./gradlew assembleRelease
```

Windows PowerShell 环境请执行 `.\gradlew.bat assembleRelease`，编译产物输出至 `app/build/outputs/apk/release/app-release.apk`。

## 开源致谢

- [compose-coui-ui](https://github.com/suqi8/compose-coui-ui) — Compose Multiplatform ColorOS 组件库（Apache-2.0）
- [ONNX Runtime](https://github.com/microsoft/onnxruntime) — 跨平台神经网络推理引擎（MIT）
- [U²-Net](https://github.com/xuebinqin/U-2-Net) — 显著性目标检测网络结构与权重（Apache-2.0）
- [CLIPSeg Multilingual RD64 ONNX](https://huggingface.co/northlight-ai/clipseg-multilingual-rd64-onnx) — 多语言文本条件图像分割量化模型（Apache-2.0）
- [AndroidX Jetpack Compose](https://developer.android.com/jetpack)、[OkHttp](https://github.com/square/okhttp)、[AndroidSVG](https://bigbadaboom.github.io/androidsvg/)、[apksig](https://source.android.com/docs/security/features/apksigning)

## 许可与赞助

本项目基于 [MIT License](LICENSE) 开源，Copyright © 2026 [zopulus](https://github.com/zopulus)。  
如本项目对你有帮助，可通过 [爱发电](https://afdian.com/a/zopulus/plan) 支持后续维护。
