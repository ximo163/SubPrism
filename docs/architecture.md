# 架构

## 数据流

```
Clash 点“更新”
  └─ 读取 content://<包名>.config/<口令>        data/ConfigProvider
       ├─ 以客户端标识拉取机场订阅，失败或关闭了拉取时用缓存   data/Repository、data/Fetcher
       ├─ 解析节点                               core/Source、core/ShareLinks
       ├─ 合并分组和规则                         core/Generator
       └─ 返回 YAML
```

## 为什么用 content:// 而不是本地端口

Clash Meta for Android 的配置来源除了 http 还支持 `content://`
（其源码 `core/src/main/golang/native/config/fetch.go`）。读取时系统会自动拉起 SubPrism 的进程，所以：

- 不需要前台服务常驻，也不怕被系统杀掉。
- 不开端口，同一局域网的其它设备访问不到。

导入用深链 `clash://install-config?url=…&name=…&update-interval=分钟`，由 Clash 的 `ExternalControlActivity` 处理。

代价：`content://` 没有响应头，所以 Clash 里看不到流量和到期时间，这些显示在 SubPrism 的订阅详情里。

## 本机链接

`data/LinkServer` 在 `127.0.0.1` 上提供同样的内容，由前台服务 `LinkService` 保活：切到 Clash 后，普通后台进程几秒内就会被系统冻结。
相比 `content://`，它能带响应头，Clash 里可以看到流量和到期时间；代价是更新时要开着 SubPrism。
**Clash Meta 2.11.31 起才有效**：更早的版本只对 `https://` 开头的地址读取流量信息（上游 8a0e8182 改掉），本机链接是 http，会被跳过。

**局域网访问**（`data/Lan.kt`，默认关）：每个地址各开一个套接字，不监听 `0.0.0.0`。原因有两个：

- 安卓的 Java 套接字监听 `0.0.0.0` 时会连 IPv6 一起监听，而手机流量下的 IPv6 往往是公网地址。
- 从 `127.0.0.1` 换成 `0.0.0.0` 要先关再开同一个端口。关闭时接收线程还停在 `accept` 里，内核要等它退出才释放端口，
  立即重开会报端口被占用（0.2.20 的问题）。现在本机的套接字一直不动；确实要关的，等接收线程退出才算关完。

换 Wi-Fi、开关热点没有统一的系统通知，所以打开局域网访问后每 3 秒核对一次地址，增减套接字。

**安全**：Provider 必须对外导出，因为 Clash 后台更新时没有临时授权。地址里有 256 位随机口令，不知道口令读不到内容。

## 目录

| 路径 | 内容 |
|---|---|
| `app/src/main/java/app/subprism/core` | 纯 Kotlin 逻辑，不依赖 Android，可直接单元测试 |
| `…/data` | 存储、网络、Provider、与 Clash 的对接 |
| `…/ui/kit` | 界面基础组件：主题、列表、导航、浮层 |
| `…/ui/screens` | 各页面 |
| `app/src/main/assets` | 内置规则，由脚本生成，见 [rules.md](rules.md) |

## 几个容易踩的点

- **Clash 拉取链接也走自己的规则**（mihomo `component/http/http.go` 经由 `inner.HandleTcp`），所以配置的第一条必须是 `127.0.0.1` 直连。
- **国行系统的应用列表权限** `com.android.permission.GET_INSTALLED_APPS`：未授权时系统不报错，只返回空列表，授权后必须重新读取（`data/InstalledApps.kt`）。
- **Clash Meta 2.11.28 之前**收到 `clash://install-config` 后先关掉自己再打开导入页，会被系统当作后台弹窗拦下（上游修复 6332a9b5）。对策是先打开它的主界面，再发导入请求（`data/Clash.kt`）。
- **YAML 在节点树上处理，不转成对象。** `password: 0123`、`short-id: 1e5` 按类型解析再写回会变样。
- **snakeyaml-engine 2.9 有越界 bug**：emoji 恰好跨越读取缓冲区边界时崩溃，因此缓冲区设为不小于全文长度（`core/Yaml.kt`）。
- **页面切换动画期间不要更新大块内容。** 先在后台准备好（`onIo`），再等 `navigator.awaitSettled()`，最后一次换上；规则最多有四万多条，在界面线程处理会明显掉帧。
- **策略 `@proxy`** 是内部记号，生成时换成主分组的名字，不会出现在配置里。
- **按应用分流** 用的是 `PROCESS-NAME,包名`，由 Clash 内核在安卓上按包名匹配。

## 界面风格

两种风格共用全部页面代码，差异只写在 `ui/kit` 里：颜色在 `Theme.kt`，结构差异在各组件内用 `telegram` 判断。
`ui/screens` 不应该出现按风格区分的布局。加新组件时，两种风格都要实现。

## 存储

`files/state.json` 保存全部状态（`data/AppState.kt`），`files/sources/<id>` 是订阅原文缓存。
自建订阅（`Subscription.own`，地址为空）的节点也存在 `files/sources/<id>`，格式是只有 `proxies` 的 Clash 配置（`core/OwnNodes.kt`），
所以生成、预览等后续流程不用区分来源；区别是它不是缓存，而是唯一的一份。
`files/requests.json` 是请求日志（`data/RequestLog.kt`），和状态分开存，坏了只丢日志。
订阅链接等同于密码，因此关闭了系统备份。
