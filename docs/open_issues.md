# MotionValue 待裁定事项

> 本文件只记录尚未裁定的内容; 已定稿设计见 [design.md](design.md).

## 待裁定

- [ ] **特殊判定性能**: `特殊判定`的一系列判定若使用碰撞箱重叠进行判定的方案, 会非常消耗性能, 需要设计优化方案

### 伤害计算与招式数据待定

- [ ] 攻击侧采用哪一代作品基准; 攻击侧各通道内部的取整规则; 伤害包通道字段.
- [ ] 武器倍率表由本库内置还是使用方提供.
- [ ] 属性种类是否可扩展; 属性值上限是否实现; 伤害包中属性通道的标识.
- [ ] 招式数据模型的字段范围; 数据以代码注册还是数据包提供; 条件分支如何表达.
- [ ] 刃中判定依据(武器中段判定体或按距离); 弹刀回执字段.
- [ ] 冲击源字段格式; 本库动作被打断时的跨库协调方式.
- [ ] 攻击侧事件接口清单与优先级; 受击侧事件回执接口.

### 既有性能 issue 候选优化方案

- [ ] **3.1 事件驱动特殊判定**: 见切/GP/精确闪避/相杀不主动做碰撞箱重叠查询, 而是定义判定时间窗, 在窗口内监听怪物攻击命中(或即将命中)事件; 窗口外零开销. 适合"被怪物攻击打中时触发"的语义.
- [ ] **3.2 粗筛到精筛**: 主动攻击碰撞先用攻击者周围 AABB 或距离平方粗筛候选实体, 再对候选集做精确判定; 仅查服务端存活且可受击的实体.
- [ ] **3.3 扫掠体与单次命中集合**: 用本段攻击的扫掠形状(扫掠球/胶囊/AABB)做一次查询替代逐帧纯重叠检测, 并记录每段已命中的目标防止重复命中.
- [ ] **3.4 缓存与节流**: 按 tick 缓存攻击者周围实体列表; 判定统一在服务端 tick 的固定阶段调度; 客户端只负责表现(动作、特效、卡肉表现).
- [ ] **3.5 判定体数据化**: 判定体形状与关键帧由使用方在招式数据中给出, 便于预计算与复用.
- [ ] **3.6 待裁定**: 上述方案的首选与组合方式.

### 跨库衔接待定

- [ ] **S2-R 范围伤害部位判定细节(本库)**: 哪些范围伤害类型使用弱点优先, 哪些使用距离优先; 距离优先的基准点; 肉质或距离并列时的取舍规则; 范围伤害策略选择 API 的签名(伤害类型与策略绑定, 自定义策略).
- [ ] **S1-R 默认肉质(Somatics-Core)**: Somatics-Core 肉质表中未匹配 DamageType 标签或未配置该伤害类型时使用的默认肉质取值(建议 100).
- [ ] **S4-R 状态系统扩展点(Somatics-Core)**: 具体状态不由两库注册; Somatics-Core 的状态注册与管理 API 需暴露哪些扩展点(状态定义字段, 回调, 与状态事件的配合)待其一侧定; 本库不内置具体状态与效果.
- [ ] **S6-R 玩家状态值 API 细节(Somatics-Core)**: 注册定义字段(数值类型, 初始值, 上限, 消耗与恢复规则, 变更事件, 同步与持久化); 具体状态值(耐力, 翔虫等)由使用方注册.
- [ ] **S7-R 受击响应窗口归属边界(跨库, 待裁定)**: 见切, GP, 精确闪避, 相杀与普通格挡/霸体/无敌帧等受击响应存在于攻击判定完成并输出攻击力之后; 但判定窗口挂载在招式与玩家动作上, 且 design.md 现将其列入本库「特殊判定」. 待裁定: 这些受击响应窗口与默认效果是否归 Somatics-Core(本库只保留动作/招式窗口声明与攻击输出), 还是本库保留窗口, 由 Somatics-Core 执行减伤/无效化并回执结果. 复用参考: Dragon-Motion 的 `WeaponPlugin.defend(...)` 与 `HunterDefenseEventPre/Post/Triggered/Outcome` 生命周期.

### 武器招式资源 API 待细化

**复用基线**: 本节待细化先对照 Dragon-Motion 的 `WeaponModule`/`WeaponBehavior`/`WeaponPlugin`/`EquipmentDefinition`/`WeaponVariants` 与武器包机制, 优先复用现有接口; 详见文末「Dragon-Motion 复用对照」.

**待细化**:
- [ ] **W1 通用框架**: 3 个 API 类型的类与接口命名, 签名; WeaponResourceDefinition 与 WeaponResourceProfile 的字段; 三种视图是否共用同一资源 id (如属性瓶同时需要瓶种选择与储量时如何组合); 资源间依赖与初始化.
- [ ] **W2 数值槽视图(Meter)**: 数值类型(整数或浮点), 上下限, 阶段或等级阈值及其绑定字段; 阶段变化与衰减规则由定义, 招式数据还是事件实现; 哪些资源用 Meter (气刃, 属性瓶储量等).
- [ ] **W3 选择装填视图(Loadout)**: 选项定义(弩子弹, 弓瓶, 瓶种等)及类别校验; 选项对应物品或 NBT 的提供方式; 每个武器 Item 可用选项集合的注册方式; 初始选项, 数量或容量模型, 装填, 切换, 卸载与消耗接口; 与射击或攻击招式的衔接.
- [ ] **W4 序列视图(Sequence)**: 狩猎笛默认存在旋律设计与两种演奏模式(2dos / 世界与荒野)见 design.md; 待细化: 音符定义与每个狩猎笛 Item 可打出的音符集合; 旋律或曲目定义(音符序列长度, 顺序, 重复, 特殊音符), 匹配窗口与演奏队列上限; 旋律是否按武器 Item 白名单限制; 多旋律并存, 刷新与结束规则; 团队作用范围与效果注册方式; 重奏/安可队列与延长规则; 响玉/回声泡区域效果; 相杀旋律; 奏击的判定与插入规则.
- [ ] **W5 资源状态生命周期**: 作用域按玩家还是按武器 ItemStack 保存; 切换武器, 切槽, 死亡或重进时是否保留; 持久化与客户端同步字段; 资源变化与伤害/命中/招式事件的同 tick 结算顺序.
- [ ] **W6 具体资源映射样例**: 气刃->Meter; 弩子弹与弓瓶->Loadout(装填量可按需配 Meter 或并入 Loadout 数量); 瓶种->Loadout, 瓶储量->Meter; 狩猎笛旋律->Sequence; 仅作为 API 适配说明, 具体内容不由本库注册.

### Curios API 依赖、单武器战斗与技能系统

**资料核实(Curios 1.20.x 分支, gradle.properties 版本 5.14.1+1.20.1, 目标 Forge 47.4.0, 许可证 LGPL-3.0)**:
- Curios 定位为饰品/额外装备槽 API. 官方 README 明确: 默认只提供物品栏 GUI 与两个示例物品, 不提供任何内容; 默认没有给玩家任何可用槽位, 槽位按需创建. 饰品槽位通过数据包 `data/<ns>/curios/slots/*.json` (槽位类型定义) 与 `data/<ns>/curios/entities/*.json` (给实体分配槽位) 定义, 物品通过标签 (如 `data/curios/tags/items/...`) 或自定义校验器决定能放入哪些槽位.
- CuriosApi 提供 getSlot(s), getEntitySlots, getItemStackSlots, getCuriosInventory, getCurio, registerCurio, getAttributeModifiers, addSlotModifier/addModifier 等; 饰品本体实现 ICurioItem 或注册 ICurio, 可实现 curioTick, onEquip, onUnequip, canEquip, canUnequip, getAttributeModifiers(SlotContext, UUID, ItemStack), writeSyncData/readSyncData, getDropRule 等.
- 事件: CurioEquipEvent 与 CurioUnequipEvent 为 @HasResult (ALLOW/DEFAULT/DENY), 可拦截装备或卸下; CurioChangeEvent 在服务端变化被检测到后触发, 不可取消, 携带槽位类型, 索引, 原物品与新物品; CurioAttributeModifierEvent 可对饰品的属性修饰进行增删. Curios 自带饰品背包的存储与自身网络同步包.
- Curios 不提供: 技能定义/注册表, 事件驱动判定与条件/效果引擎, 冷却/持续时间/层数, 装备自带技能的数据格式与扫描, 单武器战斗或武器切换限制. 其属性能力只覆盖原版 AttributeModifier, 不识别 MotionValue 的武器性能与自定义伤害管线.

**可行性结论**: 依赖 Curios API 作为前置在技术与许可上可行, 但只能承担"饰品/额外装备槽 + 饰品来源适配 (以及可选的 vanilla AttributeModifier 路径)" 这一层; 单武器战斗规则与技能系统都必须由 MotionValue 自建. 装备自带技能不能只靠 Curios, 因为它只管理放入 Curios 槽位的物品, 不管理主手武器, 副手与护甲栏; 需本库自身的装备/物品来源层与物品技能数据格式. 当前项目 build.gradle 无 Curios 依赖; 单武器锁定与技能系统的规则仍为本文件待裁定内容.

#### C 系列

- [ ] **C1 战斗定义**: 战斗开始与结束的判定(进入战斗的触发, 脱战条件与计时, 死亡/重进/切维度/退出是否重置).
- [ ] **C2 单武器范围**: 一把武器的判定粒度(Item 还是 ItemStack/NBT/槽位), 同一武器内的模式切换与强化态是否允许, 副手/消耗品/工具/原版或其它模组物品是否受限制, 战斗中是否禁止切换快捷栏/物品栏/丢弃/拾取.
- [ ] **C3 单武器执行**: 是否由本库提供战斗状态与武器锁定 API 及事件; 是只在 MotionValue 的招式执行/命中 API 拒绝非当前武器, 还是同时拦截原版左键/右键/快捷栏切换(可能需事件或 mixin); 客户端提示与网络同步; 是否只提供事件供使用方限制.
- [ ] **C4 技能定义与注册**: Skill API 的类与签名; 技能定义字段(触发事件, 条件, 效果, 数值, 持续时间, 冷却, 内置冷却, 层数上限, 刷新规则, 优先级); 技能由代码注册还是数据包/物品 NBT 定义.
- [ ] **C5 触发与判定**: 需要哪些触发事件源(MotionValue 命中/伤害/会心/特殊判定/闪避/派生/武器资源; Somatics-Core 状态与玩家状态值; 玩家血量/受击等), 条件与效果扩展点如何注册, 同事件多技能的排序与冲突.
- [ ] **C6 装备携带技能**: 装备自带技能(武器/护甲/手持/副手等)与 Curios 饰品技能如何统一为技能来源; 物品上的技能数据存储位置与注册方式; 随机词条/强化等级等实例差异是否支持; 来源卸下/替换/破损时技能清理与刷新.
- [ ] **C7 饰品槽位**: 饰品是否要求放入 Curios 槽位; 若需要, 本库自带哪些槽位 id/数量/校验标签及对应 `curios/slots` 与 `curios/entities` 数据; 是否复用整合包或其它模组的槽位.
- [ ] **C8 玩家性能强化**: 强化的具体玩家属性清单(原版 Attribute 如最大生命/移速/攻击力; Somatics-Core 玩家状态值如耐力上限/消耗/恢复, 翔虫; MotionValue 玩家侧数值); 原版 Attribute 走 AttributeModifier, Somatics-Core 玩家状态值是否需要新增固定值/百分比修正器 API.
- [ ] **C9 武器性能强化**: 强化的具体手持武器属性(面板攻击/武器倍率/动作值/属性补正/异常补正/会心/斩味消耗/硬直倍率/特殊判定窗口等); 与强化态通用数值结构的关系; 修正器叠加/取整/优先级与伤害管线的作用时点.
- [ ] **C10 技能效果范围**: 是否只做数值强化(被动/临时增益), 还是也允许技能施加状态, 霸体, 冲击, 回复, 特殊判定, 赋予招式, 改变玩家状态值等; 主动与被动技能是否都支持; 目标是自己/队友/怪物.
- [ ] **C11 运行时状态**: 技能冷却/层数/持续时间/内置冷却的存储位置与作用域(玩家或武器 ItemStack); 下线/切维度/死亡/脱战是否保留; 服务端权威与客户端同步; 是否需要 HUD/提示 API 或只提供给使用方数据.
- [ ] **C12 Curios 前置接入**: 是否确认为 MotionValue 强制前置(编译期 API + 运行期); Curios 版本锁定(1.20.1 可用 5.14.1+1.20.1); 饰品槽位数据由本库提供还是由整合包提供; GeckoLib 等其它前置的最终清单; 由用户在 Gradle 与 mods.toml 配置(按 AGENTS 构建配置不由代理执行).
- [ ] **C13 测试验收**: Curios 槽位分配与饰品穿脱同步, 技能触发与数值修正, 单武器锁定边界(切换/死亡/重进/维度)的验收清单在实现阶段补.

#### H 系列

- [ ] **H1 武器槽定义**: 槽位 id 与显示名, 图标, 排序; 显式 size=1; 校验标签或校验器仅接受本库注册的武器 Item (是否排除其它模组/原版武器); 武器 Item 以 ICurioItem 实现还是 registerCurio 注册; 槽位与玩家实体分配数据的提供方(本库 datapack 还是整合包).
- [ ] **H2 狩猎模式状态机**: 默认按键与是否可配置; 切换还是按住; 激活条件(武器槽有有效武器, 是否限制只能在非战斗/安全状态激活); 退出条件(再次按键, 武器被取走或替换, 死亡, 重生, 切维度, 脱战, 下线)及各自是否清空模式; 失败提示.
- [ ] **H3 单武器锁定与模式关系**: 战斗开始/结束是否等同于狩猎模式激活/退出; 战斗中 CurioEquipEvent/CurioUnequipEvent 是否取消对武器槽的改动; 战斗中是否禁止主手使用其它武器与工具/消耗品; 攻击时使用的武器数据与手持物品关系; 原型 mod 的具体实现行为需读取原型代码或由用户说明后迁移.
- [ ] **H4 装饰品槽位绑定模型**: Curios 槽位按单一共享类型管理(缩容从末尾删槽, 不能区分哪件装备贡献)还是按装备来源拆分槽位类型(如武器/头/胸/腿/脚)或按来源记账; MH 式装饰品等级与孔位是否通过 Curios 槽位校验器/标签实现; 如何确保脱下某件装备只卸下该装备对应的装饰品.
- [ ] **H5 槽位数来源与施加方式**: 每个武器/护甲的装饰品槽位数量由使用方以何种形式提供(Item 注册, ItemStack NBT, EquipmentDecorationProvider); 武器在 Curios 槽内与护甲在 vanilla 装备槽内, 是复用 Curios 自动读取 SlotAttribute 属性修饰(LivingEquipmentChangeEvent 与 Curios item tick)还是由 DecorationSlotApi 统一手动 addTransientSlotModifiers/removeSlotModifiers; 每件装备修饰器 UUID 与顺序, 固定值还是百分比槽位修饰.
- [ ] **H6 缩容与装饰品卸下**: 缩容时移除哪些索引的装饰品; 是否在缩减前主动将对应装饰品从 Curios 卸下并归还背包或掉落; 背包已满时掉落位置; 卸下时触发的 CurioChangeEvent/CurioUnequipEvent 与技能移除; 装备无法卸下或装饰品无法移出时是否允许取消卸下装备.
- [ ] **H7 重算与同步时机**: 登录, 重生, 切维度, Curios 重置, 装备变化, 武器槽物品 NBT 变化, 升级改造, 数据包 reload 时如何重算; 服务端权威与客户端同步; 手动槽位修饰是否随 Curios 同步包同步, 是否需要强制刷新或重挂; 跨维度/重登后的 transient 修饰持久化与恢复.
- [ ] **H8 Curios 前置细节**: Curios 版本锁定(1.20.1 可用 5.14.1+1.20.1, 待确认); 硬前置声明与运行配置 mixin remap; 本库是否自带 CuriosDataProvider/datapack 槽位数据; 其它前置(GeckoLib)最终清单.
- [ ] **H9 原型复用**: 原型 mod 中狩猎模式, 武器槽, 状态同步与锁定的实现细节尚未读取; 需要原型代码位置或行为说明后对照本库 API-only 原则拆分为注册, 判定与事件.
- [ ] **H10 装饰品技能衔接**: 装饰品本身携带技能的数据格式, 生效/移除时机与 H4-H6 的装饰品卸下联动; 与前 C4-C6, C10 技能定义合并设计.

### 武器机制扩展 API 待定

- [ ] API 命名, 签名, 包归属与最终类/接口数量; 是否接受 analysis.md「武器机制扩展 API 草案」中的合并(例如将 RiderDamageApi 作为 Effect 子类型, 将 ChargeApi/ChannelApi 并入 ActionRuntimeApi 的内部组件).
- [ ] ActionWindowApi/ReactionApi 与 design.md 特殊判定(见切/GP/精确闪避/相杀)的关系: 是替换为统一窗口模型还是保留四个命名预设在其上实现; 多窗口优先级与冲突规则.
- [ ] Trigger/Condition/Effect 与技能系统 C4-C13 的关系: 是否共用同一套触发器与效果模型, 以及技能定义与招式效果定义的边界.
- [ ] 跨库职责接口: 攻击侧输出与受击侧结算之间的接口字段, 事件顺序与跨库入口; 受击响应窗口边界见 S7-R.
- [ ] 服务端与客户端边界: 窗口, 蓄力, 通道, 冷却, 状态的客户端只读快照字段; 输入意图校验; 投射物/区域/附属实体的生成与同步策略; 持久化范围(重登, 切维度, 死亡).
- [ ] G21 集中模式细则: 哪些强化态声明支持集中模式; 集中模式的具体效果(方向修正/瞄准辅助/派生变化/资源消耗等); 启用与退出按键; 是否与狩猎模式按键冲突.
- [ ] CompanionApi 是否本次纳入还是推迟到操虫棍实现阶段; 附属实体采用原版实体还是自定义持久化实体, 以及其伤害与采集入口.
- [ ] 各统计量的取整, 结算顺序, 优先级与事件可改写字段.

## 参考资料

### Dragon-Motion 复用对照

**来源**: [Rotten-flower/Dragon-Motion](https://github.com/Rotten-flower/Dragon-Motion) `master` 的 `README.md`, `AGENTS.md`, `CONTRIBUTING.md`(该仓库无独立 `docs` 目录, `README.md` 即当前开发与扩展说明), 以及 `lib/` 与 `addition/hunter/` 的关键公开接口. 因仓库过大未克隆, 通过 GitHub API 读取文档与源码.
**定位**: 本项目与 Somatics-Core 由 Dragon-Motion 的 HuntLib 拆分而来. 拆分不改变原设计语义时优先复用原有接口与数据模型; 只有跨越拆分边界或依赖方向不允许时才另设接口. 以下为复用基线, 不解除相关待裁定的未定状态.

#### 武器注册与武器包(本库优先复用)

- `WeaponModule(ContentId id, Map<ContentId, ActionDefinition> actions, ComboTable combos, Supplier<WeaponBehavior> factory)`: 登记一种武器的动作目录与行为工厂; 动作目录不可变并校验所有派生目标存在; 每次创建行为返回新实例. 作为招式/攻击者注册与 W1-W6 的复用基线.
- `WeaponBehavior`: 输入只返回提案(`propose`/`branches`/`initialState`/`acceptsState`/`prepareAction`/`continuation` 等), 核心确认前不扣资源, 不改世界, 不改武器状态; 作为动作运行时与武器状态契约的复用基线.
- `WeaponPlugin`: 服务端武器插件接口(`id`/`controls`/`selected`/`step`/`afterMovement`/`close`/`defend`); 每次 tick 一步, 每次接触一次结算; 由 `ContentModules`/`ContentModulesWeapon` 注册并安装. 作为武器插件与服务端结算模型的复用基线.
- `EquipmentDefinition(id, source, weaponType, ruleset)`: 外观来源, 武器类型与作品规则分离; `WeaponCategory` 现有 LONGSWORD/GREAT_SWORD/DUAL_BLADES/SWITCH_AXE; 作为装备与武器静态特性注册的复用基线.
- `WeaponVariants`/`WeaponVariantBases`/`WeaponPacks`: 武器包 ZIP 注册, 以原型继承数值, 服务端重载用 PackStats 合并后同步客户端; 作为武器包与动态注册的复用基线.
- 伤害与防御事件: `HunterDamageEventHit(player, target, source, contact, raw, element, elementDamage, affinityMultiplier)` 与 `HunterDamageEventPre/Post` 作为攻击侧伤害包与事件模板; `WeaponPlugin.defend(ServerPlayer, DamageSource, float): double` 与 `HunterDefenseEventPre/Post/Triggered/Outcome` 作为 S7-R 受击响应窗口的现有参考实现(现位于 Hunter 侧, 拆分时评估保留本库窗口还是移交 Somatics-Core 执行).

#### 怪物注册与承伤(归 Somatics-Core, 本库读取其接口)

- `Hitzone`(cut/blunt/shot/fire/water/thunder/ice/dragon/stun 九项) + `HitzoneProvider.hitzone(Entity part, Vec3 origin)` + `enraged()`; 对应 Somatics-Core 第19/20/21/28条, 复用为肉质, 属性吸收与愤怒补正的基线.
- `PartAnchorProvider`/`PartAnchor`: 相对宿主原点的部位锚点; `Combat`: 每只怪物一个服务端实例, 逐 tick 推进并随宿主存档, `hit` 只执行实际扣血并返回扣血量, 部位/异常/掉落统一结算; `HitEvent`/`HitEventResult(damage, stages, statuses)`; `PartBreakEventPre`(可取消)/`PartBreakEventPost`(带 dropped); `PartRuleProfile`(schema=1 的不可变 JSON 规则, 含 counters 的 gain source/scale/fixed, round_size, decay delay_ticks/per_tick, thresholds 的 id/value/mode/reset/states 与 damage_rules); `Ailment`(POISON/PARALYSIS/SLEEP/BLAST/STUN/EXHAUST)与 `StatusProfile`/`StatusState`; `Impact(source, point, region, part, kind, damage, rates, buildup, hitzoneApplied, suppliesResolved)` 与 `ImpactKind`(CUT/BLUNT/SHOT/OTHER).
- 上述怪物侧接口由 Somatics-Core 承接并尽量保持原形; 相关受击待裁定先评估复用这些既有接口, 只有拆分后需要扩展的差异(例如按 DamageType 标签索引肉质, 属性肉质/耐性扩展)才进入待裁定.