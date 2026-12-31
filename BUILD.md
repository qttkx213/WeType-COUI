# 构建与开发

## 环境

- JDK 21。将 `JAVA_HOME` 指向 JDK 目录。
- Android SDK。将 `ANDROID_HOME` 指向 SDK 目录，并安装 `platforms;android-37.2` 和 `build-tools;36.0.0`。
- 第一次构建需要联网下载 Gradle 和项目依赖。构建模块只需本仓库的源码与公开依赖。
- COUI-Kit 固定为 Maven Central 的 `io.github.itoseo:coui:17.0.2`。该版本最低要求编译 SDK 37.1、AGP 9.1.0 或以上。项目使用 AGP 9.2.1。 [对应版本的兼容说明](https://github.com/ItosEO/COUI-Kit/blob/v17.0.2/docs/guide/compatibility.md)

## 构建

在仓库根目录运行。Windows 使用 PowerShell 7。

```powershell
.\gradlew.bat :app:testDebugUnitTest :app:assembleDebug
```

macOS 或 Linux 使用仓库自带的 Gradle Wrapper。

```sh
sh ./gradlew :app:testDebugUnitTest :app:assembleDebug
```

Windows 也可运行 `build.ps1`。该脚本默认使用仓库旁边的 `AndroidBuild` 目录，里面放 `android-sdk` 和 `jdk/jdk-21*`。工具另有位置时使用 `-ToolsRoot` 指定。

```powershell
./build.ps1 -ToolsRoot 'D:\AndroidBuild'
```

输出位于 `app/build/outputs/apk/debug/app-debug.apk`。编译版本由 `app/build.gradle.kts` 指定。默认构建启用 R8 优化，保留调试证书签名；需要调试时添加 `-PwetypeDebuggable=true`。覆盖安装要核对包名、签名和版本码。

## 代码入口

| 文件 | 作用 |
| --- | --- |
| `WeTypeModule.java` | LSPosed 入口、输入法窗口生命周期及应用窗口模糊和动画兼容 |
| `HostResources.java`、`HostMembers.java` | 按资源名和方法签名匹配输入法内部接口 |
| `ModuleSettings.kt`、`KeyboardRuntime.kt`、`HotUpdateBlocker.java` | 桌面与 LSPosed 设置、键盘状态和 RFix 热补丁拦截 |
| `ModuleUpdateCheck.kt`、`ModuleRelease.kt` | 手动检查 GitHub 正式版，核对版本号和 APK 下载链接 |
| `KeyboardAppearance.kt`、`BoardPages.kt`、`BoardAppearance.kt`、`BoardPreview.kt` | 键盘自定义页面、键位、样式继承与预览 |
| `KeyboardBackup.kt`、`AppearanceSlots.kt` | 配置文件导入导出和槽位管理 |
| `DynamicColorActivity.kt`、`ImageSwatches.kt`、`BoardTones.kt` | 取色设置、图片取色和深浅色配色 |
| `BoardPicture.kt`、`PictureGlass.kt`、`PictureLayer.kt` | 自定义底图和分层模糊 |
| `KeyboardStyle.java`、`KeyboardBackdrop.java`、`KeyboardPanelLight.kt` | 材质挂载、系统底板模糊和轮廓光 |
| `IconButtonMotion.kt`、`DrawHooks.java`、`KeyboardLayers.java` | 触摸反馈、自绘键接入和拖起组件绘制 |
| `CouiBackdropBlur.java`、`CandidateGridBackdrop.java` | 同窗采样和展开候选删除键模糊 |
| `ListEdgeFade.java`、`GroupCard.java` | 候选与卡片列表边缘的渐隐、剪贴板与常用语卡片材质 |
| `CouiSegmentButton.kt`、`SegmentedTabs.kt`、`SymbolCategories.kt`、`KeyboardControls.kt` | 分段、滑选、表情和数字符号 |
| `ExpandedCandidates.kt`、`CandidateSyllables.kt`、`CandidateStrokes.kt` | 候选键、音节分页和首笔画筛选 |
| `ClipboardRows.kt`、`ClipboardPreviewControls.java`、`ToolbarPager.kt`、`PageMotion.java` | 复制预览、功能卡分页和工具面板交叉淡化 |

源码位于 `app/src/main/java/local/wetype/couiglass/`。当前在微信输入法 4.0.2（`60201`）实机验收。模块不再按单个版本码启停；遇到无法识别的接口时，相关功能可能回退到输入法原样。适配新版本时，先核对布局、资源名和方法签名，再验证输入与页面切换。

## 验收

- 用测试底图将背景模糊度设为 0%，切换全局按键模糊度，核对键面与键缝。切换深浅色和动态取色，长按滑选时检查选中块覆盖的字色。
- 修改一个按键并导出配置，导入空槽位后重命名、切换并重新打开，核对图片、按键和预览。用测试图片，避免在配置文件里带入个人内容。
- 在 ColorOS 17 用目标输入法测深浅色、按键回弹、候选左栏、复制预览四向拖动、符号栏触边和工具页进退。检查功能页开合时表头和两侧按钮是否完整，主键盘的页面是否直接切换。
- 在候选、剪贴板和常用语列表的边缘停在半行，检查文字与键面同步渐隐、完整行清晰。横滑长文字和侧滑菜单，检查滚动与点击。
- 临时关闭系统模糊，检查键盘底色、圆角和文字对比度。关闭系统动画时，检查一步切换和手指跟手。检查完成后恢复设备设置。
- 在微信输入框打开表情页，检查表情无单格圆角底；横滑、点选、分类、删除和返回均保持正常。
- 从桌面和 LSPosed 打开设置，检查键帽切换、热更新开关、待重启状态和重启结果。复测浮窗缩放、手写符号翻页、剪贴板右侧左滑与快捷词。
- 查模块加载时，在 LSPosed 日志中搜索 `WeTypeCOUI`，核对宿主版本、资源识别和材质初始化。开启热更新拦截时，可在冷启动日志中查 `WeType RFix startup load blocked`。
- 核对 APK 中的 LSPosed 入口与许可文本。打包时会收缩未使用的资源，上游资源适用各自的权利声明。 [资源来源](https://github.com/ItosEO/COUI-Kit/blob/v17.0.2/coui/RESOURCE_SOURCES.md)
