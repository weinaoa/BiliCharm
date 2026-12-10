# 安装包与宿主数据检查

这是独立测试 APK，不是 LSPosed 模块，不会打入模块 APK。测试通过 Android 的 JSON 实现和已安装 APK 中的类运行，不保存设置、不安装 Hook、不请求网络，也不提交任何账号操作。磁盘失败使用内存代理模拟，宿主 protobuf 使用合成弹幕。

从仓库根目录构建。SDK 路径通过环境变量设置，或将根目录的 `local.properties` 复制到本目录（该文件被忽略）：

```powershell
.\gradlew.bat -p device-tests assembleDebug lintDebug
```

先安装待验证的模块 APK，宿主数据检查另需安装适配的哔哩哔哩。将 `SERIAL` 替换为明确指定的设备序列号；测试无需更改模块启用状态或宿主作用域。

```powershell
adb -s SERIAL install -r device-tests/build/outputs/apk/debug/BiliCharmDeviceChecks-debug.apk
adb -s SERIAL shell am instrument -w com.weinaoa.bilicharm.checks/.SettingsStorageChecks
adb -s SERIAL shell am instrument -w com.weinaoa.bilicharm.checks/.HostPipelineChecks
adb -s SERIAL shell am instrument -w com.weinaoa.bilicharm.checks/.DetailBackdropChecks
adb -s SERIAL uninstall com.weinaoa.bilicharm.checks
```

成功必须同时包含 `INSTRUMENTATION_RESULT: result=PASS` 和 `INSTRUMENTATION_CODE: -1`。ADB 进程退出码不能单独作为成功依据。若检查包原本已安装，先保留原 APK，结束后恢复原包，不直接卸载。

配置检查涵盖字段往返、整数边界、旧格式、无效导入、部分导入保留、失败写入、长中文规则备份及字节限制。宿主检查涵盖真实 protobuf 的合并、元数据保留、黑白名单、高级文本模式、空降标记和响应数量上限；它不能代替播放器点击空降或真实账号流程的实机验证。

背景检查使用真实 Android View 树验证已安装模块的双参数采样边界，覆盖 Decor 边界、同级注入底栏、同级播放器、隐藏／懒加载 SurfaceView、同窗口 TextureView、无安全来源及移除后的恢复；不创建播放器或修改宿主窗口。0.15.39 起只保留边界内的原生子树，TextureView 不再等同单独的 SurfaceView 排除。
