# 许可与来源

除另有标注外，本仓库的原创源码适用 [Mozilla Public License 2.0](LICENSE)。改编文件沿用各自的上游许可和署名。 [完整的第三方许可与署名](app/src/main/resources/META-INF/notices/THIRD_PARTY_NOTICES.md)

> This Source Code Form is subject to the terms of the Mozilla Public License, v. 2.0. If a copy of the MPL was not distributed with this file, You can obtain one at https://mozilla.org/MPL/2.0/.

## 上游依赖

- 桌面设置使用 AndroidX Activity Compose 和 Jetpack Compose，适用 Apache-2.0。 [AndroidX 源码](https://github.com/androidx/androidx) · [许可](app/src/main/resources/META-INF/notices/Apache-2.0.txt)
- [AndroidSVG 1.4](https://github.com/BigBadaboom/androidsvg/tree/Release_1.4) 用于渲染自选的静态 SVG 图标，适用 [Apache-2.0](https://github.com/BigBadaboom/androidsvg/blob/Release_1.4/LICENSE)。
- 图片取色和色阶生成使用 [MaterialKolor 4.1.1](https://github.com/jordond/MaterialKolor/tree/4.1.1)（[MIT](app/src/main/resources/META-INF/notices/MaterialKolor-MIT.txt)）的取色模块。该模块源自 Google 的 [Material Color Utilities](https://github.com/material-foundation/material-color-utilities)，保留 [Apache-2.0](https://github.com/jordond/MaterialKolor/blob/4.1.1/material-color-utilities/src/commonMain/kotlin/com/materialkolor/LICENSE) 许可。
- `io.github.libxposed:service:102.0.0` 提供 LSPosed 模块设置与远程偏好存储，适用 Apache-2.0。 [libxposed Service 源码](https://github.com/libxposed/service/tree/102.0.0) · [许可](https://github.com/libxposed/service/blob/102.0.0/LICENSE)
- `io.github.itoseo:coui:17.0.2` 在构建时从 Maven Central 获取。该库的原创源码适用 MPL-2.0，库内的第三方资源保留各自的权利声明。 [COUI-Kit 许可与来源](https://github.com/ItosEO/COUI-Kit/blob/v17.0.2/NOTICE)
- 分段、分页和其他绘制及动画细节参考 suqi8/coui。移植部分保留 Apache-2.0 与原署名。 [suqi8/coui 许可](https://github.com/suqi8/coui/blob/0f870e322242f25de6302e4cee6760146d014da0/LICENSE)
- 区域模糊代码参考 MOS液态输入，保留 Apache-2.0 与原署名。 [MOS液态输入署名](https://github.com/superboyyy/mos-input-glass/blob/30cefd98fa0324073727bc7dba9288c2024c7503/NOTICE)
- 0.4.6 的工具页转场参考 Material Components for Android 的顺序淡入淡出。
  [FadeThroughProvider](https://github.com/material-components/material-components-android/blob/ca5b9e4ca22b23adc8f50e178f267793ac741ca4/lib/java/com/google/android/material/transition/FadeThroughProvider.java) · [Apache-2.0](https://github.com/material-components/material-components-android/blob/ca5b9e4ca22b23adc8f50e178f267793ac741ca4/LICENSE)
- 浅色键盘底板的配色参考 Apple iOS 27 UI Kit 和 Apple 的键盘图示。 [Apple UI Kit](https://www.sketch.com/s/04c24d8b-38fb-4afb-8836-36617e022f02/f/DE3EB3A7-81F3-4C60-90E3-BDBDBF201EB0#Inspect) · [Virtual Keyboards](https://developer.apple.com/design/human-interface-guidelines/virtual-keyboards)

## 图标与截图

可选的 OPPO、Apple 和小米图标来自提供的 SVG 文件。各品牌标识的权利归相应权利人所有，项目的源码许可不授予商标使用权。

README 的截图展示模块运行效果。画面中的输入法名称、标识和原有 UI 归相应权利人所有。
