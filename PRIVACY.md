# 隐私说明

Just Shell 是一个完全离线的本地图片工具：

- 应用清单中**没有声明 `INTERNET` 权限**，不会上传截图、设备信息或任何使用数据。
- 选图、合成、保存均在设备本地完成；导出图片只写入你选择的相册位置（或系统媒体库）。
- 应用内分享通过 Android `FileProvider` 临时授权给目标应用读取当前这一份缓存文件，
  缓存目录中只保留最近 1 份 `share_*` 文件；系统分享面板由 Android / 厂商系统提供。
- 仅在 Android 9 及以下且保存图片时使用 `WRITE_EXTERNAL_STORAGE`（maxSdkVersion=28）；
  `VIBRATE` 仅用于按钮触感反馈。
- 应用会记住所选机型和底色模式等本地偏好（`SharedPreferences`），不会离开设备。
