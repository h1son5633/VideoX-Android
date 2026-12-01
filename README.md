<div align="center">

<img src="app/src/main/res/mipmap-xxxhdpi/ic_launcher.png" width="96" alt="VideoX 图标">

# VideoX

**粘贴链接，一键保存抖音 / B 站的视频、图集、动图和背景音乐**

[![最新版本](https://img.shields.io/github/v/release/h1son5633/VideoX-Android?label=%E6%9C%80%E6%96%B0%E7%89%88%E6%9C%AC&color=blue)](https://github.com/h1son5633/VideoX-Android/releases/latest)
[![构建状态](https://img.shields.io/github/actions/workflow/status/h1son5633/VideoX-Android/android.yml?label=%E6%9E%84%E5%BB%BA)](https://github.com/h1son5633/VideoX-Android/actions)
![Android](https://img.shields.io/badge/Android-6.0%2B-3DDC84?logo=android&logoColor=white)
![Kotlin](https://img.shields.io/badge/Kotlin-2.0-7F52FF?logo=kotlin&logoColor=white)

</div>

## 项目简介

VideoX 是一款 Android 视频内容解析下载工具。复制抖音或 B 站作品分享链接后粘贴到 App，即可解析并保存视频、图集、图文笔记、动图和背景音乐；支持分享直达、下载记录管理、多解析接口自动切换与应用内更新。

## 主要功能

- 🎬 **视频解析下载**：粘贴抖音 / B 站分享链接，自动解析视频并保存到相册。
- 🖼️ **图集与图文笔记**：整帖图片解析，支持多选批量保存。
- 🎞️ **动图 / 实况照片**：抖音动图合成完整动态照片保存，并适配 ColorOS 相册识别。
- 🎵 **背景音乐提取**：作品背景音乐可单独导出保存。
- 🔗 **分享直达**：在抖音等 App 选择「分享 → VideoX」，链接自动带入并解析。
- 🔀 **多接口自动切换**：内置多条解析线路，当前接口失败后自动顺延重试。
- 📂 **下载管理**：下载记录按视频、图片、动图、音乐分类筛选；可分别设置保存文件夹。
- 🕘 **解析历史**：解析记录自动留档，支持回看、重新下载和单条删除。
- 🚀 **应用内更新**：App 内检查新版本，多线程分段下载并提供加速线路。
- 🎨 **个性化设置**：主题颜色、底部导航样式可调；支持仅 Wi-Fi 下载。

## 快速开始

1. 在抖音 / B 站打开作品，点击「分享 → 复制链接」。
2. 打开 VideoX，粘贴链接并点击「开始解析」。
3. 在结果页选择要保存的视频、图片或音乐，点击下载。

## 下载安装

前往 [Releases 页面](https://github.com/h1son5633/VideoX-Android/releases/latest) 下载最新版 `app-release.apk`，支持 Android 6.0 及以上。旧版本可在 App 的「设置 → 关于 → 检查更新」中升级。

## 解析接口

解析由第三方接口提供，App 内置多条线路并可自动切换：

| 接口 | 支持范围 | 说明 |
| --- | --- | --- |
| 接口一（推荐） | 抖音 / B 站 / 动图 | 全功能主力接口 |
| 接口二 | 抖音 / B 站 / 动图 / 图文笔记 | 备用线路，图文笔记靠它解析 |
| 接口三 | 仅抖音 | 速度快，但动图只返回静态图 |

默认使用选定接口解析；失败时自动按顺序切换线路，直到成功或全部试完。

## 技术栈

- 语言：Kotlin
- UI：Jetpack Compose
- 能力：链接解析调度、多接口适配、下载记录管理、应用内更新

## 免责声明

本工具仅供个人学习与交流使用。解析服务由第三方接口提供，作品内容版权归原作者及所属平台所有；请勿将下载内容用于任何商业用途。
