# 内置规则

`app/src/main/assets` 下的内容全部由脚本生成，不要手改：

```bash
python scripts/sync_rules.py <subconverter 仓库目录>
```

- `catalog.json`：方案（来自 `base/config/ACL4SSR*.ini`）和规则集目录。
- `rules/**.list`：清洗后的规则，每行 `类型,值[,no-resolve]`。

脚本做的处理：

- 丢弃 Clash 不支持的类型（`USER-AGENT`、`URL-REGEX` 等），去掉注释和重复行。
- 方案里的在线规则地址换成内置的同名文件；有找不到的文件、未定义的策略会直接报错退出。
- 内容完全相同的方案只保留一个。

更新后跑一遍 `./gradlew testDebugUnitTest`，会逐个方案检查生成的配置。

## 接入新的规则仓库

例如最新的 ACL4SSR：在 `sync_rules.py` 的 `SOURCES` 里加来源名，并让 `main()` 多遍历一个目录。
App 侧不需要改动，规则库页面按 `source` 自动分组。

规则集的 `path` 会存进用户的配置里，已有的 `path` 不要改名或删除。
