# SubPrism

给机场订阅套上自己的分流规则，直接交给 Clash Meta for Android 使用。更新订阅时规则不会丢。

它取代了原来的这条链路：`subconverter 网页 → 25500 → 改端口到 9011 → helper → 再过一次 subconverter → Clash`。

## 怎么用

1. **订阅**页点右上角加号，粘贴机场链接。拉取失败就换一个“客户端标识”再试；机场具体返回了什么，在**设置 → 请求日志**里看。
   自己在 VPS 上搭的代理，直接把 `ss://`、`vmess://`、`vless://` 等分享链接粘贴进去，多台、多种协议可以放在一起，成为一份独立的订阅。
2. **分流**页选方案（内置 32 个 ACL4SSR 方案，或保留机场原规则），再加上自己的规则：
   - **应用**：从已安装的应用里多选，指定走代理、直连或拦截。
     换方案后分组对不上时，用**批量调整去向**一次改完，直连和拦截的不会混进来。
   - **域名和 IP**：域名后缀、关键词、IP 段、端口等。
   - **规则集**：从内置的 325 个规则集里挑。
   - **策略组**：例如新建一个只含日本节点的分组，再把某些规则指过去。
3. 把配置交给 Clash，二选一，只需做一次：
   - **复制链接**：在 Clash 里新建 URL 配置并粘贴。更新时要开着 SubPrism。Clash Meta 2.11.31 及以上还会显示流量和到期时间。
   - **导入 Clash Meta**：一键完成，更新时不需要开着 SubPrism；选择显示流量和到期时间的，则和复制链接一样要开着。

以后改了规则或想更新节点，在 Clash 里点更新即可。

首页顶部显示本机链接的监听状态：绿色为成功；红色表示端口被占用，点“换一个端口”后重新复制链接。

界面有 iOS 和 Telegram（改版前）两种风格，深浅色可以跟随系统或单独指定，都在**设置**里切换。

用其它 Clash 客户端也可以，复制链接即可。

想核对规则，点**预览最终规则**：按生效顺序列出每条规则和来源，可以直接搜完整域名；左右滑动切换到完整文件，按住右侧滑块快速翻页。也可以**导出配置文件**，自己添加的规则在 `rules:` 的开头。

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
