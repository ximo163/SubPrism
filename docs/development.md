# 开发与发布

## 测试

```bash
./gradlew testDebugUnitTest lintDebug
```

用真实订阅做本地验证（文件不要提交，`tmp/` 已被忽略）：

```bash
SUBPRISM_SAMPLE=/path/to/subscription.yml ./gradlew testDebugUnitTest
```

## CI

`.github/workflows/ci.yml`，推送 main 或提 PR 时运行：

1. **build**：单元测试、lint、构建，然后用 mihomo 内核（`mihomo -t`）逐个校验各方案生成的配置。
2. **emulator**：在模拟器里装上真正的 Clash Meta，跑 `FlowTest`：添加订阅、配规则、导入 Clash、由 Clash 取走配置。
   每一步的截图在产物 `shots` 里。随后对压缩后的 release 包做冒烟测试（`scripts/ci_release_smoke.sh`）：启动并读取一次配置。

## 签名

release 包的签名信息放在仓库根目录的 `keystore.properties`（已被 git 忽略）：

```properties
storeFile=路径
storePassword=
keyAlias=
keyPassword=
```

```bash
./gradlew assembleRelease
```

没有这个文件时（例如 CI）用 debug 签名，只供测试。**签名文件要自己备份，丢了就无法覆盖安装升级。**

debug 包的包名带 `.debug` 后缀，可以和正式版同时安装。
