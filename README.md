# BaiReplay

BaiReplay 2.0.1 是开源的 Spigot / Paper 服务端回放插件。玩家可以凭房间号观看对局、切换视角和跳转到高光片段，无需安装客户端模组。

- [下载 2.0.1](https://github.com/XueBaiXD/BaiReplay/releases/tag/v2.0.1) · [对应源码 ZIP](https://github.com/XueBaiXD/BaiReplay/archive/refs/tags/v2.0.1.zip)
- BaiReplay 自有源码按 [MIT 许可证](LICENSE) 发布，第三方依赖沿用各自的许可证。
- 作者：XueBaiXD
- 平台：Spigot / Paper，目标覆盖 Minecraft **1.8–26.x**。JAR 使用 Java 8 字节码，服务端所需 Java 版本见[兼容性](#兼容性)。
- 依赖：PacketEvents 2.15.1、MySQL 8、PlaceholderAPI（可选）、SkinsRestorer（可选）

---

## 目录

- [功能](#功能)
- [部署架构](#部署架构)
- [从源码构建](#从源码构建)
- [安装](#安装)
- [配置](#配置)
- [命令](#命令)
- [权限](#权限)
- [游戏内使用](#游戏内使用)
- [对接 API](#对接-api)
- [PlaceholderAPI 变量](#placeholderapi-变量)
- [数据库](#数据库)
- [常见问题](#常见问题)
- [兼容性](#兼容性)

---

## 功能

- **对局录制**：由游戏插件调用 API 或管理员执行命令开始和停止录制，结束后异步写入数据库
- **免模组回放**：观看者只需要 `/replay <房间号>`，不需要装任何客户端模组
- **伪造玩家 NPC**：所有录制的玩家用临时 UUID + 原皮肤重生，不会触发权限组、TAB 头衔、聊天前缀等
- **完整动作还原**：挥手、受击闪红、死亡倒地、潜行、疾跑、装备和护甲按时间轴还原，1.8 仅显示主手
- **聊天回放**：游戏内聊天按原时间点重新播放，可在设置里开关
- **第一人称视角**：选中任意玩家右键即可进入他的第一人称视角，再点一次退出
- **方块变化还原**：方块的破坏和放置通过数据包还原，不修改真实世界，多个回放可以同时看同一张地图
- **环境方块还原**：爆炸、火焰蔓延、流体流动、活塞推动、作物生长、实体改方块全部按时间轴还原
- **场景实体还原**：怪物、弹射物、点燃的 TNT 的生成 / 移动 / 消失也会录制并回放
- **高光集锦**：`/replay` 列表底部「高光集锦」按钮，点开就是审核通过的高光列表，点击直接跳进回放对应时间点
- **实体视距管理**：远处实体不会抢跑发包，进入 48 格才生成、超过 80 格回收，再靠近自动补发
- **多人同看省内存**：同一个回放被多个玩家观看时只反序列化一份，引用计数为 0 后缓存 5 分钟再释放
- **Hypixel 风格交互**：下界之星控制菜单、快捷栏播放控制、书签跳转、进度条、第一人称视角
- **跨服部署**：录制服、大厅服、回放服分工，玩家在大厅点一下就能跳过去看
- **多服务器隔离**：同一个回放服上，不同观看者看不同场次互不干扰，Tab 列表完全独立
- **按权限分级保留**：LuckPerms 权限组决定回放保留时间，普通玩家、VIP、管理组可以设置不同的保留时长，也支持永久
- **到期自动清理**：定时任务扫描数据库，删除过期回放，释放空间
- **占位符支持**：`%bairplay_roomid%` 等变量可以直接用在计分板、TAB、聊天上

---

## 部署架构

有四种运行模式，通过 `config.yml` 的 `server.mode` 切换：

| 模式 | 部署位置 | 干什么的 |
|---|---|---|
| `RECORDER` | 游戏服 | 只录制，玩家看不到回放 |
| `LOBBY` | 大厅服 | 只提供回放列表，点击后跨服到回放服 |
| `REPLAY` | 回放服 | 播放回放，需要把每张地图的世界文件夹放进来 |
| `BOTH` | 单服测试 | 录制 + 回放同服，仅用于本地测试 |

生产环境推荐 **游戏服 + 大厅服 + 回放服** 三端分离：

```text
[游戏服 RECORDER] ──录制──┐
                          ↓
                    [MySQL 数据库]
                          ↓
[大厅服 LOBBY] ──跨服──> [回放服 REPLAY]
```

如果服务器规模不大，也可以只用 `RECORDER` + `REPLAY` 两端，把回放服当大厅用。

---

## 从源码构建

在项目根目录使用 JDK 17 和 Maven 3.9 执行以下命令。构建会编译源码、运行离线单元测试并打包运行所需的依赖。

```sh
mvn -B -ntp verify
```

发布文件为 `target/BaiReplay-2.0.1.jar`，保留原始类名和方法名。`original-` 开头的文件是构建中间产物。GitHub Actions 对推送和拉取请求执行相同的构建，在 Java 8、17、21、25 上运行测试，并核对插件版本、入口、API 类、许可证和全部 class 文件的字节码版本。

主类为 `net.bai.baireplay.BaiReplay`，原 `com.xuebaixd.bairplay.BaiReplayPlugin` 类型及已有 API、权限节点、数据库表名和回放二进制格式均保留。

## 安装

### 1. 环境要求

- Spigot / Paper，目标版本 1.8–26.x。使用服务端要求的 Java 版本。Paper 26.1 及以上需 Java 25。
- MySQL 8 或 MariaDB 10.6+
- BungeeCord 或 Waterfall（跨服部署时）

### 2. 数据库准备

先建一个数据库：

```sql
CREATE DATABASE bairplay CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
```

插件首次启动会自动建表，不用手动执行 SQL。

### 3. 安装依赖

按服务端角色配置依赖。

- **PacketEvents 2.15.1** 用于本地播放，`REPLAY` 和 `BOTH` 模式必需。选择与服务端协议匹配的版本。
- **PlaceholderAPI 2.11+**（可选，想用变量就装）
- **SkinsRestorer**（可选，想要回放里的玩家皮肤和披风）
    - 如果用的是 BungeeCord 架构，BC 端和每个后端 Spigot / Paper 都要装一份
    - 只在 BC 装的话拿不到完整签名，皮肤会退化显示

### 4. 放插件

将 `BaiReplay-2.0.1.jar` 放入 `plugins/`。升级时先备份配置与数据库，停服后移走旧版 JAR，保留 `plugins/BaiReplay/`。跨服部署请同时升级大厅和回放服。

### 5. 回放服放地图

回放服根目录放每张地图的世界文件夹，跟普通世界文件夹一样：

```text
replay-server/
├── world_dust2/
│   ├── level.dat
│   ├── region/
│   └── ...
├── world_military/
│   └── ...
└── plugins/
    └── BaiReplay-2.0.1.jar
```

在 `replay.yml` 根节点登记地图。录制端和回放端的地图 ID、版本需要一致，世界目录应包含 `level.dat`。

```yaml
server-name: "replay-1"
maps:
  dust2:
    world: "world_dust2"
    version: 1
    display-name: "Dust II"
  military:
    world: "world_military"
    version: 1
    display-name: "Military Base"
```

地图改版时递增 `version`。观看旧版回放会收到画面可能错位的提示，仍可继续播放。
`display-name` 只影响界面显示（回放列表、`/replay info`、版本警告），不影响录制数据。

---

## 配置

首次启动后，请在 `plugins/BaiReplay/` 中编辑以下四个文件。每个示例均从文件根节点开始。`/replay reload` 可以重读参数和更新清理间隔。变更运行模式、连接池、代理或已加载的世界后，请重启服务端。

### config.yml

```yaml
server:
  mode: REPLAY
  id: "replay-1"
gui:
  title-prefix: "§3BaiReplay §8» "
  heads:
    rewind: ""
    forward: ""
```

跨服时将每个 `server.id` 设为代理中的实际子服名称，并启用 BungeeCord 转发。所有子服共用一个数据库。玩家需要在大厅与回放服获得 `bairplay.use` 权限。

### database.yml

```yaml
database:
  jdbc-url: "jdbc:mysql://127.0.0.1:3306/bairplay?characterEncoding=utf8&serverTimezone=Asia/Shanghai"
  username: "bairplay"
  password: "your_password"
  pool-size: 5
  chunk-size-kb: 1024
retention:
  tiers:
    - permission: "bairplay.retention.forever"
      minutes: -1
    - permission: "bairplay.retention.staff"
      minutes: 10080
    - permission: "bairplay.retention.vip"
      minutes: 1440
    - permission: "bairplay.retention.default"
      minutes: 30
  fallback-minutes: 30
cleanup:
  interval-minutes: 5
```

把示例账号和密码换成本机数据库凭据。每位在线参局者从上到下匹配第一条权限，未匹配时使用兜底时长。整局取最长时长，`-1` 代表永久保留。录制可能包含玩家聊天，建议按需限制观看权限与存储时长。

### recording.yml

```yaml
auto-stop-empty-seconds: 60
max-duration-minutes: 180
max-samples: 2000000
record-entities: true
```

空局和时长限制设为 `0` 可关闭。`max-samples` 设为 `0` 或超过 200 万时仍受回放格式上限约束。达到采样或事件数量上限会自动停录并保存已录内容。正常停服最多等待 30 秒写入，数据库故障、超时或进程崩溃仍可能丢失尚未入库的录制。长局应根据内存调低采样和时长上限，原始回放体积上限为 512 MiB。`buffer-size-mb`、`flush-interval-seconds` 和 `packet-blacklist` 目前是预留配置。

### replay.yml

```yaml
server-name: "replay-1"
default-speed: 1.0
fast-forward-interval: 10
show-entities: true
```

同一文件中保留安装步骤里的 `maps` 配置。`server-name` 指向代理中的目标回放服。

---

## 命令

所有命令统一在 `/replay` 下。

| 命令 | 权限 | 说明 |
|---|---|---|
| `/replay` | `bairplay.use` | 打开回放列表 GUI |
| `/replay <房间号>` | `bairplay.use` | 观看指定回放 |
| `/replay stop` | `bairplay.use` | 停止当前正在观看的回放 |
| `/replay help` | `bairplay.use` | 显示帮助 |
| `/replay start <gameId> <mapId> [玩家名...]` | `bairplay.admin` | 手动开始录制 |
| `/replay stoprec <gameId>` | `bairplay.admin` | 手动停止录制 |
| `/replay list` | `bairplay.admin` | 列出当前所有活跃录制 |
| `/replay cleanup` | `bairplay.admin` | 立即清理过期回放 |
| `/replay reload` | `bairplay.admin` | 重载配置文件 |
| `/replay delete <房间号>` | `bairplay.admin.delete` | 永久删除指定回放（元数据 + 分块） |
| `/replay info <房间号>` | `bairplay.use` | 查看回放详细信息（地图、时长、大小、到期时间） |
| `/replay highlight [备注]` | `bairplay.highlight` | 把当前时刻提交为高光 |
| `/replay highlights [pending\|all]` | `bairplay.admin` | 查看玩家提交的高光 |
| `/replay hlreview <id> <approve\|reject>` | `bairplay.admin` | 审核高光 |

房间号是 6 位小写字母 + 数字，比如 `a3k9z7`。输入时大小写不敏感。

---

## 权限

| 权限节点 | 默认 | 说明 |
|---|---|---|
| `bairplay.use` | true | 使用 `/replay` |
| `bairplay.admin` | op | 管理命令 |
| `bairplay.admin.delete` | op | 删除任意回放（`/replay delete`） |
| `bairplay.highlight` | true | 提交回放高光 |
| `bairplay.retention.default` | - | 普通玩家保留策略（自定） |
| `bairplay.retention.vip` | - | VIP 保留策略（自定） |
| `bairplay.retention.staff` | - | 管理组保留策略（自定） |
| `bairplay.retention.forever` | - | 永久保留（自定） |

自定义保留权限时，同步修改 `database.yml` 中的 `retention.tiers` 和权限插件配置。

---

## 游戏内使用

### 录制方

管理员可以先用以下命令录制一场短局。将 `game001` 换成唯一的对局 ID，`dust2` 换成已登记的地图，`Alex` 换成在线玩家。

```text
/replay start game001 dust2 Alex
/replay list
/replay stoprec game001
```

等待保存成功的提示后，使用返回的房间号观看。自动录制时由游戏插件在开局、关键事件和结束时分别调用 API。

```java
String gameId = UUID.randomUUID().toString().replace("-", "");
String roomId = api.startRecording(gameId, "dust2", playerUuids);
api.recordEvent(gameId, killer.getUniqueId(), GameEventType.PLAYER_KILL, "击杀 " + victim.getName());
api.recordEvent(gameId, player.getUniqueId(), GameEventType.CUSTOM, "撤离点 A");
api.stopRecording(gameId);
```

### 观看方

玩家在游戏里执行 `/replay a3k9z7` 就能看。

进入回放后会自动：

- 切换到可飞行的冒险模式
- 快捷栏给 7 个控制物品
- 显示进度条

**快捷栏布局**（跟 Hypixel 一样）：

| 槽位 | 物品 | 功能 |
|---|---|---|
| 1 | 指南针 | 传送到指定玩家（活着/已死亡会标注） |
| 2 | 时钟 | 减速（最低 0.25x） |
| 3 | 空 | - |
| 4 | **玩家头颅** | 后退 10 秒（贴图可在 config.yml 自定义） |
| 5 | 书 | 暂停 / 继续 |
| 6 | **玩家头颅** | 前进 10 秒（贴图可在 config.yml 自定义） |
| 7 | 空 | - |
| 8 | 时钟 | 加速（最高 4x） |
| 9 | 下界之星 | 打开回放菜单 |

进度、聊天都在时间轴上：**点击聊天消息可以直接跳到那句话的时间点**（设置里可关）。
前进/后退间隔在 `replay.yml` 的 `fast-forward-interval`，默认 10 秒（与 Hypixel 一致）。

**回放菜单**（右键下界之星）：

- **设置**：聊天消息、聊天时间轴、底部进度条、显示其他玩家、夜视、播放速度、快进间隔、旁观飞行速度
- **书签**：按事件跳转（击杀、撤离、爆炸等）
- **分享**：复制房间号
- **提交高光**：把当前时刻标成高光，写入数据库等管理员审核
- **离开回放**：退出

还有**第一人称视角**：指南针选某个玩家后，左键传送到他附近，**右键进入他的第一人称视角**，再右键一次退出。

**其他操作**：

- 进度显示在 ActionBar（屏幕下方）
- 观看者之间完全隔离，Tab、实体、头顶显示互相看不见
- 退出回放时原位置、物品栏、经验值全部恢复

**高光集锦**：

`/replay` 打开的回放列表底部有一排功能按钮，其中「高光集锦」（下界之星图标）就是原来网站上的高光页：

- 只显示管理员审核通过的高光
- 每条显示房间号、玩家、时间点、备注、提交时间
- 点击直接进入该回放，并自动跳到对应时间点（跨服部署时会带着时间点一起传到回放服）

---

## 对接 API

BaiReplay 提供了公开 API，任何插件都可以调用。

### 1. 添加依赖

先在 BaiReplay 项目根目录执行一次 `mvn install`，把它装进本地 Maven 仓库。

然后你的插件 `pom.xml`：

```xml
<dependency>
    <groupId>com.xuebaixd</groupId>
    <artifactId>BaiReplay</artifactId>
    <version>2.0.1</version>
    <scope>provided</scope>
</dependency>
```

`plugin.yml` 加软依赖：

```yaml
softdepend:
  - BaiReplay
```

可选对接时先检查插件是否启用，再加载依赖 BaiReplay API 的对接类。必须使用回放功能的插件可声明 `depend`。

### 2. 获取 API 实例

```java
import com.xuebaixd.bairplay.BaiReplayPlugin;
import com.xuebaixd.bairplay.api.BaiReplayAPI;
import com.xuebaixd.bairplay.recording.GameEventType;

// 在插件启用后，于主线程调用
BaiReplayPlugin bai = BaiReplayPlugin.getInstance();
if (bai == null || bai.getApi() == null) {
    getLogger().warning("BaiReplay 尚未就绪");
    return;
}
BaiReplayAPI api = bai.getApi();
```

### 3. API 方法列表

#### `startRecording(String gameId, String mapId, Collection<UUID> players)`

开始录制一局，返回 6 位房间号。

参数：

- `gameId`：全局唯一 ID，长度 1 至 32 个字符，建议用 `UUID.randomUUID().toString().replace("-", "")`
- `mapId`：地图 ID，必须在 `replay.yml` 的 `maps` 里登记过
- `players`：参与玩家的 UUID 集合

```java
String roomId = api.startRecording(gameId, "dust2", playerUuids);
```

#### `stopRecording(String gameId)`

返回 `true` 表示已停止录制并提交异步保存任务。入库结果请查看保存提示或服务端日志。

```java
api.stopRecording(gameId);
```

#### `recordEvent(String gameId, UUID player, GameEventType type, String data)`

记录一个事件，用于回放书签。

事件类型：

| 类型 | 说明 |
|---|---|
| `PLAYER_DEATH` | 玩家死亡 |
| `PLAYER_KILL` | 玩家击杀 |
| `BED_DESTROYED` | 床被破坏 |
| `ITEM_PICKUP` | 拾取重要物品 |
| `EXPLOSION` | 爆炸 |
| `CUSTOM` | 自定义事件 |

`player` 可以为 null（表示系统事件），`data` 是自由文本，会显示在书签 Lore 上。

```java
api.recordEvent(gameId, player.getUniqueId(),
GameEventType.PLAYER_KILL, "击杀 " + victim.getName());
```

#### `getRoomId(Player player)`

返回玩家当前所在房间号。不在游戏中返回 `Optional.empty()`。

```java
Optional<String> roomId = api.getRoomId(player);
```

#### `getGameId(Player player)`

返回玩家当前所在 gameId。

#### `getStatus(Player player)`

返回玩家状态字符串：`"playing"` / `"replay"` / `"none"`。

#### `listActiveRecordings()`

返回所有活跃录制的 Map，key 是 gameId，value 是房间号。

```java
Map<String, String> active = api.listActiveRecordings();
for (Map.Entry<String, String> e : active.entrySet()) {
getLogger().info("正在录制: " + e.getKey() + " 房间号 " + e.getValue());
        }
```

#### `getActivePlayers(String gameId)`

返回指定录制中的玩家名列表。

#### `runCleanupNow()`

手动触发一次过期清理，异步执行。

---

## PlaceholderAPI 变量

装 PlaceholderAPI 的话，可以用这些变量：

| 变量 | 说明 | 无值时 |
|---|---|---|
| `%bairplay_roomid%` | 当前房间号 | `------` |
| `%bairplay_gameid%` | 完整 gameId | 空字符串 |
| `%bairplay_status%` | playing / replay / none | `none` |
| `%bairplay_players%` | 当前房间玩家数 | `0` |

计分板里可以直接用：

```yaml
lines:
  - "&7房间: &f%bairplay_roomid%"
```

不生效的话执行一次 `/papi reload`。

---

## 数据库

插件会自动创建四张表：

### `bairplay_replay`

回放元数据。每条记录对应一局回放。

关键字段：

| 字段 | 说明 |
|---|---|
| `game_id` | 主键，UUID 去连字符 |
| `room_id` | 6 位房间号，唯一 |
| `map_id` / `map_version` | 地图 |
| `server_id` | 录制所在的服务器 |
| `start_time` / `end_time` / `duration_ms` | 时间信息 |
| `player_count` / `players_json` | 玩家信息 |
| `format_version` | 回放格式版本 |
| `size_bytes` / `checksum` | 数据大小、校验 |
| `expires_at` | 到期时间戳，`Long.MAX_VALUE` 表示永久 |

### `bairplay_replay_chunk`

回放二进制分块。每个回放按 1MB 切块存储，LZ4 压缩。

外键关联 `bairplay_replay`，删除元数据时级联删块。

### `bairplay_return_location`

玩家进入回放前的位置，退出时用来恢复。跨服观看场景下用。过期时间 1 小时。

### `bairplay_highlight`

玩家提交的高光：房间号、玩家、时间点（tick）、备注、审核状态（0 待审核 / 1 通过 / 2 驳回）。

---

## 常见问题

**Q: 回放里看不到玩家？**

A: 检查 PacketEvents 版本是否与服务端匹配（本版按 2.15.1 编译），控制台有没有 `[回放] 已生成 N 个 NPC` 的日志。N 是 0 说明录制数据里就没玩家。

**Q: 回放里玩家皮肤是 2D 的，没披风？**

A: SkinsRestorer 只在 BC 端装了。要在 **每个后端 Spigot / Paper 服务端** 也装一份 SkinsRestorer，进入桥接模式，这样后端插件才能拿到完整皮肤签名。

**Q: 录制数据存哪？**

A: 全部在 MySQL 里，没有本地文件。备份的话备份数据库就行。

**Q: 房间号会不会重复？**

A: 6 位小写字母 + 数字，36^6 约 21.7 亿种组合。生成时查数据库唯一性，冲突就重试。实际使用中几乎不可能重复。

**Q: 回放服需要给玩家开放什么权限？**

A: `bairplay.use` 就够了。玩家进回放服后会自动切模式、发物品、隔离 Tab，不需要额外权限。

**Q: 怎么修改回放保留时间？**

A: 修改 `database.yml` 的 `retention.tiers`，或调整玩家的权限组。已开始录制的对局沿用开局时的保留策略。

**Q: 提示回放格式版本不匹配时怎么处理？**

A: 当前写入 v6，读取支持 v1 至 v6。请保留原始数据，检查录制端与回放端版本。若录制版本较新，请升级回放端再观看。

**Q: 回放服的地图改版了，旧回放还能看吗？**

A: 可以。地图发生变化时，旧回放中的方块和位置可能错位。建议保留对应版本的地图备份。

**Q: 玩家在回放里能破坏方块吗？**

A: 不能。回放里的所有方块的破坏和放置都是通过数据包伪造的，观看者处于 ADVENTURE 模式，只能看，不能交互。

**Q: 多个玩家同时看同一个回放会互相干扰吗？**

A: 不会。每个观看者是独立的会话，各自维护自己的时间轴、伪造 NPC、方块变化。回放服上不同观看者之间是完全隔离的。

**Q: 支持 Velocity 吗？**

A: 当前版本只支持 BungeeCord / Waterfall 的跨服消息通道。Velocity 没测试过，理论上也能跑，但不保证。

**Q: 玩家的物品栏会被回放系统覆盖吗？**

A: 不会。进入回放前会保存玩家的物品栏、经验值、原位置、游戏模式，退出时全部恢复。回放里发的下界之星等物品不会带出去。

---

## 兼容性

同一个 JAR 以 Spigot 1.8.8 API 为编译基线，编译目标为 Java 8（class 52）。BaiReplay 可随旧服使用 Java 8，也可在 Java 17、21 和 25 上使用。服务器本身、PacketEvents 和可选插件有各自的 Java 要求。

| 服务端版本 | 部署时需要注意 |
|---|---|
| 1.8–1.12.2 | 选择支持该核心的 JVM。旧服使用传统材质名和方块数据值，1.8 不发送副手。 |
| 1.13–1.16.5 | 支持 BlockData，1.16 起合并发送装备包。 |
| 1.17–1.20.4 | 依据核心版本选择 JVM。1.19、1.19.3、1.20.2 分别切换生物生成、玩家列表和玩家生成包。 |
| 1.20.5–1.21.11 | 使用 Java 21。1.21.9 起调整皮肤层元数据索引。 |
| 26.x | Paper 26.1 起要求 Java 25。Java 8–21 无法启动这些核心。使用支持对应协议的 PacketEvents。 |

- [Paper 运行环境说明](https://docs.papermc.io/paper/getting-started/)和 [PacketEvents 2.15.1 发布说明](https://github.com/retrooper/packetevents/releases/tag/v2.15.1)可用于核对版本。后续新增的协议版本需要重新验证。
- 回放使用 PacketEvents 按服务端原生协议发包。跨版本 Bukkit 方法按需反射，只有旧版缺少 ActionBar 接口时才尝试 NMS 反射。缺少头颅贴图接口时显示普通头颅，缺少吸收值接口时记录为零。
- 建议录制服、回放服使用相同的游戏版本和地图副本。保留 v6 存储格式和旧数据读取逻辑，不同版本独有的方块、装备、实体和地图无法保证互相还原。
- 本次通过离线单元测试和静态 API 对照检查。没有运行游戏客户端或服务端，尚未逐版本实测登录、录制、回放、数据库和跨服链路。

---

## 版本历史

### 2.0.1

- 本次正式发布包含 v2.0.0 的兼容性改造。该标签因依赖仓库不可用未发布成品。构建改从 Modrinth 读取 PlaceholderAPI 2.11.6，CI 核验依赖摘要。

- 将编译基线降至 Java 8，按版本适配 Bukkit 和 PacketEvents，覆盖旧版装备、实体生成、皮肤、方块与回放保护。
- 按 MIT 许可证公开 BaiReplay 自有源码，移除混淆和文件名随机后缀。
- 修复观看及高光权限、大厅列表、PacketEvents 识别和 BungeeCord 高光跳转。
- 统一录制与回放的数量上限，校验分块长度和摘要，避免缓存继续接受已删除或过期回放的新请求。
- 停服时尝试保存活跃录制，修正保留时长计算，并保护已加载世界的自动保存和游戏规则。
- 保留原 API 和回放格式，补充配置、升级步骤和回归测试。

### 1.0.1

- 跨服 Forward 通道修正（子通道注册 + 长度前缀协议对齐）
- 回放格式升级到 v5：护甲四件套、动作流（挥手/受击/死亡）、聊天流
- 播放端补齐：潜行/疾跑元数据、护甲装备、挥手与受击死亡动画、聊天回放、第一人称视角
- 位置线性插值 + 只在变化时发包，修掉每 tick 重复传送
- 后退/跳转时方块回滚到地图原始状态
- 房间号改为异步预生成池，开局不再卡主线程查库
- 录制保护：空局自动停录、最大时长、样本上限
- 新增 `/replay delete <房间号>` 与 Tab 补全
- 地图版本不一致时给出明确警告
- 退出回放恢复药水效果、光标物品、血量、饥饿、火焰等完整状态
- 回放格式 v6：新增非玩家实体流（怪物 / 弹射物 / TNT 的生成、移动、消失）
- 环境方块补充：燃烧、消退、流体、生长、蔓延、活塞、实体改方块
- 实体视距管理 + 回放数据引用计数缓存
- 新增 `/replay info <房间号>`
- 高光提交与审核落地（`bairplay_highlight` 表 + 命令 + GUI 入口）
- 高光集锦 GUI：`/replay` 底部按钮，点击直达高光时间点（含跨服跳转）
- 快捷栏前进/后退改为头颅按钮（贴图可配置），默认间隔 10 秒对齐 Hypixel
- 传送玩家列表使用真实皮肤头颅，并标注该时间点是否已死亡
- 聊天时间轴：点击聊天直接跳转；书签里的玩家事件也显示真实头颅
- 底部进度条升级为 24 段：绿色已播放、灰色未播放、红点是死亡时刻
- 设置新增「旁观飞行速度」（0.5x–4x），退出时恢复原飞行速度
- 复查修复：实体生成半径按观看者位置计算、4x 时进度条不再每 tick 刷屏、经验条改为 5 tick 更新、皮肤查询加缓存、`room_id` 兼容 7 位房间号
- 地图支持 `display-name`：回放列表、`/replay info`、版本不一致警告都显示可读名称；列表筛选可在所有地图之间循环
- 兼容性：改为按 Paper 1.20.1 API + Java 17 编译，支持 1.20.1 ~ 1.21.x；移除了 1.20.4 才有的 `EntityRemoveEvent` 依赖（实体消失改由采样器补记）

### 1.0.0

- 首个正式版本
- 完整的录制、存储、回放流程
- Hypixel 风格交互
- 跨服部署支持
- 权限分级保留
- PlaceholderAPI 变量

---

## 反馈

有 bug 或者建议，欢迎反馈。