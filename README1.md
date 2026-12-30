# SubPrism

给机场订阅套上自己的分流规则，直接交给 Clash Meta for Android 使用。更新订阅时规则不会丢。

它取代了原来的这条链路：`subconverter 网页 → 25500 → 改端口到 9011 → helper → 再过一次 subconverter → Clash`。

## 怎么用

1. **订阅**页点右上角加号，粘贴机场链接。拉取失败就换一个“客户端标识”再试。
2. **分流**页选方案（内置 32 个 ACL4SSR 方案，或保留机场原规则），再加上自己的规则：
   - **应用**：从已安装的应用里多选，指定走代理、直连或拦截。
   - **域名和 IP**：域名后缀、关键词、IP 段、端口等。
   - **规则集**：从内置的 325 个规则集里挑。
   - **策略组**：例如新建一个只含日本节点的分组，再把某些规则指过去。
3. 回到订阅，点**导入 Clash Meta**，在 Clash 里保存。只需导入一次。

以后改了规则或想更新节点，在 Clash 里点更新即可。Clash 的自动更新同样有效。

界面有 iOS 和 Telegram（改版前）两种风格，在**设置**里切换。

不用 Clash Meta 的话，可以在订阅详情里**导出配置文件**。

## 开发

需要 JDK 17 和 Android SDK（platform 35、build-tools 34.0.0），在 `local.properties` 里写 `sdk.dir`。

```bash
./gradlew testDebugUnitTest lintDebug assembleDebug
```

- 需求与行为约定：[specs/](specs/)
- 架构、构建、规则更新：[docs/](docs/)

## 规则来源

内置规则取自 [subconverter](https://github.com/tindy2013/subconverter)（GPL-3.0），其中包含
[ACL4SSR](https://github.com/ACL4SSR/ACL4SSR)（CC BY-SA 4.0）、DivineEngine、lhie1、NobyDa 的规则。
