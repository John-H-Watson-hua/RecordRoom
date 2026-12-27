# 音乐室 · RecordRoom

一款面向 Android 8.0 及以上的开源音乐播放器。**0.1.0 开发预览版**支持离线听歌，无需注册，没有广告、会员或统计 SDK。项目采用 [Apache-2.0](LICENSE) 许可证。

| 资料库 | 黑胶 | 磁带 |
|---|---|---|
| ![资料库](docs/screens/main.png) | ![黑胶](docs/screens/vinyl.png) | ![磁带](docs/screens/tape.png) |

以上为 Android 15 模拟器运行截图。截图中的 WAV 测试信号仅用于验证，应用不附带音乐。

## 功能

- 从设备、文件夹或系统文件选择器导入音乐，管理收藏、歌单和队列，重启后可以继续播放。
- 在大封面、黑胶、磁带、CD、随身听、歌词、可视化和极简视图间切换，共用同一个播放服务。
- 导入 LRC、调整歌词时间轴，编辑播放布局和主题，按需启用系统均衡器。
- 可选接入自有 HTTPS 音源、OpenSubsonic 或 Jellyfin。当前仅验证了协议解析，实际服务器兼容性仍需测试。

## 开始使用

安装后点「扫描本机音乐」，或通过系统选择器导入音频和含同名 LRC 的目录。播放页点击顶部名称即可更换界面。设置在资料库右上角。使用第三方服务前请确认拥有相应访问权。

- [使用说明](docs/08-用户使用说明.md) · [音源协议](docs/06-音源配置说明.md) · [主题指南](docs/07-主题制作与导入.md)
- [构建与部署](docs/09-构建与部署.md) · [测试报告](docs/10-测试报告.md) · [已知问题与逐章对照](docs/11-已知问题与需求对照.md)
- [产品与交互](docs/02-产品与交互设计.md) · [架构与可行性](docs/03-技术架构与可行性.md) · [数据库](docs/04-数据库设计.md)
- [阶段验收计划](docs/05-阶段计划.md) · [后续开发](docs/12-后续计划.md) · [第三方许可](docs/13-第三方许可.md)

## 从源码构建

使用 JDK 17、Android SDK 35 和 Build Tools 35.0.0，在 Android Studio 中打开项目根目录。也可以在终端执行以下命令。

```sh
# macOS / Linux
./gradlew :core:test :app:lintDebug :app:assembleDebug

# Windows PowerShell
.\gradlew.bat :core:test :app:lintDebug :app:assembleDebug
```

默认生成 `app/build/outputs/apk/debug/app-debug.apk`。`core` 包含纯 Kotlin 领域逻辑和单元测试，`app` 包含 Compose UI、SQLite、播放服务、音源适配和设备测试。

## 参与开发

欢迎提交问题和改进。反馈时请附 Android 版本、设备型号和复现步骤，隐去令牌、个人服务器地址和私人媒体信息。扩展解码、USB DAC、交叉渐变、批量续传等工作的进度见[已知问题](docs/11-已知问题与需求对照.md)。
