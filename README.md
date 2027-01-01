# SeverEssentials
该模组提供开Fabric服所需的常用功能，需要[luckperms](https://modrinth.com/mod/luckperms)作为前置

## 构建

使用 JDK 25 运行 `./gradlew build`，构建并测试 Minecraft 26.4 和 26.4.1。只构建一个版本时，运行例如 `./gradlew :26.4:build`。模组 JAR 位于 `versions/<Minecraft 版本>/build/libs/`，文件名包含目标 Minecraft 版本。GitHub Actions 会分别上传各版本的模组 JAR。

两个子项目共用 `src/` 下的源码、资源和测试。各版本的 Fabric API 依赖位于 `versions/<Minecraft 版本>/build.gradle`。

## 命令
### home系列命令
* /home 返回设置出生点的位置（或参数所指定的传送点）
* /sethome 设置一个家
* /back 返回死亡位置
* /delhome 删除一个家
### tpa系列命令
* /tpa 请求传送到别人那里
* /tpahere 请求别人传送到你这里
* /tpaccept 接受传送请求
* /tpdeny 拒绝传送请求
### warp系列命令
* /warp 传送到传送点
* /setwarp 设置传送点
* /delwarp 删除传送点
### essperm系列命令
* /serveressentials essperm command 为一个命令指派一个权限节点（下级命令需有上级命令权限才能使用）
  权限节点通过 Fabric Permission API v1 检查。设置时使用带引号的 `"namespace:path"`（如 `"serveressentials:tasks.moderate"`，对应 LuckPerms 的 `serveressentials.tasks.moderate`），使用 `-` 恢复原版权限。升级时请清空旧的 `config/Essentials/permission.json`，再按新格式重新配置。
  自定义权限只替代玩家来源的 OP 门槛，不会改变命令对来源的限制。非玩家来源即使用 `execute as` 选中玩家，也仍按命令原有规则检查。
* /serveressentials essperm usermod 修改一个管理员的信息（管理级别、是否无视玩家人数上限）
### 杂项命令
* /hat 互换手中物品与头盔物品栏
* /fly 开启飞行模式（仅生存与冒险模式）
* /afk 告诉他人你正在挂机
* /ping 显示延迟
* /sit 坐地上
* /fwhitelist 管理基岩版玩家的原版白名单（需配置并启用）（Floodgate 与 LuckPerms 冲突，因此需要这个命令来 polyfill Floodgate 的白名单功能）
### serveressentials系列命令
* `/serveressentials gui` 打开原版菜单，按玩家当前权限显示私有和公共地点、玩家传送和常用功能。上次死亡地点保存后会出现在私有地点列表中。有待处理的传送请求时，主菜单和玩家传送页都会把有权使用的接受、拒绝按钮排在最前面。
* 子页页脚的返回按钮和 Esc 都会回到上一级。在首页按 Esc 关闭菜单。
* 数据包可用 `/dialog show <玩家> serveressentials:gui_main` 按该玩家的当前权限打开首页。菜单文案可以在 `config/Essentials/translation.json` 的 `gui*` 字段中修改。
* 原版快捷操作键默认是 G。静态首页按配置显示按钮，执行按钮命令时使用玩家的实时权限。有待处理的传送请求时，快捷操作切换到 `serveressentials:gui_main_with_tpask`。若有多个快捷操作，先从原版列表中选择 ServerEssentials。
* 手册入口需要 `config/Essentials/manpages/_index.txt`。`/man [entry]` 将手册显示在聊天栏，`/serveressentials gui man [entry]` 将手册显示在菜单中。
* 手册内可用 `\see(example.page){查看条目}` 链接其他条目，Java 版可点击正文打开条目。`\url(https://example.com){查看网页}` 创建网页链接。基岩版手册菜单在正文下方为每个 `\see` 和 `\url` 显示按钮。条目按钮直接打开对应页面，网页按钮打开预填网址的表单，可复制到浏览器。
* /serveressentials reload 重新加载配置文件（命令权限除外）
* `/serveressentials config` 将当前生效的配置导出到 `config/Essentials/config.json.default`，补齐省略字段的默认值。
* /serveressentials update 将配置文件更新到最新版本的格式
* `/serveressentials run-on <server_name> "command" [store result|success ...] [then <command>]` 异步执行邻接服务器上的命令。受理时立即返回 1，服务器未配置或命令未获允许时返回 0。对端返回后在本服写入可选的存储目标，再以原命令来源执行可选的 `then` 命令。

邻接服务器在 `config/Essentials/config.json` 中配置。为某一项填写 `velocityName` 后，主菜单的「其他子服」会列出该名称，Java 版点击后由客户端发送 `/server <velocityName>`。基岩版按钮提供预填的命令，可以复制到聊天栏执行。使用 Velocity 时，名称需与代理中注册的名称一致。未设置或留空的子服不会出现在列表。

功能开关也位于 `config/Essentials/config.json`。以下开关默认都是 `false`，改动后重启服务端生效。

- `taskEnabled` 启用工程任务和 `/task`。同时开启 `guiEnabled` 时，主菜单会显示「工程列表」。
- `guiEnabled` 启用 ServerEssentials 菜单和快捷入口。Java 版使用原版对话框，Floodgate 识别到的基岩版玩家使用原生表单。
- `floodgateFixEnabled` 在同时安装 FabricProxy-Lite 和 Floodgate 时启用 Velocity 登录转发兼容补丁。使用 Velocity 的现代转发模式。在代理端 Floodgate 配置 `send-floodgate-data: true`，并让代理端与后端 Floodgate 使用匹配的密钥。[参考补丁](https://github.com/DeltAndy123/FabricProxy-Lite-Floodgate/commit/fd70d0dba2a0ad085658a18ba15945fff2646e71)
- `fwhitelistEnabled` 启用本模组的 `/fwhitelist`。安装 Floodgate 时，该开关同时关闭后端 Floodgate 对同名命令的注册。

同一文件中的 `quickMenu` 和 `quickMenuWithTpask` 分别配置两份 G 键首页。每项包含 `label` 和 `command`，按钮按数组顺序显示。两个字段各有默认值，可以用 `/serveressentials config` 查看。设为 `[]` 可以使用空首页。配置在服务端重启后生效。

```json
{
  "quickMenu": [
    {"label": "地点", "command": "/serveressentials gui open locations"}
  ],
  "quickMenuWithTpask": [
    {"label": "接受传送请求", "command": "/tpaccept"},
    {"label": "拒绝传送请求", "command": "/tpdeny"},
    {"label": "地点", "command": "/serveressentials gui open locations"}
  ]
}
```

基岩版可用 `/serveressentials gui` 打开动态菜单，或用 `/serveressentials gui quick` 打开快捷表单。快捷表单与 Java 版 G 键菜单共用 `quickMenu`、`quickMenuWithTpask` 和待处理传送请求状态，按钮命令以点击玩家的身份执行。

```json
{
  "runOnPermissionLevel": 2,
  "adjacentServers": {
    "survival": {
      "host": "127.0.0.1",
      "port": 25575,
      "password": "example",
      "velocityName": "survival",
      "allow": ["list", "time query (day|daytime|gametime)"]
    }
  }
}
```

对端需启用 BetterRcon。`allow` 的正则表达式匹配整条命令，比较时去除可选的开头斜杠。存储目标使用原版 `execute store` 语法，支持 `score`、`bossbar`、`entity`、`block` 和 `storage`。下面的命令把对端天数写入本服计分板，再读取该分数。

```mcfunction
serveressentials run-on survival "time query day" store result score #remote days then scoreboard players get #remote days
```

`runOnPermissionLevel` 为最低 OP 等级（0–4，默认 2）。设为 5 或更高时，所有来源（含控制台）均不能执行；负值无效，也会禁用命令。在数据包函数中使用时，`function-permission-level` 也须达到该门槛。

连接会复用到关服或对端断开。连接失败会写入日志，本次请求到此结束，无存储或 `then` 操作。每条连接保留最近 256 个已完成请求的输出路由，用于转发迟到的输出。

BetterRcon 客户端可用 `/serveressentials better-rcon-with-return-and-json time query day` 获取原始聊天组件。类型 5 的包体为 UTF-8 JSON。`better-rcon-with-return` 也直接接子命令。两个返回命令都使用同一种类型 3 包体，先发送 4 字节小端有符号整数，再发送 1 字节成功标志（0 或 1）。

### 原版换服 `/server`

在 `config/Essentials/config.json` 的 `adjacentServers` 中配置换服入口。`/server` 列出当前客户端可用的目标，`/server <名称>` 使用邻接服务器的配置键并支持 Tab 补全。Java 版可点击列表中的服名切换。

```json
{
  "adjacentServers": {
    "survival": {
      "transferHost": "survival.example.net",
      "transferPort": 25565,
      "bedrockTransferHost": "bedrock-survival.example.net",
      "bedrockTransferPort": 19132
    }
  }
}
```

`transferHost` 是 Java 玩家可达的地址，目标服需设 `accepts-transfers=true`。`bedrockTransferHost` 是基岩版玩家可达的 Geyser 地址，由 Floodgate 发起换服。两个端口字段使用无符号整数，有效值为 1 至 65535，省略时分别使用 25565 和 19132。

列表和错误提示可在 `config/Essentials/translation.json` 中通过 `serverTargets`、`serverTargetSeparator`、`serverNoTargets`、`serverUnavailable` 和 `serverTransferFailed` 修改。可用 `/serveressentials reload` 应用配置和翻译。

### 跨服公聊

在 `adjacentServers` 的目标项中设置 `chat: true`，本服通过该项的 `host`、`port` 和 `password` 把普通公聊发送给对端 BetterRcon。需要双向互通时，两服各自配置对方。玩家在对端聊天栏中会看到来源前缀。

在发言所在服创建 UTF-8 文件 `config/Essentials/manpages/_server_chat_prefix.txt`，使用 `/man` 的文本语法。比如生存服可以填写 `\color(gray){[生存]} `，末尾空格用来隔开前缀和玩家名。`\player{}` 可插入发言者名称。缺少文件时使用 `[跨服] `，空文件表示空前缀。可用 `/serveressentials reload` 重载。

### 工程列表

通过主菜单打开。登录玩家可以搜索和浏览公开工程，认领开放任务，在「我的任务」提交完成。工程负责人可以添加子任务、指派在线玩家、验收或退回。子任务全部验收后，父任务才能提交结项。截止日期按 UTC 当天结束计算，执行人上线时会收到自己的逾期汇总。

发布工程使用权限节点 `serveressentials.tasks.publish`。跨工程管理及归档、恢复使用 `serveressentials.tasks.moderate`。两者默认允许 OP 等级 2 及以上玩家使用，可用 LuckPerms 调整。

聊天栏输入 `/task` 或 `/task overview` 查看临期、逾期和高优先级任务，`/task help` 显示完整用法。任务参数支持 UUID 或点路径，例如 `/task detail '女巫塔.铺地板'`。中文或含空格的路径用单引号，例如 `'女巫塔.铺黑色玻璃 地板'`。同名或标题本身包含点号的任务可通过 UUID 操作。按 Tab 可补全任务路径、玩家名和常用参数。批量指派或移除时，每个玩家名都可以单独补全。

| 操作 | 子命令 |
| --- | --- |
| 浏览 | `list [页码]`、`list-all [任务或 -all] [页码]`、`detail <任务>`、`player [玩家] [页码]` |
| 创建与编辑 | `add <任务路径> [描述]`、`rename <任务> <新标题>`、`change <任务> [描述]`、`criteria <任务> [完成标准]` |
| 截止日期与优先级 | `deadline <任务> <相对天数或 clear>`（支持小数）、`priority <任务> <0–9 或 clear>` |
| 认领与指派 | `claimable <任务> <true 或 false>`、`claim <任务>`、`leave <任务>`、`res <任务> [在线玩家…]`、`unres <任务> [玩家…或 -all]`（完整写法为 `responsible`、`unresponsible`） |
| 提交与验收 | `submit <任务>`、`approve <任务>`、`return <任务> <理由>`、`done <任务>`（提交，或由有权者验收）、`undone <任务>`（重新打开已完成任务） |
| 站务 | `archive <工程>`、`restore <工程>`、`remove <任务>`（永久移除整个分支，别名 `rm`、`delete`、`del`） |

`add` 会一并创建缺失的父任务。工程保存在 `config/Essentials/tasks.json`，独立于世界存档。

### 跨服背包

玩家可用 `/serverinventory <server>` 打开自己在邻接服务器上的背包，`/serverinv` 是它的别名。前四行显示 36 格主背包，最后一行显示盔甲、副手和提示。两服按玩家 UUID 对应。对端玩家需已有存档且处于离线状态。背包被远程打开时，目标服会让玩家留在登录阶段等待，背包连接关闭后自动继续登录。

有权限且至少有一个邻接服务器启用跨服背包时，主菜单会显示「跨服背包」。一个服务器直接打开背包，多个服务器先选择目标。

在对应的 `adjacentServers` 项中加入 `inventory`，两服之间通过 BetterRcon 的私有包传送物品。

```json
{
  "host": "127.0.0.1",
  "port": 25575,
  "password": "example",
  "inventory": {
    "in": ["minecraft:gold_ingot[count=5]"],
    "out": ["minecraft:diamond", "#minecraft:planks"]
  }
}
```

省略 `inventory` 或设为 `null` 会禁用该入口。`inventory: {}` 允许查看。`in` 和 `out` 分别允许放入和取出匹配任一谓词的物品，省略某一方向或提供空列表会禁用该方向。每个字符串使用原版命令的物品谓词语法，并匹配本次实际转移的物品及数量。左键在鼠标和远端槽之间拿取、放入或交换物品，右键可拿起一半或放入一个。左键拖拽会平均分配，右键拖拽会逐格放一个，远端槽分别按实际放入数量检查。Shift 点击会转移目标背包能容纳的数量。

`recursive` 默认为 `false`。设为 `true` 时，潜影盒、收纳袋等容器物品及其每层内容中的每个非空物品堆叠，都必须分别匹配本次转移方向的任一谓词。

`inventory` 也支持自定义标题和四个装饰槽。物品使用原版命令的物品参数格式，支持物品组件。

| 字段 | 位置 | 默认值 |
| --- | --- | --- |
| `title` | 标题栏 | `Inventory <服务器名>` |
| `left` | 盔甲左侧 | 名为 `Armor` 的黑色染色玻璃板 |
| `middleLeft` | 中间左格 | 名为 `Items allowed to take` 的黑色染色玻璃板，描述逐行显示 `out` |
| `middleRight` | 中间右格 | 名为 `Items allowed to put` 的黑色染色玻璃板，描述逐行显示 `in` |
| `right` | 副手右侧 | 名为 `Offhand` 的黑色染色玻璃板 |
| `unknownItem` | 当前服无法识别的远端物品槽 | 名为 `Unknown item from <服务器名>` 的屏障，附有槽位锁定说明 |

跨服背包使用独立连接。玩家所在服计算槽位变更，目标服写入存档后回包。目标服若无法识别转移物品或其组件，会拒绝本次转移，物品留在原服。远端背包中当前服无法识别的物品会显示为 `unknownItem`，并锁定对应槽位。玩家死亡时会按当前物品栏掉落，并异步写回未决转移涉及槽位的原值。普通关窗或关服会等到已发送的请求完成，再由玩家当前所在的服务器断开连接。已认证的连接丢失请求回包时，玩家当前所在的服务器会生成崩溃报告。

## 其他
### 坐下
* 右键可坐下的方块（例如半砖、楼梯可坐下）
* 使用/sit坐地上
* 需要config/Essentials/config中开启

## AI 生成内容声明
本程序的以下部分使用 AI 辅助生成：
- 跨服背包： GPT-6.2 Sol https://chatgpt.com。
- 对话框界面： GPT-6.2 Sol https://chatgpt.com。
- 工程列表： GPT-6.2 Sol https://chatgpt.com。
- 多版本编译： GPT-6.2 Sol https://chatgpt.com。

