# 思绪 · Thoughts 0.3.0

在 Minecraft 背包里打开「思绪」「决策」或「计算器」，把物品、文字和待办连成一张图，安排提醒，或为同一个计划画出几种走法。

## 安装与隐私

适用于 Minecraft 1.21.1 和 NeoForge 21.1.247。把 `thoughts-0.3.0.jar` 放进客户端的 `mods` 目录即可使用个人功能。接收服务器定向发送的信件或资料时，服务端也要安装本模组。

手记和备份以明文存放在游戏目录的 `thoughts/notebooks/`。分享整合包时请排除该目录，录屏时请使用示例手记。

## 从源码构建

使用 JDK 21 和 Gradle 9.2.1。在项目根目录执行 `./gradlew build`（Windows 使用 `gradlew.bat build`），该命令会运行单元测试。测试会读取 `docs/examples/thoughts-templates.sample.json`。成品位于 `build/libs/thoughts-0.3.0.jar`。


## 重新绘制界面资源

使用 Node.js 在根目录运行 `node art/draw.mjs` 可重新绘制界面贴图。构建时可直接使用仓库内的 PNG。

## 许可与署名

© 2026 极夜科工（Polar-Night Industry）。本项目原创代码采用 [MIT 许可](LICENSE)。使用或再分发时请保留版权和许可声明。另见[第三方组件说明](THIRD_PARTY.md)。
