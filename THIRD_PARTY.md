# 思绪 · 许可与组件说明

极夜科工（Polar-Night Industry）制作与维护。联系邮箱 pn_industry@163.com。
本模组为非官方 Minecraft 作品，未经 Mojang 或 Microsoft 批准，与两者无关联。

## 项目许可

Copyright (c) 2026 极夜科工（Polar-Night Industry）

思绪的原创代码、说明和由本项目 `art/draw.mjs` 绘制的 26 张界面贴图按 [MIT](LICENSE) 许可提供。以上版权通知沿用 0.9.0。两个游戏版本的运行包均附有 `META-INF/LICENSE` 和 `META-INF/THIRD_PARTY.md`。

## 接口与依赖

- `src/wenjianApi/java/wenjian/api/ReadingTitles.java` 是极夜科工的[文件](https://github.com/Paralogos014/wenjian)提供的 MIT 接口，仅用于编译与测试。运行时由选装的文件模组提供实现。
- Minecraft、NeoForge、Mixin、开发映射和测试依赖由各自权利人提供，沿用各自的许可。思绪的运行包不内嵌这些组件。
- 源码仓库中的 Gradle 9.2.1 Wrapper 来自 [Gradle](https://github.com/gradle/gradle/tree/v9.2.1)，保留上游脚本声明，许可原文见 [Apache License 2.0](LICENSES/Apache-2.0.txt)。构建工具不随运行包分发。
