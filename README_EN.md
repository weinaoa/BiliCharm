<div align="center">

# BiliCharm

**An Xposed module that enhances the interface and functionality of the Bilibili Android app**

[![Release](https://img.shields.io/github/v/release/weinaoa/BiliCharm?display_name=tag&style=flat&label=Release)](https://github.com/weinaoa/BiliCharm/releases/latest)
[![Stars](https://img.shields.io/github/stars/weinaoa/BiliCharm?style=flat&label=Stars)](https://github.com/weinaoa/BiliCharm/stargazers)
[![Downloads](https://img.shields.io/github/downloads/weinaoa/BiliCharm/total?style=flat&label=Downloads)](https://github.com/weinaoa/BiliCharm/releases)
![Platform](https://img.shields.io/badge/platform-Android%208.0%2B-3DDC84?style=flat&logo=android&logoColor=white)
[![License](https://img.shields.io/github/license/weinaoa/BiliCharm?style=flat&label=License)](LICENSE)

[Simplified Chinese](README.md) | [English](README_EN.md)

**⚠️ Note: This project is programmed with the help of AI—please proceed with caution if this concerns you!** **

</div>

## Feature Overview
|    Feature     |                                                                                                                       Description                                                                                                                        |
| :------------: | :------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------: |
|     System     |                                                                                        Immersive status/navigation bars; drag-and-share via Xiaomi "Super Island"                                                                                        |
|   Appearance   |                                                                                           Customizable bottom bar; floating controls; swipe-to-hide bottom bar                                                                                           |
|   "My" Page    |                                                                                                            Button / list style customization                                                                                                             |
|     Video      |                                                                                         Custom playback speeds; speed-lock while scrubbing; full-screen gestures                                                                                         |
|  Live Stream   | Media notifications (Xiaomi System); fan badge activation; gesture interaction blocking; hiding the arrow in the tablet-version danmaku (bullet comment) area; volume/brightness adjustment controls for the tablet-version video player |
|    Danmaku     |                                                                                               Danmaku navigation (jumping to specific points) and merging                                                                                                |
|    Comments    |                                                                                                       Precise timestamp display; comment filtering                                                                                                       |
| Diagnostics | Open Feature checks under Runtime diagnostics to inspect hook registration, callbacks and execution in the current process, filter issues and copy a report. |
| Other Features |                                                                                                                   Under development...                                                                                                                   |

**TIPs**:
> 1. Features are developed based on personal needs and specific requirements; I do not aim to replicate the feature sets of other similar modules.
> 2. This module does not provide hacks for premium memberships or unlocks for paid content.
> 3. Development is limited to features I personally use or find genuinely practical.
> 4. Developed with the help of AI; please report any issues regarding abnormal battery drain.

## Compatibility

| Item      | Requirements                                                           |
| --------- | ---------------------------------------------------------------------- |
| Client    | Official Bilibili app v9.10.0                                          |
| Android   | Android 8.0+; floating bottom bar requires Android 13 or higher        |
| Framework | LSPosed (root) or NPatch (no root, Android 9+), with libxposed API 102 |
| Scope     | Bilibili (`tv.danmaku.bili`)                                           |

## Installation & Usage

### Root (LSPosed)

1. Download and install the BiliCharm APK from the [Releases](https://github.com/weinaoa/BiliCharm/releases) or [CI](https://github.com/weinaoa/BiliCharm/actions) page.
2. Enable BiliCharm in LSPosed, ensuring that only "Bilibili" is selected within the module scope.
3. Force-stop and relaunch Bilibili. You can access the settings via "My" → "Settings" → "BiliCharm," or by tapping "Open Module Settings" within the standalone BiliCharm app.
4. After adjusting the desired features, tap "Save and Restart."

### No-Root (NPatch)

**Using NPatch in "Local Mode" is highly recommended.**

1. Install the [NPatch Manager](https://github.com/7723mod/NPatch/releases) (compatible with version 1.1.0) and the module ([Release version](https://github.com/weinaoa/BiliCharm/releases) / [CI version](https://github.com/weinaoa/BiliCharm/actions)).
2. In NPatch, select the official Bilibili APK, patch it using "Local Mode," and install it—ensure the original package name, `tv.danmaku.bili`, is retained.
3. In NPatch, go to "Manage" → "Apps" → "Bilibili" → "Module Scope," check "BiliCharm," and tap the ✓ icon in the bottom-right corner to save. Keep both the NPatch Manager and the BiliCharm module app installed.
4. Force-stop and relaunch Bilibili. Navigate to "My" → "Settings" → "BiliCharm," adjust your preferred options, and tap "Save and Restart."

## Project Structure

- `app/src/main/`: Contains the Android module and the LSPosed entry point.
- `app/src/test/kotlin/`: Contains JVM-based checks.
- `device-tests/`: A standalone project for on-device testing.
- `gradle/`: Contains the Gradle Wrapper.
- `third_party/miuix-glass/`: Contains source code for the "glass" (frosted glass) effect used in the project.
- `tools/`: Contains scripts for packaging source code, exporting icons, and performing APK checks.

## Local Build

Before building, ensure you have the following installed:

- JDK 17 or higher;
- Android SDK Platform 37;
- Android SDK Build Tools 36.0.0.

Local and CI builds use `git rev-list --count HEAD` for `versionCode`. Use a full clone or run `git fetch --unshallow` in a shallow clone. Source archives created by `tools/package_source.py` include the version code. Rebuilding the same commit keeps that code. Update `versionName` manually in `app/build.gradle`.

Configure the Android SDK path in the `local.properties` file located in the project root, or set the corresponding SDK environment variables.

Windows (PowerShell):

```powershell
.\gradlew.bat :app:assembleRelease :app:lintRelease :app:jvmChecks
```

macOS / Linux:

```bash
./gradlew :app:assembleRelease :app:lintRelease :app:jvmChecks
```

Both channels use the Release build with R8 and resource shrinking. The original APK stays in `app/build/outputs/apk/release/`. With release signing configured, the build also exports a versioned APK under `app/build/outputs/distribution/`.

| Channel | Local build option             | Example signed APK path              |
| ------- | ------------------------------ | ------------------------------------ |
| Release | Default                        | `release/BiliCharm-1.2.0.apk`        |
| CI      | Append `-PbilicharmChannel=ci` | `ci/BiliCharm-1.0.0-c146851-r10.apk` |

Pushes to `main` build the CI version with the first seven characters of the commit hash and the commit count. For a release, update the base version manually and run Build APK on `main` with the `release` channel selected. The workflow uploads the artifact without publishing a GitHub Release.

To generate a ZIP archive of the source code, run the following command from the project root:

```bash
python tools/package_source.py
```

For information on the on-device testing process, please refer to [device-tests/README.md](device-tests/README.md).

## Development and Contributions

The author is currently occupied with heavy academic and research commitments; please understand that updates and maintenance for this project may be slower than usual.

Contributions via Pull Requests (PRs)—including feature enhancements, bug fixes, and code optimizations—are welcome. Let’s work together to improve BiliCharm! ## Reporting Issues
1. Before submitting an issue, please take at least 5 minutes to review and organize your report. Ensure you are using the latest version of BiliCharm and verify that your current Bilibili client version is supported by the module.
2. When submitting an issue, please provide as much of the following information as possible:

- BiliCharm module version;
- Bilibili client version;
- Android version and device model;
- LSPosed or NPatch version and relevant runtime environment;
- Steps taken leading up to the issue, the expected outcome, and the actual result;
- Logs or screenshots related to the issue.

Before sharing logs publicly, please remove or redact any cookies, tokens, account information, device identifiers, or other sensitive personal data. Do not include account passwords or other authentication credentials in your issue report.

Submit issues here: [GitHub Issues](https://github.com/weinaoa/BiliCharm/issues)


## References

Special thanks to the following projects:
- [pakku](https://github.com/xmcp/pakku.js) (Danmaku merging)
- [bilibili-cleaner](https://github.com/festoney8/bilibili-cleaner") (Comment filtering)
- [PiliPlus](https://github.com/bggRGjQaUbCoE/PiliPlus) (Playback gestures)
- [HyperModifier](https://github.com/AritxOnly/HyperModifier) ​​(Floating bottom bar)
- [Bilibili Evolved](https://github.com/the1812/Bilibili-Evolved) (Danmaku "jump-to" feature)
- [bili-medal-sign](https://github.com/magicFeirl/bili-medal-sign) (Fan medal activation)
- And others.

**BiliCharm would not exist without these excellent projects!**

## License

This project is licensed under the [GPLv3](LICENSE).

## Disclaimer and Terms of Use

Please read the following information before installation and use:

1. **Independent Project Disclaimer**: BiliCharm is an independently developed, third-party open-source project. It is not an official Bilibili product, nor is it authorized, partnered with, sponsored, or endorsed by Bilibili or its affiliates. This project has no affiliation with Bilibili or its affiliates. References to "Bilibili" in the project name or documentation are used solely to identify the target platform and do not imply any official association or endorsement.
2. **Intellectual Property Rights**: Intellectual property rights and other legal interests in the Bilibili client, platform services, trademarks, logos, audiovisual content, images, audio, and other related materials belong to their respective owners. This project does not claim ownership of these rights, nor does the release of this module grant any related authorization. Please do not use this project to copy, distribute, or otherwise utilize protected content or resources without permission from the rights holders.
3. **Scope of Functionality**: This project is designed to enhance the user interface and interactive experience of the client on the user's device. It is not intended for—nor does it provide features or technical solutions for—bypassing membership requirements, unlocking paid content, circumventing regional restrictions, evading playback authentication, or otherwise undermining copyright protection and access control measures. Please do not use this project for unauthorized content scraping, bulk downloading, unauthorized storage, redistribution, or any other activities that infringe upon the legal rights of third parties.
4. **Platform Agreement Notice**: BiliCharm is neither an official Bilibili client nor an official plugin; it does not alter the service agreement between the user and the platform. Bilibili’s User Agreement and related policies may impose restrictions on modifying the client, integrating plugins, or using third-party tools. Before installing or using this project, please review and evaluate the platform's current agreements and rules: [Bilibili User Agreement](https://www.bilibili.com/blackboard/protocal/licence.html).
5. **User Responsibility**: Users are responsible for ensuring that their installation, configuration, and usage comply with all applicable local laws and regulations, platform rules, and the rights of third parties. Users assume full responsibility for their own specific actions and usage. Please do not use this project for any activities that infringe upon the copyrights, personal information rights, trade secrets, or other legal rights of others.
6. **Software Risks and Disclaimer**: This module relies on LSPosed or NPatch, and it operates within the Bilibili client process. Updates to the client or the operating system, module configurations, or variations in device environments may lead to functional anomalies, app crashes, data irregularities, or other unforeseen issues. Please assess the risks and perform necessary backups before use. This project is provided "as is," with no guarantees regarding continued compatibility, error-free operation, or suitability for all devices and use cases. Nothing in this section excludes or limits any liability that cannot be excluded or limited under applicable law.
7. **Notice of Rights**: If a rights holder believes that specific code, documentation, or other content within this project infringes upon their legal rights, please submit a report via [GitHub Issues](https://github.com/weinaoa/BiliCharm/issues), including a link to the relevant content, the legal basis for your claim, and any necessary supporting information. Upon receiving a verifiable notice, the author will review the matter and take appropriate action—such as modifying the content, restricting access, or removing the material—depending on the circumstances.

This statement serves to clarify the project's scope, usage boundaries, and associated risks. It does not constitute legal advice and cannot replace a compliance review of the project's specific code, functional implementation, or actual usage. This statement does not affect any rights held or obligations owed by any party under the law.

## Alternatives

You may also consider the following modules, which offer a more comprehensive set of features:
- [BBZQ](https://github.com/HSSkyBoy/BBZQ)
- [Bilibili_Innocent_Lab](https://github.com/jichuo1/Bilibili_Innocent_Lab)

## Support

If you find BiliCharm helpful, please consider giving it a **Star ⭐**—it’s the simplest and most direct way to show your support!

If you’d like to contribute further, you can also help support the ongoing development and maintenance of the project through the following channels:

- **Aifadian (爱发电)**: Buy the author a soda 🥤 via [Aifadian](https://ifdian.net/a/BiliCharm).
- **WeChat / Alipay**: Provide support by scanning the QR codes below.

<table align="center">
<tr>
<td align="center"><img src="docs/images/wechat_pay.png" height="320" alt="WeChat Pay" /></td>
<td align="center"><img src="docs/images/alipay.jpg" height="320" alt="Alipay" /></td>
</tr>
</table>

Please include your nickname when making a contribution so that it can be added to the list of sponsors.

All contributions are entirely voluntary; please decide based on your own circumstances. You are free to use this project regardless of whether or not you choose to provide financial support.

**Thank you for all your support and encouragement!** ❤️
