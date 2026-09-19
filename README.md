# 连锁采集 / VeinMiner

面向 **Minecraft 26.3 (Fabric)** 的矿脉连锁采集模组。

按住热键（默认 **V**）挖掘矿物，整条矿脉会被逐刻分批采完；掉落、经验、工具损耗、饥饿、
统计与附魔效果全部按**原版流程**结算。

> **构建状态**：`./gradlew build` 在本环境**已构建成功**并产出可安装 jar；模组已在 Minecraft 26.3 客户端中
> 实际加载、进入世界并通过游戏内自测（详见第五节「构建验证记录」）。
> 本环境的 Minecraft 是「命名版」jar，因此构建走**恒等映射**而不是 Yarn——原因与迁移说明见第五节。

---

## 一、功能一览

| 需求 | 实现 |
|---|---|
| 热键触发 | 按住 **V**（可在「选项 → 按键绑定 → 连锁采集」中修改）时挖掘方块即触发 |
| 松开热键 | 已进入队列的连锁**继续执行完毕**，但不再开始新的连锁 |
| 连通判定 | **26 方向**（3×3×3 内相邻 + 对角相接）BFS 扫描，`HashSet` 去重 |
| 传播规则 | 只在**相同方块 ID** 之间传播；可选开启「深板岩变体互相连通」 |
| 白名单 | 内置全部原版矿物共 19 项（见下文），可在配置中增删 |
| 数量上限 | 单次最多 64 个（`maxBlocks`，0 = 无限制） |
| 破坏节奏 | 每个游戏刻最多 8 个（`blocksPerTick`），**绝不瞬间破坏全部** |
| 掉落与收获 | 走原版挖掘路径：时运 / 精准采集 / 耐久全部生效；掉落物自动入包，放不下的在原位掉出；矿物经验直接给玩家，不生成经验球 |
| 终止条件 | 工具耐久耗尽 / 饥饿为 0 / 达到上限 / 队列清空 |
| 工具等级 | 严格原版规则，等级不足的方块**跳过**（不破坏、不掉落、不消耗耐久） |
| 配置 | `config/veinminer.json` + ModMenu / `/veinminer` 图形界面；多人游戏以**服务端配置为准** |
| 权限系统 | 不接入任何权限 API，不做玩家区分 |

### 架构：双端兼容降级

- **连锁破坏逻辑只在逻辑服务端执行**（单人游戏的内置服务端天然生效）。
- 客户端只做三件事：监听热键、通过 `veinminer:toggle` 同步按住/松开状态、本地动作栏反馈。
- **仅客户端进入未安装本模组的服务器**：连锁功能自动禁用，进入世界后用聊天栏提示一次，
  并且此后**不会发送任何自定义封包**（发送前用 `ClientPlayNetworking.canSend` 判定）。
- 客户端不做任何方块破坏，也不做客户端预测。
- **防递归**：连锁破坏复用原版破坏方法，因此也会触发破坏事件；`ChainGuard` 守卫标志 +
  Mixin 在破坏方法入口的第二道判定，确保连锁不会自我扩散。

---

## 二、热键用法

1. 进入游戏，把要用的工具拿在主手。
2. **按住 V**，然后正常挖掘一个矿物方块。
3. 该矿物所在的整条矿脉会逐刻被采完（每刻至多 `blocksPerTick` 个）。
4. 中途松开 V：当前这条矿脉仍会采完；想再触发新连锁需要重新按住 V 再挖。

按键冲突时到「选项 → 按键绑定 → 连锁采集」里改键。

---

## 三、配置文件 `config/veinminer.json`

配置属于**玩家自己**：单人游戏下保存配置界面即为写入该文件；多人游戏中每个玩家都用自己本地的这份文件，
保存后会自动上报给服务端，服务端只在执行该玩家的连锁时按他的设置来（详见第四节）。

| 字段 | 类型 | 默认值 | 说明 |
|---|---|---|---|
| `maxBlocks` | int | `64` | 单次连锁最多破坏的方块数；`0` 表示无限制 |
| `blocksPerTick` | int | `8` | 每个游戏刻最多破坏的方块数（1–256，超出会被夹紧） |
| `autoPickup` | bool | `true` | 是否把掉落物自动放入玩家背包；放不下的在原位置正常掉出 |
| `deepslateVariantsConnect` | bool | `false` | 开启后 `deepslate_iron_ore` 与 `iron_ore` 等石质/深板岩变体互相连通 |
| `actionBarFeedback` | bool | `true` | 是否在动作栏提示「已加入 N 个方块」 |
| `toolWhitelist` | string[] | 6 种原版镐 | **工具白名单**：只有主手物品在其中时才触发连锁；留空 = 不限制工具 |
| `whitelist` | string[] | 19 项原版矿物 | **物品白名单**：允许连锁破坏的方块 ID；可省略命名空间（`iron_ore` ≡ `minecraft:iron_ore`） |
| `blacklist` | string[] | `[]` | 禁止连锁破坏的方块 ID；**优先级高于物品白名单** |

### 配置界面

游戏内途径有两个：ModMenu 模组列表里的「配置」按钮，或客户端命令 `/veinminer`。

界面里的三个列表入口自上而下依次是：**工具白名单 → 物品白名单 → 黑名单**。

列表编辑器按**原版标签分类**列出候选，**不需要手输英文 ID**：

| 列表 | 分类 | 对应的原版标签 |
|---|---|---|
| 工具白名单 | 镐 / 斧 / 铲 / 锄 / 剑 / 已选 | `minecraft:pickaxes`、`axes`、`shovels`、`hoes`、`swords` |
| 物品白名单、黑名单 | 镐 / 斧 / 铲 / 锄 / 已选（按「哪种工具能挖」归类） | `minecraft:mineable/pickaxe`、`mineable/axe`、`mineable/shovel`、`mineable/hoe` |

于是「斧」分类下就是所有原木与木板，「铲」下面是泥土沙子，「镐」下面则是石头与各种矿石。

| 操作 | 说明 |
|---|---|
| **点击条目** | 加入 / 移除（行首 `✔` 表示已选中） |
| **「分类」按钮** | 在不同工具类别间循环切换 |
| **搜索框** | 直接输入**中文名**（如「铁矿石」「钻石」）或 ID 片段实时过滤，可跨分类查找 |
| **鼠标滚轮** | 上下翻页；底部提示 `已选 N 项 / 本类 M 项（第 x-y 项）` |

每个条目显示「**本地化名称 (命名空间:ID)**」，例如中文客户端下是 `铁矿石 (minecraft:iron_ore)`；
ID 无法解析时（例如来自未安装的模组）会标注 `(?)`。

### 内置白名单（19 项，对照 26.3 方块注册表）

```
minecraft:coal_ore                 minecraft:deepslate_coal_ore
minecraft:copper_ore               minecraft:deepslate_copper_ore
minecraft:iron_ore                 minecraft:deepslate_iron_ore
minecraft:gold_ore                 minecraft:deepslate_gold_ore
minecraft:diamond_ore              minecraft:deepslate_diamond_ore
minecraft:emerald_ore              minecraft:deepslate_emerald_ore
minecraft:redstone_ore             minecraft:deepslate_redstone_ore
minecraft:lapis_ore                minecraft:deepslate_lapis_ore
minecraft:nether_gold_ore          minecraft:nether_quartz_ore
minecraft:ancient_debris
```

启动时会对照方块注册表校验白名单，无法解析的 ID 会在日志中以 `WARN` 列出并忽略。

---

## 四、单人 / 多人行为

| 场景 | 行为 |
|---|---|
| 单人游戏 | 配置取本地 `config/veinminer.json`；界面直接编辑并保存（本地即服务端） |
| 多人：**本地装了模组** | 你自己的配置**只对你生效**——进入世界时与每次保存后自动上报给服务端，服务端随后按你的设置执行你的连锁。**不需要 OP 权限**，也不依赖服务端下发配置 |
| 多人：同一服务器的不同玩家 | 各用各的配置：A 把上限开到 64 不会影响 B 的 10；服务端按玩家 UUID 分别执行 |
| 多人：客户端装、服务端原版 | 连锁禁用（服务端没装模组，无法执行破坏），进入世界后聊天栏提示一次；不发送任何自定义封包 |
| 多人：只有服务端装 | 服务端逻辑存在但没有客户端上报配置与触发按键；建议双端都装 |

> 配置归属：**本地玩家自己**。服务端不再强制下发配置，也不做权限校验——它只负责「按上报者的设置执行其连锁」。
> 服务端自身的 `config/veinminer.json` 仅在「玩家尚未上报配置」时充当兜底默认值（例如原版客户端、假玩家等）。

---

## 五、构建与安装

### 前置

- **JDK 25**（Minecraft 26.3 的运行时要求；来自官方版本清单 `26.3.json` 的 `javaVersion.majorVersion = 25`）
- 可访问 `https://maven.fabricmc.net/`、`https://piston-meta.mojang.com/`、
  `https://services.gradle.org/`（首次运行 `gradlew` 会自动下载 Gradle 9.7.1 发行版，约 150 MB）

### 构建

```bash
./gradlew build        # Windows: gradlew.bat build
```

产物：`build/libs/veinminer-<version>.jar`（另有 `-sources.jar`）。

### 依赖版本（全部经官方入口查证，非记忆）

| 组件 | 版本 | 查证来源 / 选择依据 |
|---|---|---|
| Minecraft | 26.3 | `piston-meta` 版本清单（`latest.release == 26.3`） |
| Java | 25 | `26.3.json` 的 `javaVersion.majorVersion` |
| Fabric Loader | 0.19.5 | 任务指定 + `meta.fabricmc.net/v2/versions/loader/26.3` 实测存在 |
| Fabric API | 0.161.0+26.3 | `maven.fabricmc.net` 的 `fabric-api` 元数据（`latest`） |
| Fabric Loom | 1.18.2 | `maven.fabricmc.net` 的 `fabric-loom` 元数据 |
| Gradle | 9.7.1 | **Loom 1.18.2 要求 Gradle ≥ 9.7.0**：用 9.6.1 会以 `No matching variant ... org.gradle.plugin.api-version 9.7.0` 失败（实测） |
| Sponge Mixin | 0.17.4+mixin.0.8.7 | 环境 `version.json` 中声明的库 |
| ModMenu（可选） | 21.0.0-beta.1 | 实测两者的 `fabric.mod.json`：20.0.2 声明 `minecraft: >=26.2 <26.3-alpha.3`（**不支持 26.3**），21.0.0-beta.1 声明 `minecraft: >=26.3-`（支持） |

### 映射方案：恒等映射（本环境无需 Yarn）

本环境的 Minecraft 26.3 客户端 jar 本身就是「**命名版**」——jar 内可直接看到
`net/minecraft/world/level/block/Block.class`，没有混淆名；Fabric API 也按同一套命名提供。
因此工程使用 `gradle/identity-mappings.jar`（内含一份空的 `mappings/mappings.tiny`，命名空间为
`official / intermediary / named`）：Loom 的 remap 流程照常执行，但不会改动任何名字。

两个必须这么做的实测原因：

1. Loom 用 `TinyJarInfo` 读取 **mappings jar**，直接给裸 `.tiny` 文件会以 `Provider "jar" not found` 失败；
2. `remapSourcesJar` 要求映射树里存在 `intermediary` 命名空间，所以 tiny 头部必须带上该列。

**迁移到 Yarn 环境**（例如官方发布 26.3 的 Yarn 之后）：把 `build.gradle` 中的

```groovy
mappings files('gradle/identity-mappings.jar')
```

换成 `mappings "net.fabricmc:yarn:<查到的版本>:v2"`，再把源码里的 Mojang 命名改为 Yarn 命名即可
（`gradle.properties` 的 `yarn_mappings` 已留好占位）。

本环境实测到的 26.3 命名要点（与 1.21.x 时代的常见 Yarn 资料不同）：

| 26.3（本环境） | 常见 1.21.x Yarn 写法 |
|---|---|
| `net.minecraft.resources.Identifier` | `net.minecraft.util.Identifier` |
| `KeyMapping.Category`（对象，需 `register(Identifier)`） | 分类翻译键字符串 |
| `KeyMappingHelper`（`...client.keymapping.v1`） | `KeyBindingHelper`（`keybinding.v1`） |
| `ClientCommands`（`...client.command.v2`） | `ClientCommandManager` |
| `AbstractSliderButton` / `EditBox` / `Button` | `SliderWidget` / `TextFieldWidget` / `ButtonWidget` |
| `LocalPlayer#sendOverlayMessage` | `sendMessage(text, true)` |
| `ServerPlayerGameMode#destroyBlock` | `ServerPlayerInteractionManager#tryBreakBlock` |
| `BlockState#requiresCorrectToolForDrops` / `ItemStack#isCorrectToolForDrops` | `isToolRequired` / `isSuitableFor` |
| `AABB#inflate` | `Box#expand` |
| `PayloadTypeRegistry#serverboundPlay/clientboundPlay` | `playC2S/playS2C` |
| `Permissions.COMMANDS_GAMEMASTER`（`PermissionSet`） | `hasPermission(2)` |
| `Minecraft#setScreenAndShow` / `hasSingleplayerServer` | `setScreen` / `isInSingleplayer` |

### 构建验证记录（本次实测，可复核）

| 步骤 | 命令 / 现象 | 结果 |
|---|---|---|
| wrapper 可用 | `./gradlew --version` | ✅ Gradle 9.7.1 / JVM 25.0.3 |
| 完整构建 | `./gradlew build --console=plain` | ✅ `BUILD SUCCESSFUL`，产出 `build/libs/veinminer-1.0.0.jar` |
| 客户端启动 | `./gradlew runClient` | ✅ Minecraft 26.3 启动，加载 52 个模组（含 `veinminer 1.0.0`） |
| 模组初始化 | 启动日志 | ✅ `[VeinMiner] server-side chain logic initialised (minecraft 26.3)` |
| 配置落盘 | 启动日志 | ✅ `[VeinMiner] 配置已保存: run/config/veinminer.json` |
| Mixin 注入 | 启动日志 | ✅ 无 `InvalidInjectionException`（注入点 `ServerPlayerGameMode#destroyBlock`） |
| **游戏内自测** | `/veinminer selftest`（或 `-Dveinminer.autotest=true` 自动执行） | ✅ 3×3×3 铁矿共 27 个：`destroyed 27/27, left 0, inventory +26, queued 0 => PASS` |
| 上限截断实测 | 配置 `maxBlocks=2` 后同样自测 | ✅ `destroyed 3/27`（中心 1 + 连锁 2），`inventory 2`，队列清空 |

**尚未验证**：耐久耗尽 / 饥饿为 0 的终止条件、时运与精准采集的掉落数值、多人服务器双端联机。

### 安装

1. 安装 Fabric Loader 0.19.5（或更新）的 26.3 实例；
2. 将 Fabric API 与 `build/libs/veinminer-<version>.jar` 放进 `mods/`；
3. 多人服务器：服务端也需要放入同一个 jar（`environment` 为 `*`）。

**可选依赖：** [ModMenu](https://modrinth.com/mod/modmenu) —— 仅用于在模组列表里提供配置入口，
以 `modCompileOnly` 引入，不装也能正常使用（可用客户端命令 `/veinminer` 打开同一界面）。
之所以需要它：Fabric 本身没有配置界面 API，ModMenu 是社区事实标准入口；
配置界面本体为自研轻量 Screen，**未**引入 Cloth Config。

> 如果 Loom 在解析 ModMenu 时出问题，把 `build.gradle` 里的 `modCompileOnly(...modmenu...)` 一行与
> `fabric.mod.json` 的 `entrypoints.modmenu` 一并注释掉即可——功能不受影响，只是少了模组列表入口。
> 同理，`ModMenuIntegration.java` 可一并删除。

---

## 六、自测清单

每一项都给出「逻辑如何保证」，便于人工复核。

| # | 用例 | 预期 | 实现依据 |
|---|---|---|---|
| 1 | 单矿脉连锁 | 按住 V 挖一个铁矿，周围同类矿石全部被采完 | `ChainScanner` 从起点做 26 方向 BFS，只收集同 `BlockState#getBlock()` 的方块 |
| 2 | 对角连通 | 阶梯状/对角摆放的矿石也能连上 | 邻域表由 `{-1,0,1}³` 去掉原点生成，共 26 个方向（含 8 个角方向） |
| 3 | 上限截断 | 矿脉 > `maxBlocks` 时只采到上限即停 | BFS 达到 `maxBlocks` 立即 `return`（BFS 由近及远，先采近处）；队列层 `canContinue` 再按 `destroyed() >= maxBlocks` 兜底 |
| 4 | 耐久耗尽停止 | 工具只剩 1 点耐久时，采完当前方块后队列停止 | 每破坏一个方块后都调用 `canContinue` → `hasUsableTool`（`getMaxDamage() - getDamage() > 0`），不满足即清空队列 |
| 5 | 饥饿为 0 停止 | 饥饿值 0 时不再继续破坏 | `canContinue` 检查 `HungerManager#getFoodLevel() > 0` |
| 6 | 时运 / 精准采集生效 | 时运 III 掉落更多、精准采集掉原矿 | 破坏调用原版 `ServerPlayerInteractionManager#tryBreakBlock`，附魔逻辑原样复用，不手写掉落 |
| 7 | 自动拾取与溢出掉落 | 背包有空间则直接入包；放不下的留在方块原位置 | 破坏前后对比同区域的 `ItemEntity` 集合取差集，`PlayerInventory#insertStack` 放入，`stack` 非空则 `setStack` 保留在地上 |
| 8 | 经验不生成经验球 | 采集煤矿后直接获得经验，地上没有经验球 | 同样用差集捕获新生成的 `ExperienceOrbEntity`，`player.addExperience(...)` 后 `discard()` |
| 9 | 工具等级不足跳过 | 木镐挖钻石矿不会连锁出掉落物 | 扫描阶段 `canHarvest` 复刻原版判断（`state.isToolRequired() && !tool.isSuitableFor(state)`），不满足的方块不进入队列 |
| 10 | 防递归 | 连锁过程中不会指数级扩散 | `ChainGuard.isChaining()` 在破坏事件首行拦截；Mixin 在 `tryBreakBlock` 入口再次标记；`ChainGuard.guardedBreaks()` 可用于核对守卫期间的破坏次数 |
| 11 | 分批破坏 | 64 个方块不会在同一刻全部消失 | `ChainQueue.tick()` 每个游戏刻最多消费 `blocksPerTick` 个 |
| 12 | 队列按玩家隔离 | 两名玩家同时连锁互不干扰 | `Map<UUID, PlayerChainState>`，每个玩家独立队列与计数 |
| 13 | 双端完整功能 | 单人 / 双端都装时功能一致 | 逻辑位于 `main` 入口（双端加载），客户端仅同步按键 |
| 14 | 仅客户端进原版服务器 | 连锁禁用 + 提示一次，且不发自定义包 | `ClientConfigCache` 在多人游戏里延迟 20 tick 后用 `ClientPlayNetworking.canSend(TogglePayload.ID)` 判定；为 false 时不发包并聊天栏提示一次。单人游戏直接放行，不依赖 `canSend` 时序 |
| 15 | 配置本地生效（多人亦然） | 每个玩家用自己的本地配置，无需 OP 权限；互不影响 | 客户端 `ClientConfigCache.save()` 写本地并上报；服务端 `ConfigManager.setPlayerConfig()` 按 UUID 存储，`ChainQueue` 每刻用 `ConfigManager.getFor(player)` 取该玩家配置 |
| 16 | 玩家离线清理 | 玩家掉线后其队列不再继续破坏世界 | `ServerPlayConnectionEvents.DISCONNECT` 移除该玩家的状态 |
| 17 | 工具白名单 | 主手物品不在工具白名单内时不触发连锁；列表留空则不限制 | `BlockBreakHandler` 在触发前调用 `VeinMinerConfig#isToolAllowed`；默认只放行 6 种镐 |
| 18 | 列表界面交互 | 滚轮翻页、点击条目删除、显示「本地化名称 (id)」 | `EntryListScreen` 覆盖 `mouseScrolled` 并重建可见行；条目文案由 `Item/Block#getDescriptionId` 结合游戏语言文件生成 |

### 人工验收建议

1. 造一条 3×3×3 的钻石矿脉，木镐挖之：应**无任何方块被破坏**（等级不足）。
2. 换铁镐，按住 V 挖角上的一个：应整条采完，掉落物入包，无经验球残留。
3. 把 `blocksPerTick` 设为 1：应看到方块**逐个**消失而非瞬间清空。
4. 把 `maxBlocks` 设为 2：应只破坏 2 个方块即停止。
5. 单人打开 `/veinminer`：界面可编辑并保存；多人服务器上：**OP 可编辑并即时应用到服务端**，非 OP 只读并提示需要权限。

---

## 七、已知限制

1. **构建依赖 Yarn 映射**：见第五节「构建前必须先确认的一项」与「构建验证记录」。
2. **Mixin 的 `compatibilityLevel` 为 `JAVA_25`**：若所用 Mixin 版本不认识该值，
   可改为 `JAVA_21` 或删除该行（本模组的注入逻辑不依赖高版本字节码特性）。
3. **客户端命令 `/veinminer`** 仅在客户端注册，多人游戏下同样可打开界面（OP 可编辑，非 OP 只读）。
4. **不在队列中途重新扫描**：连锁开始后新暴露的相邻矿石不会被追加进本次队列，
   这是为了让单次连锁的规模完全由触发瞬间的扫描结果决定（可预测、可验证）。
5. **不接管创造模式飞行挖掘等特殊路径**：模组只挂钩「玩家用原版流程破坏方块」这一事件。

---

## 八、目录结构

```
src/main/java/dev/veinminer/
├── VeinMiner.java                 # main 入口：配置/网络/事件/队列注册
├── config/                        # 配置模型与 JSON 读写
├── network/                       # veinminer:toggle (C2S) 与 veinminer:config_sync (S2C)
├── event/                         # PlayerBlockBreakEvents 挂钩（触发点 + 防递归）
├── chain/                         # ChainGuard / ChainScanner(BFS) / ChainQueue / ChainExecutor
├── mixin/                         # ServerPlayerInteractionManagerMixin（守卫第二道防线）
├── client/                        # 热键、配置缓存与降级检测、ModMenu 集成
│   └── gui/                       # 配置界面：EntryListScreen（滚轮 / 点击删除 / 中英文名）
└── command/                       # /veinminer selftest 游戏内自测
src/main/resources/
├── fabric.mod.json
├── veinminer.mixins.json
└── assets/veinminer/lang/{en_us,zh_cn}.json
```

## 九、许可

MIT
