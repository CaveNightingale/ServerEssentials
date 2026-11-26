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

BetterRcon 客户端可用 `/serveressentials better-rcon-with-return-and-json "command"` 获取原始聊天组件。类型 5 的包体为 UTF-8 JSON。两个返回命令都使用同一种类型 3 包体，先发送 4 字节小端有符号整数，再发送 1 字节成功标志（0 或 1）。
## 其他
### mobGriefing拆分
* 恶魂、苦力怕和末影人的方块破坏被拆分成单独的游戏规则（ghastGriefing、creeperGriefing和endermanGriefing）
* 村民、凋灵、末影龙游戏规则保持不变，仍为mobGriefing
### 坐下
* 右键可坐下的方块（例如半砖、楼梯可坐下）
* 使用/sit坐地上
* 需要config/Essentials/config中开启
