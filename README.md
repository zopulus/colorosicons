<div align="center">

# ColorOS 图标工坊

面向 ColorOS / OxygenOS / Realme UI 的图标补全、横幅剥离与 AI 重绘工具

<p align="center">
  <img src="https://img.shields.io/badge/release-v1.2-0066CC?style=flat-square" width="84" height="20" align="middle" alt="Release">&nbsp;
  <img src="https://img.shields.io/badge/Android-13%2B-3DDC84?style=flat-square&logo=android&logoColor=white" width="103" height="20" align="middle" alt="Android 13+">&nbsp;
  <img src="https://img.shields.io/badge/arch-arm64--v8a-555555?style=flat-square" width="104" height="20" align="middle" alt="arm64-v8a">&nbsp;
  <img src="https://img.shields.io/badge/license-MIT-blue?style=flat-square" width="78" height="20" align="middle" alt="License">
</p>

</div>

---

## 简介

在 ColorOS 系系统中开启暗色图标、ART+ 图标或莫奈取色后，未适配的应用会回退默认样式或被简单缩放，部分应用附带的促销底栏与活动角标也会残留在新图层中。

**ColorOS 图标工坊（CosIcons）** 在设备端完成 APK 原始图标解析、主体分割、横幅剥离、多风格合成与 AI 重绘，同时提供 **普通模式（免 Root 伴生图标包）** 与 **ROOT 模式（系统目录直写 / 刷机模块）** 两种部署方式。

## 界面与生成效果

![应用界面与桌面实机效果](docs/screenshots/preview_ui_overview.png)

![多风格重构、横幅剥离与灵动大图标对比](docs/screenshots/preview_icon_styles.png)

## 功能特性

### 多风格图层重构
- **暗色图标**：剥离亮色前景半透明长投影并重构原生深色底板；基于 OKLCH 明度对低对比度深色图形做提亮补偿，保留原生双色点缀细节。
- **ART+ 图标**：剔除底栏或异色边框后采样纯净主色重建平滑渐变底板，前景经双三次插值与 SDF 水平集重构抗锯齿边缘。
- **莫奈图标**：输出符合系统规范的多阶透明度遮罩，应用内预览实时读取当前壁纸动态色板（`system_accent1` / `system_neutral1`）。

### 端侧分割与全量应用支持
- **离线显著性分割**：内置 `U²-Netp` 模型（约 `4.4 MB`），通过 ONNX Runtime 本地离线运行，结合色彩跳变与轮廓拟合剔除底部横幅、波浪底栏、45° 斜角标与局部贴纸，并按像素重心重新光学居中。
- **底层资源直读**：通过 `AssetManager` 直接解析目标 APK 自适应图标与 `<activity-alias>` 资源，同步桌面隐藏规则过滤无桌面入口的系统壳层，支持无损提取系统 `/my_product` 预置图层；**普通模式完整支持第三方应用与 ColorOS 官方系统应用，ROOT 模式自动过滤受系统只读预置保护的官方系统应用、专注第三方应用原生补全与一键恢复默认**。

### AI 重绘与精细微调
- **本地精修**：支持自然语言几何变换与色阶调整（缩放、贴边、裁切、镂空、色阶反转等），可按需下载多语言 `CLIPSeg` INT8 量化模型实现离线开放词表分割。
- **云端重绘**：支持管理多个 API 供应商与模型（兼容 OpenAI Chat Completions / Responses、Anthropic Messages 及 Google Gemini 原生接口）生成矢量 SVG / 位图；按 `本地/云端 × 暗色/ART+/莫奈` 独立维护提示词与多轮对话上下文，支持上传图片 / PDF / 文本附件、四尺寸同步生成与后台重绘保活。
- **手动微调与导图**：支持按风格独立设置安全区比例（默认 `72%`），支持相册导入图片裁剪替换 `1×1`、`1×2`、`2×1`、`2×2` 任意槽位。

### 交互体验与备份诊断
- 基于 Jetpack Compose 与 `compose-coui-ui` 构建，适配 ColorOS 17 超椭圆曲率、材质模糊、预见式返回手势及 LTPO 动态帧率。
- **双轨适配角标与搜索多选**：区分 ColorOS 官方适配与 APK 原生自带图标，支持查看自定义覆盖状态；主列表与搜索结果页均支持长按进入多选（退出搜索自动保留已选列表）及一键恢复默认。
- **跨模式备份与诊断**：支持普通模式与 ROOT 模式备份包双向导入还原（向下兼容 `v1.1` 备份）；内置自动脱敏诊断日志与一键 GitHub Issue 反馈。

## 工作模式

可在「设置 → 工作模式」中随时切换：

- **普通模式（免 Root）**：内置二进制 AXML / `resources.arsc` 构建器与设备端本地随机生成的 RSA-2048 APK v2/v3 签名引擎，直接在手机端编译并安装无桌面图标的轻量独立伴生图标包（`io.github.zopulus.cosicons.pack`，兼容系统「图标风格」及 ADW / Nova / Go 协议），更新图标无需重启主应用且主应用零内嵌签名私钥，提供 **暗色图标 / ART+ 图标 / 莫奈取色** 三种风格与全局圆角遮罩。
- **ROOT 模式（ColorOS 15–17）**：面向 KernelSU / APatch / Magisk 设备，支持直写 `/data/oplus/uxicons` 并仅清理 `app_icons.db` 刷新图标缓存（不改动桌面布局），兼容 ColorOS 16 `nsd.png` 与 ColorOS 17 `rec_night.png` 暗色规格、`1×2 / 2×1 / 2×2` 灵动大图标及独立刷机模块 `.zip` 导出。

| 对比项 | 普通模式（免 Root） | ROOT 模式 |
| :--- | :--- | :--- |
| 权限要求 | 无需 Root（需允许安装伴生图标包） | KernelSU / APatch / Magisk |
| 适用系统 | Android 13+（不限 ROM 版本） | ColorOS 15–17 及同架构 OxygenOS / Realme UI |
| 覆盖应用范围 | 第三方应用 + 系统预置应用 | 第三方应用（自动排除受 ROM 预置锁定的系统应用） |
| 打包 / 写入风格 | 暗色图标 / ART+ 图标 / 莫奈取色 | 暗色 / ART+ / 莫奈（可独立或同时部署） |
| 全局圆角遮罩 | 圆角矩形 / 超椭圆 / 圆形 | 跟随系统图标风格设置 |
| `1×2 / 2×1 / 2×2` 大图标 | 不支持（受桌面图标包协议限制） | 支持 |
| 导出刷机模块 (`.zip`) | — | 支持（含开机校验脚本） |

## 使用说明

> [!IMPORTANT]
> 自 `v1.2` 起正式发行包切换为独立正式签名证书（零内嵌私钥），普通模式同步升级为独立伴生图标包架构。从 `v1.0 / v1.1` 升级的用户请先在「设置 → 备份与还原」导出备份，**卸载旧版后再安装 `v1.2`** 并导入备份。

### 普通模式
1. 从 [Releases](https://github.com/zopulus/colorosicons/releases/latest) 安装 APK，确认「设置 → 工作模式」为**普通模式**。
2. 在「图标补全」或「AI 重绘」中选择应用生成并暂存图标。
3. 在「设置 → 图标包」选择**图标风格**（暗色图标 / ART+ 图标 / 莫奈取色）与**图标圆角**，构建并安装伴生图标包。
4. 前往系统「设置 → 壁纸与个性化 → 图标风格」选用 **ColorOS 图标工坊**（更新伴生图标包后若桌面未立即刷新，切至其他样式再切回即可）。

### ROOT 模式
1. 在 Root 管理器中授予超级用户权限，并在「设置 → 工作模式」切换至 **ROOT 模式**。
2. 在「图标补全」或「AI 重绘」中单选微调或批量勾选应用：
   - **直接写入**：点击「写入并刷新」，立即部署至系统目录并刷新桌面图标缓存；
   - **模块打包**：点击「加入模块」，在「设置 → 模块与还原 → 导出图标模块」导出 `.zip` 刷入 Root 管理器，停用或移除模块即可还原。

## 构建

环境要求：**JDK 21**、**Android SDK 37**（`minSdk = 33`，`arm64-v8a`）。

```bash
git clone https://github.com/zopulus/colorosicons.git
cd colorosicons
./gradlew assembleRelease
```

Windows PowerShell 请执行 `.\gradlew.bat assembleRelease`，产物输出至 `app/build/outputs/apk/release/app-release.apk`（单元测试可执行 `.\gradlew.bat testReleaseUnitTest`）。

如需使用自定义正式签名证书打包，可在已被 Git 忽略的 `local.properties` 中配置 `signing.storeFile`、`signing.storePassword`、`signing.keyAlias`、`signing.keyPassword`（未配置时默认回退至仓库内置开发证书 `app/cosicons.jks`，签名私钥仅用于宿主编译期签名主应用，不会导出或内嵌至 APK）。

## 开源致谢

- [compose-coui-ui](https://github.com/suqi8/compose-coui-ui) — Compose Multiplatform ColorOS 设计系统组件库（Apache-2.0）
- [ONNX Runtime](https://github.com/microsoft/onnxruntime) — 跨平台神经网络推理引擎（MIT）
- [U²-Net](https://github.com/xuebinqin/U-2-Net) — 显著性目标检测网络结构与权重（Apache-2.0）
- [CLIPSeg Multilingual RD64 ONNX](https://huggingface.co/northlight-ai/clipseg-multilingual-rd64-onnx) — 多语言文本条件图像分割量化模型（Apache-2.0）
- [AndroidX Jetpack Compose](https://developer.android.com/jetpack)、[OkHttp](https://github.com/square/okhttp)、[AndroidSVG](https://bigbadaboom.github.io/androidsvg/)、[apksig](https://source.android.com/docs/security/features/apksigning)

## 许可与赞助

本项目基于 [MIT License](LICENSE) 开源，Copyright © 2026 [zopulus](https://github.com/zopulus)。  
如本项目对你有帮助，欢迎通过 [爱发电](https://afdian.com/a/zopulus/plan) 支持后续维护。
