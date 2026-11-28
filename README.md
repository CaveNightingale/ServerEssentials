# SeverEssentials
该模组提供开Fabric服所需的常用功能，需要[luckperms](https://modrinth.com/mod/luckperms)作为前置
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
* /essperm command 为一个命令指派一个权限节点（下级命令需有上级命令权限才能使用）
* /essperm usermod 修改一个管理员的信息（管理级别、是否无视玩家人数上限）
### 杂项命令
* /hat 互换手中物品与头盔物品栏
* /fly 开启飞行模式（仅生存与冒险模式）
* /afk 告诉他人你正在挂机
* /ping 显示延迟
* /sit 坐地上
* /fwhitelist 管理基岩版玩家的原版白名单（需配置并启用）（Floodgate 与 LuckPerms 冲突，因此需要这个命令来 polyfill Floodgate 的白名单功能）
### serveressentials系列命令
* /serveressentials reload 重新加载配置文件（命令权限除外）
* /serveressentials update 将配置文件更新到最新版本的格式
* `/serveressentials run-on <server_name> "command" [store result|success ...] [then <command>]` 异步执行邻接服务器上的命令。受理时立即返回 1，服务器未配置或命令未获允许时返回 0。对端返回后在本服写入可选的存储目标，再以原命令来源执行可选的 `then` 命令。

邻接服务器在 `config/Essentials/config.json` 中配置。

```json
{
  "runOnPermissionLevel": 2,
  "adjacentServers": {
    "survival": {
      "host": "127.0.0.1",
      "port": 25575,
      "password": "example",
      "allow": ["list", "time query (day|daytime|gametime)"]
    }
  }
}
```

对端需启用 BetterRcon。`allow` 的正则表达式匹配整条命令，比较时去除可选的开头斜杠。存储目标使用原版 `execute store` 语法，支持 `score`、`bossbar`、`entity`、`block` 和 `storage`。下面的命令把对端天数写入本服计分板，再读取该分数。

```mcfunction
serveressentials run-on survival "time query day" store result score #remote days then scoreboard players get #remote days
```

连接会复用到关服或对端断开。连接失败会写入日志，本次请求到此结束，无存储或 `then` 操作。每条连接保留最近 256 个已完成请求的输出路由，用于转发迟到的输出。

BetterRcon 客户端可用 `/serveressentials better-rcon-with-return-and-json time query day` 获取原始聊天组件。类型 5 的包体为 UTF-8 JSON。`better-rcon-with-return` 也直接接子命令。两个返回命令都使用同一种类型 3 包体，先发送 4 字节小端有符号整数，再发送 1 字节成功标志（0 或 1）。

### 跨服背包

玩家可用 `/serverinventory <server>` 打开自己在邻接服务器上的背包，`/serverinv` 是它的别名。前四行显示 36 格主背包，最后一行显示盔甲、副手和提示。两服按玩家 UUID 对应。对端玩家需已有存档且处于离线状态。背包被远程打开期间，目标服会拒绝该玩家登录，直到跨服背包连接关闭。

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
### mobGriefing拆分
* 恶魂、苦力怕和末影人的方块破坏被拆分成单独的游戏规则（ghastGriefing、creeperGriefing和endermanGriefing）
* 村民、凋灵、末影龙游戏规则保持不变，仍为mobGriefing
### 坐下
* 右键可坐下的方块（例如半砖、楼梯可坐下）
* 使用/sit坐地上
* 需要config/Essentials/config中开启
