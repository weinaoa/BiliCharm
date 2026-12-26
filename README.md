
<div align="center">

# BiliCharm

**为哔哩哔哩 Android 客户端提供界面美化与功能增强的 Xposed 模块**

[![Release](https://img.shields.io/github/v/release/weinaoa/BiliCharm?display_name=tag&style=flat&label=Release)](https://github.com/weinaoa/BiliCharm/releases/latest)
[![Stars](https://img.shields.io/github/stars/weinaoa/BiliCharm?style=flat&label=Stars)](https://github.com/weinaoa/BiliCharm/stargazers)
[![Downloads](https://img.shields.io/github/downloads/weinaoa/BiliCharm/total?style=flat&label=Downloads)](https://github.com/weinaoa/BiliCharm/releases)
![Platform](https://img.shields.io/badge/platform-Android%208.0%2B-3DDC84?style=flat&logo=android&logoColor=white)
[![License](https://img.shields.io/github/license/weinaoa/BiliCharm?style=flat&label=License)](LICENSE)

[简体中文](README.md) | [English](README_EN.md)

**⚠️ 注意：AI 编程，介意勿入！！！**

</div>

## 功能一览
|   功能   |                  简介                  |
| :------: | :------------------------------------: |
|   系统   | 状态栏与导航栏沉浸、小米超级岛拖拽分享 |
|   外观   |   底栏自定义、悬浮控件、滑动收起底栏   |
| 我的页面 |            按钮 / 列表样式             |
| 首页推荐 | 开启「视频 → 刷新后保留旧推荐」后，刷新时不再按数量截断旧推荐，可在首页按原顺序往下翻看 |
|   视频   |   倍速自定义、滑动锁定倍速、屏蔽 Story 长按菜单、全屏手势   |
|   直播   |  全屏双指缩放与还原屏幕、直播间组件隐藏（可隐藏全站礼物播报，全屏图标隐藏后仍可点击原位置）、全屏按钮随弹幕按钮显隐、退出全屏后修复弹幕按钮错位、媒体通知（小米系）、粉丝勋章点亮、手势交互屏蔽、播放器亮度和音量调节  |
|   弹幕   |           弹幕跳转、弹幕合并           |
|  评论区  |         时间精确显示、评论过滤         |
| 其他功能 |             正在开发......             |

**TIPs**:
> 1. 除现有功能和实际需求外，不会对齐其他同类模块功能
> 2. 不提供会员权益破解、付费内容解锁等功能
> 3. 仅开发本人日常实际需要或认为实用的功能 
> 4. AI编程，如遇异常耗电问题，请及时反馈

## 兼容性

| 项目    | 要求                                    |
| ------- | --------------------------------------- |
| 客户端  | 官方哔哩哔哩 9.10.0                     |
| Android | 8.0 起，悬浮控件需要 Android 13 或以上  |
| 框架    | 支持 libxposed API 102 的 LSPosed（Root）或 NPatch（免 Root，Android 9 起） |
| 作用域  | 哔哩哔哩（`tv.danmaku.bili`）           |

## 安装与使用

### Root（LSPosed）

1. 前往[release](https://github.com/weinaoa/BiliCharm/releases) / [CI](https://github.com/weinaoa/BiliCharm/actions) 安装 BiliCharm APK
2. 在 LSPosed 中启用 BiliCharm，作用域只勾选「哔哩哔哩」
3. 强行停止并重新打开哔哩哔哩。进入「我的 → 设置 → BiliCharm」，也可在 BiliCharm 桌面应用中点击「打开模块设置」
4. 调整功能选项后，点击「保存并重启」

### 免 Root（NPatch）

**仅建议使用 NPatch 本地模式**

1. 安装 [NPatch 管理器](https://github.com/7723mod/NPatch/releases)（适配目标为 1.1.0）和 模块([release版本](https://github.com/weinaoa/BiliCharm/releases) / [CI版本](https://github.com/weinaoa/BiliCharm/actions))
2. 在 NPatch 中选择官方哔哩哔哩 APK，使用「本地模式」修补并安装，保留原包名 `tv.danmaku.bili`
3. 打开 NPatch「管理 → 应用 → 哔哩哔哩 → 模块作用域」，勾选 BiliCharm，点击右下角的 ✓ 保存。保留管理器和模块应用
4. 强行停止并重新打开哔哩哔哩，进入「我的 → 设置 → BiliCharm」，调整选项后点击「保存并重启」

## 项目结构

- `app/src/main/` 存放 Android 模块和 LSPosed 入口
- `app/src/test/kotlin/` 存放 JVM 检查。
- `device-tests/` 独立的实机检查工程
- `gradle/` 存放 Gradle Wrapper
- `third_party/miuix-glass/` 存放项目使用的玻璃效果源码
- `tools/` 存放源码打包、图标导出和 APK 检查脚本

## 本地构建

构建前请准备：

- JDK 17 或更高版本；
- Android SDK Platform 37；
- Android SDK Build Tools 36.0.0。

本地和 CI 均使用 `git rev-list --count HEAD` 生成 `versionCode`。请完整克隆仓库，浅克隆先运行 `git fetch --unshallow`。使用 `tools/package_source.py` 打包的源码自带版本号。重复构建同一提交时版本号不变，`versionName` 仍在 `app/build.gradle` 中手动维护。

在项目根目录的 `local.properties` 中配置 Android SDK 路径，或设置相应的 SDK 环境变量。

Windows（PowerShell）：

```powershell
.\gradlew.bat :app:assembleRelease :app:lintRelease :app:jvmChecks
```

macOS / Linux：

```bash
./gradlew :app:assembleRelease :app:lintRelease :app:jvmChecks
```

两个渠道都使用 Release 构建，启用 R8 和资源裁剪。原始 APK 位于 `app/build/outputs/apk/release/`。配置正式签名后，构建会在 `app/build/outputs/distribution/` 下额外输出带版本号的 APK。

| 渠道    | 本地构建参数                 | 签名包路径格式                               |
| ------- | ---------------------------- | -------------------------------------------- |
| 正式版  | 默认                         | `release/BiliCharm-<version>.apk`            |
| 日常 CI | 追加 `-PbilicharmChannel=ci` | `ci/BiliCharm-<version>-<hash>-r<count>.apk` |

推送到 `main` 时自动构建 CI 版，版本名包含提交哈希前 7 位和提交数。正式发布前手动更新基础版本号，在 GitHub Actions 的 Build APK 中选择 `main` 和 `release` 即可生成正式包。工作流只上传构建产物，不创建 GitHub Release。

在项目根目录运行以下命令可生成源码 ZIP：

```bash
python tools/package_source.py
```

实机检查流程请参阅 [device-tests/README.md](device-tests/README.md)。


## 开发与贡献

作者目前学业科研任务较为繁重，项目更新与维护进度可能较慢，敬请谅解。

欢迎大家通过 PR 参与功能改进、问题修复与代码优化，共同完善 BiliCharm！

## 问题反馈
1. 提交 Issue 前，请至少花费 5 分钟进行自查与整理，确认已使用最新版本的BiliCharm，并核对当前哔哩哔哩客户端版本是否在模块支持范围内
2. 提交 Issue 时，建议尽可能提供以下信息：

- BiliCharm 模块版本；
- 哔哩哔哩客户端版本；
- Android 版本及设备型号；
- LSPosed 或 NPatch 版本及相关运行环境；
- 问题出现前后的操作步骤、预期结果和实际表现；
- 与问题相关的日志或截图。

公开日志前，请先删除或遮盖 Cookie、Token、账号信息、设备标识及其他个人敏感信息。请勿在 Issue 中提交账号密码或其他认证凭据。

反馈入口：[GitHub Issues](https://github.com/weinaoa/BiliCharm/issues)


## 参考项目

感谢以下项目：
- [pakku](https://github.com/xmcp/pakku.js) (弹幕合并)
- [bilibili-cleaner](https://github.com/festoney8/bilibili-cleaner") (评论过滤)
- [PiliPlus](https://github.com/bggRGjQaUbCoE/PiliPlus) (播放手势)
- [HyperModifier](https://github.com/AritxOnly/HyperModifier) (悬浮底栏)
- [Bilibili Evolved](https://github.com/the1812/Bilibili-Evolved) (弹幕空降)
- [bili-medal-sign](https://github.com/magicFeirl/bili-medal-sign) (粉丝勋章点亮)
- 等等

**没有这些优秀的项目就没有BiliCharm！**

## 许可证

本项目采用[GPLV3](LICENSE)许可

## 声明与使用须知

请在安装和使用前阅读以下内容：

1. **独立项目声明**：BiliCharm 是独立开发的第三方开源项目，并非哔哩哔哩官方产品，也未获得哔哩哔哩及其关联公司的授权、合作、赞助或背书。本项目与哔哩哔哩及其关联公司不存在隶属关系。项目名称及说明中提及「哔哩哔哩」，仅用于描述适配对象，不代表官方关联或认可。
2. **知识产权声明**：哔哩哔哩客户端、平台服务、商标标识、视听内容、图片、音频及其他相关资料的知识产权或其他合法权益，归其各自权利人所有。本项目不主张拥有上述权利，也不因发布本模块而取得相关授权。未经权利人许可，请勿利用本项目复制、传播或以其他方式使用受保护的内容或资源。
3. **功能与使用边界**：本项目的定位是对用户设备上的客户端界面和交互体验进行增强，不以破解会员权益、解锁付费内容、绕过区域限制、规避播放鉴权或其他版权保护及访问控制措施为目的，也不提供以此为目的的功能或技术方案。请勿将本项目用于未经授权的内容抓取、批量下载、转存、再分发，或用于其他侵犯第三方合法权益的活动。
4. **平台协议提示**：BiliCharm 不属于哔哩哔哩官方客户端或官方插件，不会改变用户与平台之间的服务协议关系。哔哩哔哩的用户协议及相关规则可能对修改客户端、挂接插件或使用第三方工具作出限制。安装或使用前，请自行阅读并评估平台现行协议及规则：[哔哩哔哩用户使用协议](https://www.bilibili.com/blackboard/protocal/licence.html)。
5. **使用者责任**：使用者应确保其安装、配置和使用行为符合所在地适用的法律法规、平台规则及第三方权利要求，并对自己的具体使用行为负责。请勿将本项目用于侵犯他人著作权、个人信息权益、商业秘密或其他合法权益的活动。
6. **软件风险与免责范围**：本模块依赖 LSPosed 或 NPatch，并会在哔哩哔哩客户端进程中运行。客户端或系统更新、模块配置及设备环境差异，可能导致功能异常、客户端闪退、数据异常或其他不可预见的问题。使用前请自行评估风险并做好必要备份。项目按现状提供，不保证持续兼容、无错误或适用于所有设备和使用场景；本条不排除或限制法律规定不得排除或限制的责任。
7. **权利通知**：如果权利人认为本项目中的特定代码、文档或其他内容可能侵害其合法权益，请通过 [GitHub Issues](https://github.com/weinaoa/BiliCharm/issues) 提供具体内容链接、权利依据及必要说明。作者将在收到可核实的通知后进行审查，并根据具体情况采取修改、限制访问、移除相关内容或其他适当措施。

本声明用于说明项目定位、使用边界及风险提示，不构成法律意见，也不能替代对项目具体代码、功能实现和实际使用行为的合规审查。声明内容不影响任何主体依法享有的权利或依法应承担的义务。
   
## 其他

各位也可使用以下模块，功能更加齐全：
- [BBZQ](https://github.com/HSSkyBoy/BBZQ)
- [Bilibili_Innocent_Lab](https://github.com/jichuo1/Bilibili_Innocent_Lab)

## 支持

如果 BiliCharm 对你有所帮助，欢迎点亮一颗 **Star ⭐**，这是对项目最简单、也是最直接的支持！

如果你有余力，也欢迎通过以下方式支持项目的持续开发与维护：

- **爱发电**：通过 [爱发电](https://ifdian.net/a/BiliCharm) 请作者喝一瓶可乐 🥤
- **微信 / 支付宝**：通过下方二维码给予支持

<table align="center">
  <tr>
    <td align="center"><img src="docs/images/wechat_pay.png" height="320" alt="微信收款" /></td>
    <td align="center"><img src="docs/images/alipay.jpg" height="320" alt="支付宝收款y" /></td>
  </tr>
</table>

请在赞助时备注昵称，以便收录到赞助名单中。

所有支持均出于自愿，请根据自身实际情况酌情选择。无论是否提供经济支持，都可以自由使用本项目。

**感谢每一份支持与鼓励！** ❤️
