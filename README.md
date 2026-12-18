# B站音频提取器（Android）

Android 项目，当前版本支持从用户有权处理的本地视频文件中提取已有 AAC 音轨并保存为 M4A。

## 当前功能
- 选择本地视频文件
- 提取已有 AAC 音轨并封装为 M4A
- 打开哔哩哔哩官方页面

注意：当前版本不会直接下载或提取 B 站在线视频音轨，也不会绕过登录、会员、DRM 或其他访问控制。

## 云端构建
推送到 main 分支或在 GitHub Actions 手动运行 Android APK 工作流，即可构建 Debug APK。构建产物名称为 BiliAudioExtractor-debug-apk。
