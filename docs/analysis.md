# MotionValue 设计分析

> 本文记录武器回顾, 通用 API 草案与分析依据; 定稿设计见 [design.md](design.md); 未决事项见 [open_issues.md](open_issues.md).

## 资料依据

- [猎人工坊(MHWI 数据站)术语表](https://mhdatalab.com/glossary), [玩家伤害计算器](https://mhdatalab.com/world/damage-simulator), [大剑动作值](https://mhdatalab.com/world/weapon-moves/gs), [太刀动作值](https://mhdatalab.com/world/weapon-moves/ls), [盾斧动作值](https://mhdatalab.com/world/weapon-moves/cb), [mhwilds-calculator](https://github.com/chanleyou/mhwilds-calculator).

## 武器机制扩展 API 草案

> 本节为武器回顾产生的 API 草案; 所有类名, 方法签名, 字段与包归属均为提案; 未定事项见 [open_issues.md](open_issues.md).

### 武器回顾: 14 把武器与 API 缺口

**范围**: 按怪物猎人: 崛起-曙光的14把武器逐一核对现有 design.md, API 草案与未决条目. 结论: 通用动作/招式, 武器资源, 技能, Curios, 受击部位基础能力已覆盖多数共性, 但以下 API 类别缺失或仅有零散未定项, 需补入 API 草案.

**逐武器核对(现有能力可覆盖的不再列出, 仅列缺口)**:
- 大剑: 多段蓄力(按住/松手/过蓄/蓄力时间修正); 肩撞的减伤/霸体与蓄力等级跳过; 一丝呵成架势的反击判定; 蓄力中移动与派生.
- 太刀: 气刃槽阶段(白/黄/红)的时间衰减与降级; 见切/特殊纳刀/居合的收刀状态与判定窗口; 气刃等级对动作值与可用招式的联动; 气刃兜割(登龙)多段与翔虫技位移.
- 片手剑: 普通格挡与格挡反击/升龙反击; 后撤步无敌帧与位移; 持刀使用道具的动作屏蔽规则; 蓄力斩; 盾击的气绝积蓄贡献.
- 双剑: 鬼人化期间持续消耗耐力; 鬼人槽命中积蓄与鬼人强化状态联动; 持续资源消耗与低耐力强制退出的通用 API; 强化态下的移动速度/回避修正.
- 大锤: 移动蓄力与多级蓄力; 气绝/减气积蓄值贡献; 蓄力中的减伤/霸体; 蓄力等级与数值联动.
- 狩猎笛: 音符与旋律 Sequence API 已覆盖匹配/激活; 缺口是旋律增益/回复的团队范围(光环)效果, 持续时间/刷新/来源移除, 音波等固定/特殊伤害通道.
- 长枪: 普通格挡/精准防御/格挡反击; 防御性能/防御强化/耐力消耗/削血/击退; 盾牌突进等位移与格挡中移动.
- 铳枪: 格挡; 炮击类型/等级与装填数(武器静态特性/资源); 炮击固定伤害与无视肉质; 龙击炮冷却/装填; 龙杭炮/龙击炮的爆炸与滞留判定; 炮击部位破坏补正.
- 剑斧: 模式/强化态/资源已有; 缺口是剑模式觉醒槽的持续消耗或强制退出; 属性解放突刺的附着抓取(贴怪)状态; 瓶爆的延迟/多段爆炸; 瓶类型与属性/异常/气绝伤害通道.
- 盾斧: 剑充能/装填转移与多资源槽联动; GP与普通格挡共用防御 API; 瓶爆炸(多瓶多发AOE/延迟)的伤害体; 红盾/红剑/斧强化的持续时间与消耗; 超载/弹刀惩罚.
- 操虫棍: 猎虫作为可指挥附属实体(召唤/飞行/攻击/返回/命中采集); 按部位返回采集结果(精华颜色)的部位数据接口; 三色精华的定时增益/刷新/层数; 空中跳跃/空中连段/翔虫位移; 猎虫粉尘/印记的滞留伤害或效果区域.
- 轻弩: 投射物与弹道 API(子弹/射线/重力/散射/贯穿); 速射的多发时序; 起爆龙弹的放置/延迟引爆/遥控触发; 弹药特殊效果(状态积蓄/固定伤害/爆炸); 后坐力/装填/走射与移动限制; 会心距离/有效距离补正.
- 重弩: 同上投射物/弹药; 蓄力射击(蓄力 API); 机关龙弹的持续引导开火与热量/槽消耗; 狙击龙弹/特殊弹的充能与冷却; 盾牌的自动格挡; 后坐力与架盾移动限制.
- 弓: 蓄力等级/保持/松手与蓄力步保蓄; 每把弓各蓄力等级对应的箭种(连射/扩散/贯通)静态配置; 箭矢投射物(多箭散射/贯穿多段/龙之箭贯穿); 弓瓶(强击/接击/状态瓶等)装填选择与持续时间或次数消耗; 曲射的降雨区域滞留判定; 射击耐力消耗; 会心距离.

#### G 系列(提案)

- **G1 蓄力 API(ChargeApi)**: 多段蓄力进度/等级; 按住, 松手, 过蓄; 蓄力时间/蓄力倍率修正; 蓄力保持/跳跃保蓄; 蓄力中霸体/减伤/移动限制; 按等级派生不同招式.
- **G2 通用架势与防御 API(GuardApi/StanceApi)**: 攻击方的架势与防御动作窗口、招式数据; 格挡/防御体系(格挡等级/防御性能/防御强化, 无法格挡攻击, 耐力消耗, 削血, 击退硬直)属武器动作, 归本库(2026-12-22 分工裁定); 无敌帧/减伤/霸体等响应的接口边界见 design.md 跨库衔接; 见切, GP 等特殊判定不再由库注册具体类型, 改由本库通用 API 供使用方自行选取效果, 仅在使用端激活时判定, 判定成功时抛出事件; 常规特殊判定在激活时间内玩家本体受击即判定, 有角度限制的防御判定(如 GP)封装 Minecraft 原版盾牌的防御判定与防御成功事件.
- **G3 投射物与远程弹道 API(ProjectileApi)**: 实体弹/射线命中/抛物线/重力; 散射多弹与穿透多段命中(需区别于近战每段同目标一次); 弹速/寿命/碰撞/失效; 发射者与弹药数据上下文; 速射/多发时序; 射击动作, 装填, 后坐力; 会心距离/距离补正.
- **G4 延时与滞留判定体 API(HazardApi)**: 延迟引爆/地雷/曲射雨/龙杭炮/瓶爆/粉尘/音波区域; 世界或附着坐标, 触发条件, 周期 tick, 寿命, 归属者; 每次结算复用范围伤害部位判定与去重.
- **G5 持续引导与通道攻击 API(ChannelApi)**: 按住持续开火/持续多段动作(机关龙弹, 属性解放, 鬼人乱舞等); tick 间隔与命中段, 每 tick 资源/弹药消耗, 热量或累积槽, 中断/收招事件.
- **G6 冷却与次数充能 API(CooldownApi)**: 招式/特殊动作的冷却, 次数充能与自动回复; 龙击炮, 起爆龙弹, 特殊弹, 翔虫技冷却等; 与 Somatics-Core 玩家状态值/武器 Meter 的边界.
- **G7 数值修正器与 Buff/光环 API(ModifierApi/BuffApi)**: 对玩家与武器属性的固定值/百分比/乘区修正; 来源(技能, 强化态, 旋律, 精华, 药)与优先级, 叠加/互斥; 持续时间/刷新/层数/到期; 团队范围增益/减益与作用对象. 现有强化态通用数值结构可复用为一种来源.
- **G8 武器静态特性 API(WeaponTraitApi)**: 按 Item 注册类型安全的静态参数(瓶种, 炮击类型/等级, 弹药/装填数, 蓄力等级与各等级箭种, 音符集, 猎虫性能等), 与 WeaponResourceProfile 的运行期状态区分.
- **G9 武器资源扩展**: Meter 的阶段定时衰减/降级; 持续消耗与阈值强制退出; 资源等级改变可用招式与动作值; 命中回充/未命中惩罚的声明式联动; 资源条件与强化态/招式修正绑定.
- **G10 积蓄值系统 API(AccumulationApi, 跨库)**: 本库负责每次命中的异常/气绝/减气/骑乘/部位破坏积蓄贡献值字段与调用衔接; 受击侧相关接口见 Somatics-Core 第23条; 接口字段待双方裁定.
- **G11 伤害通道与伤害包 API(DamagePacketApi, 跨库)**: 本库构建并输出伤害包: 物理(斩/打/弹), 属性, 异常积蓄贡献, 固定/无视肉质伤害(炮击/音波/瓶爆), 部位破坏补正, 忽略肉质/防御等输出标志; 受击侧接收与减伤结算见 Somatics-Core 第22条; 接口字段与事件顺序待双方裁定.
- **G12 部位数据与采集 API(跨库)**: 部位标签已由 Somatics-Core 裁定添加(见其 design.md), 肉质只读查询见其 open_issues 第28, 33条, 使用方附加数据接口仍待定; 本库读取部位数据用于弱点优先等攻击过程, 并在命中后向使用方提供采集类效果所需的部位结果.
- **G13 输入模型 API(InputApi)**: 单击/按住/松手/连打, 多键组合, 方向+按键, 蓄力松手事件与预输入; 当前派生表只定义了时间窗与预输入缓冲, 缺少按键语义.
- **G14 动作位移/空中状态/附着 API(MotionApi)**: 招式根运动/速度曲线/位移与碰撞; 后撤步/突进; 空中跳跃与空中派生; 附着抓取目标并随目标移动(属性解放突刺); 与 Somatics-Core/服务端同步的边界.

**与既有条目的关系**: G7/G9 与 W1-W6, C4-C11 合并设计; G10/G11/G12 与 Somatics-Core 的接口待定项见 open_issues.md. 以上均为 API 草案提案, 名称与签名待细化.

### 世界与荒野回顾与 API 缺口

**范围**: 在崛起-曙光14把武器回顾基础上, 补入怪物猎人: 世界(含冰原)与怪物猎人: 荒野中保留的武器设计. 通用机制继承 G1-G14.

**世界/冰原保留的新增通用机制**:
- 投射器: 装填投射器弹药(石块, 各种投射物), 瞄准射击; 部分武器招式后可接强化射击(投射器连携).
- 武器机制补充: 大锤力量蓄力; 长枪力量防御吸收伤害并强化反击; 盾斧红斧(斧强化)持续消耗并附加额外伤害段; 剑斧剑模式觉醒槽满时每击附加瓶爆; 铳枪龙杭炮(附着型起爆); 轻弩起爆龙弹与回避装填; 片手剑完美突击(Perfect Rush)的节奏时机输入; 狩猎笛重奏/安可(旋律延长与追加演奏).

**荒野保留的新增通用机制**:
- 集中模式: 仅部分强化态可启用(由强化态授权, 普通状态不可用); 具体哪些强化态支持, 集中模式的效果与操作见 G21 与 open_issues.md.
- Offset Attack(相杀): 预判时机以特定招式与怪物攻击相抵, 可抵消伤害并使怪物踉跄/创造追击; 多个武器拥有.
- 武器机制补充: 狩猎笛响玉(回声泡)区域与相杀旋律; 铳枪全弹/多龙杭系派生; 双剑鬼人化/强化循环; 远程武器的追踪/标记箭矢与弓的标示弹/追踪; 部分武器强化态与集中模式的联动.

**逐武器追加缺口(仅列世界/荒野保留的新增需求)**:
- 大剑: 强化射击派生与投射器弹药; 荒野相杀(Offset Attack); 部分强化态集中模式; 真蓄力斩等招式的时点/位置判定.
- 太刀: 冰原特殊纳刀/居合已经在 G2 内; 荒野相杀窗口与结果可配置; 部分强化态集中模式.
- 片手剑: 完美突击(Perfect Rush)的连续时机输入判定(成功/失败分支); 荒野相杀; 部分强化态集中模式.
- 双剑: 荒野强化态的集中模式与鬼人槽/耐力联动; 世界/冰原投射器连携(如适用).
- 大锤: 力量蓄力(可保持的强化蓄力状态); 荒野相杀; 部分强化态集中模式.
- 狩猎笛: 重奏/安可(旋律延长与再演奏)与旋律序列缓存; 响玉/回声泡区域(对友方增益与对敌方伤害); 相杀旋律; 部分强化态集中模式.
- 长枪: 力量防御(吸收伤害并强化反击); 荒野相杀; 部分强化态集中模式.
- 铳枪: 附着型龙杭炮起爆物; 全弹/炮击系新增派生; 部分强化态集中模式.
- 剑斧: 觉醒槽满时每击附加瓶爆(额外命中伤害); 零距离属性解放的附着抓取; 荒野相杀与全解放系; 部分强化态集中模式.
- 盾斧: 红斧强化态的连续额外伤害段与持续能量消耗; 荒野相杀; 部分强化态集中模式.
- 操虫棍: 猎虫标记/采集扩展; 部分强化态集中模式; 投射器连携(如适用).
- 轻弩: 回避装填(闪避中装填); 投射器弹药与强化射击; 起爆龙弹的附着/触发类型; 部分强化态集中模式.
- 重弩: 特殊弹与盾牌; 荒野相杀; 部分强化态集中模式.
- 弓: 荒野标示弹/追踪箭(标记目标后箭矢诱导); 曲射区域; 部分强化态集中模式.

#### G15-G21 追加 API 类别(提案)

- **G15 额外命中/追加伤害 API(RiderDamageApi)**: 主命中后附加独立伤害包或周期伤害(剑斧觉醒瓶爆, 盾斧红斧附加段, 音波, 枪械特殊弹爆等); 触发条件(命中/资源状态/技能), 每段伤害通道, 内置冷却, 目标选择(同部位/AOE), 与主伤害的事件顺序.
- **G18 投射器/副武器弹射 API(SlingerApi)**: 投射器弹药的装填/数量/切换, 瞄准与弹道, 部分招式后的强化射击/弹射派生, 拾取与兼容性由使用方注册; 可复用 Loadout 与 Projectile API.
- **G19 相杀扩展 API(OffsetApi)**: Offset Attack 的可配置结果(完全抵消/减伤/使怪物踉跄/反击追击, 多段攻击的相杀规则), 判定窗口与触发事件, 以及招式命中判定与怪物攻击的相抵规则; 扩展 G2.
- G20 狩猎笛与世界旋律扩展: 在「狩猎笛与旋律」的默认旋律与两种演奏模式基础上, 扩展重奏/安可的多首旋律队列与延长规则, 响玉/回声泡等区域效果(可同时作用于友方与敌方), 相杀旋律与奏击; 将 G7 的团队光环与 G4 的滞留判定体结合. 具体规则见 open_issues.md.
- G21 集中模式 API(FocusModeApi): 仅声明支持集中模式的强化态可启用; 由强化态定义或技能授权, 提供启用/退出条件, 可用招式与派生变化, 瞄准/方向修正或目标选择, 资源消耗, 客户端视角/瞄准表现与服务端校验; 具体支持集中模式的强化态列表, 效果, 按键与退出规则见 open_issues.md.

### 通用 API 设计草案汇总

**说明**: 本节汇总 G1-G15, G18-G21 等武器回顾产生的 API 草案, 并把逐武器清单中散落但未单列的通用需求(如操虫棍猎虫这类附属实体)一并抽象. 所有 API 均为提案, 类名与签名待细化; 未定问题见 open_issues.md.

#### 一、共同抽象原则

- 只提供机制与契约; 武器, 招式, 状态, 数值, 资源与内容全部由使用方注册.
- 统一四段式: 定义注册(Definition/Registry) -> 运行时入口(Api) -> 事件(Events) -> 数据对象(DTO).
- 服务端权威: 客户端只发送输入意图并读取只读同步快照; 判定, 资源扣除, 伤害, 冷却与状态变更都在服务端结算.
- 优先扩展现有 API 而不是另起炉灶: G9 扩展现有 WeaponResource; G18 复用 Loadout 与 Projectile; G21 依托强化态与 StateApi; G2/G19 统一到动作窗口与响应模型.
- 触发, 条件与效果共用一套声明模型(Trigger/Condition/Effect), 招式, 强化态, 技能与物品效果复用同一套契约.
- 以下 API 名称, 方法签名, 字段与包归属均为提案; 不涉及具体武器名或数值.

#### 二、动作与输入族

**1. ActionRuntimeApi(动作运行时)**
- 作用: 查询与控制玩家或怪物当前动作实例, 是所有窗口, 蓄力, 通道, 位移与追加效果的宿主.
- 数据: ActionInstance(动作 id, 来源武器 ItemStack, 当前阶段/phase, 已进行 tick, 总时长, 派生链上下文, 打断原因); ActionPhase(阶段 id, 起止 tick, 可取消标志).
- 能力: getCurrentAction, getPhase, isInAction(标签或动作 id), requestCancel, requestInterrupt; 动作定义中的阶段与窗口由使用方注册.
- 事件: ActionStarted, ActionPhaseChanged, ActionEnded, ActionInterrupted(含原因); 与既有招式, 派生表, 连携态衔接.

**2. ActionWindowApi 与 ReactionApi(动作窗口与响应; 覆盖 G2 与 G19)**
- 作用: 统一所有限时窗口及其受击/命中响应; 普通格挡, 精准防御, GP, 自动格挡, 格挡反击, 无敌帧, 霸体, 减伤, 相杀(Offset Attack)都是该模型的内置预设或配置.
- ActionWindowDefinition: 窗口类型(可扩展标签或内置预设 INVULNERABLE, SUPER_ARMOR, DAMAGE_REDUCTION, GUARD, PERFECT_GUARD, COUNTER, OFFSET 等), 所属动作与阶段, 起止 tick, 优先级, 触发条件, 可取消标志, 参数载荷.
- ReactionRule: 当窗口被来袭攻击或事件命中时的结算策略, 例如完全无效化, 按公式减伤, 格挡(消耗耐力, 削血, 击退硬直, 防御性能/防御强化等级), 反击(触发后续招式或资源变化), 相杀(完全抵消, 减伤, 使目标踉跄, 触发追击, 多段攻击判定规则).
- 能力: 按玩家/怪物查询当前生效窗口, 解析受击响应的最高优先级结果, 触发反击或相杀后续; 同一受击命中多个窗口时沿用既有规则只结算最高优先级, 其余不触发; 响应可被事件取消或改写.
- 事件: WindowOpened/Closed, ReactionTriggered(含窗口类型, 来源攻击, 原始伤害, 命中部位), ReactionResolved, CounterTriggered, OffsetTriggered; 防御等级, 耐力消耗, 削血与击退参数走 ModifierApi/WeaponTraitApi.

**3. ChargeApi(蓄力状态; 覆盖 G1)**
- 作用: 通用的多段蓄力运行时, 覆盖大剑, 大锤, 弓, 重弩, 铳枪蓄力炮击, 片手剑蓄力斩等.
- 数据: ChargeState(持有者, 蓄力键/定义 id, 当前等级, 等级阈值, 已蓄力时长, 进度比例, 是否按住, 是否过蓄).
- 能力: begin, advance, release, cancel, query; 支持蓄力时间与上限修正(集中类技能), 松手按等级触发派生, 过蓄处理, 蓄力保持(如蓄力步/位移保蓄), 等级变化事件; 蓄力中的霸体, 减伤, 移动限制通过 ActionWindowApi/MotionApi 声明.
- 事件: ChargeStarted, ChargeLevelChanged, ChargeReleased(含等级), ChargeOvercharged, ChargeCanceled.

**4. ChannelApi(持续引导/通道动作; 覆盖 G5)**
- 作用: 通用的按住持续动作与周期触发运行时, 覆盖机关龙弹, 属性解放, 鬼人乱舞类持续动作.
- ChannelSpec: 所属动作, 持续条件, tick 间隔, 最大 tick 或时长, 每 tick 触发的效果列表(伤害包, 投射物, 区域, 资源变化), 每 tick 资源/弹药消耗, 热量或累积槽定义, 中断条件, 结束清理.
- 能力: start, stop, isActive, getElapsedTicks, getStacks; 事件 ChannelStarted, ChannelTick, ChannelEnded, ChannelInterrupted.

**5. InputApi(输入意图; 覆盖 G13)**
- 作用: 把原始按键抽象为可注册, 可校验的动作意图, 屏蔽平台与键位差异.
- 数据: InputIntent(意图 id, 类型: 单击, 按住, 松手, 连打, 多键组合, 方向加按键, 长按时长), TimingChain(连续时机判定序列及各步时间窗与成功/失败分支).
- 能力: 客户端映射为意图并发送请求; 服务端按当前动作, 状态与窗口校验并路由到派生, 蓄力释放或时机判定; 预输入缓冲; 事件 InputAccepted, InputRejected, TimingJudgment(成功/失败).
- 覆盖完美突击等连续时机输入与蓄力松手.

**6. MotionApi(动作位移与空间状态; 覆盖 G14)**
- 作用: 动作期间的服务端权威位移与空间状态; 不替代客户端动画与渲染.
- MotionSpec: 按阶段定义的根运动/速度曲线/加速度/位移轨迹, 重力与空中标志, 碰撞与贴地策略, 朝向与锁定规则; 方法 apply, stop, query; 服务端 tick 与客户端插值.
- AttachmentSpec: 附着到目标实体或部位的坐标提供者, 随目标移动, 脱离条件, 附着期间的受击/免疫/位移限制; 用于招式附着(如剑斧零距离属性解放, 铳枪附着起爆物).
- 事件: MotionStarted, MotionPhaseChanged, MotionEnded, AttachmentAttached/Detached; 覆盖后撤步, 突进, 跳跃, 空中派生, 附着抓取.

#### 三、世界实体与效果族

**7. ProjectileApi(投射物与弹道; 覆盖 G3 并吸收 G18)**
- 作用: 通用远程弹道, 射线, 抛物线弹, 散射, 穿透, 追踪与标记箭矢, 以及投射器弹药(由 Loadout 选弹 + ProjectileApi 发射 + ActionWindowApi 声明强化射击派生组成).
- ProjectileDefinition/LaunchSpec: 运动模型(射线命中, 匀速/加速直线, 抛物线/重力, 追踪, 标记跟随), 散射数量与角度, 速度, 寿命, 穿透次数与多段间隔, 世界碰撞策略, 归属者与阵营.
- ProjectileContext: 发射者, 武器 ItemStack, 触发招式, 蓄力等级, 使用的弹药/资源快照, 发射位置与方向(服务端校验后的快照).
- 能力: launch(spec, context), query, remove; 同一目标的命中去重/多段命中记录; 事件 ProjectileLaunched, ProjectileHit(含命中上下文), ProjectileTick, ProjectileExpired; 弹着伤害走 DamageApi/RiderDamageApi.
- 覆盖子弹, 箭矢, 速射多发, 散射, 贯穿多段, 龙之箭, 标示/追踪箭与投射器弹药; 会心距离等补正通过 DamageApi 的命中上下文与 ModifierApi 计算.

**8. HazardApi(区域与滞留/触发体; 覆盖 G4 与 G20 的区域部分)**
- 作用: 通用世界或附着型滞留判定体/触发体, 覆盖延迟爆炸, 地雷, 曲射雨, 瓶爆, 龙杭炮, 粉尘, 音波区域与响玉/回声泡.
- HazardDefinition: 锚点(世界坐标或随实体/部位移动), 寿命, tick 间隔, 触发模式(生成即触发, 延迟触发, 周期触发, 接触触发, 指定命中标签触发, 外部信号触发), 每 tick/触发时的效果列表(伤害包, 回合伤害, 状态/数值修正, 资源变化, 生成投射物), 目标策略(自己/友方/敌方/全体), 归属者与阵营, 共存/叠加规则.
- 能力: spawn(definition, context), query, trigger, remove; 效果复用 DamageApi, AccumulationApi, StateApi/ModifierApi; 每次伤害结算复用本库的范围伤害部位判定.
- 事件: HazardSpawned, HazardTriggered, HazardTicked, HazardExpired.

**9. CompanionApi(附属实体/召唤物; 补入逐武器清单中的通用缺口)**
- 作用: 通用的归属实体的召唤, 指令, 行为状态机与交互, 覆盖操虫棍猎虫及其他未来附属单位(非怪物 AI).
- CompanionDefinition: 绑定物品/武器, 实体类型或自定义派生物, 行为状态机(待命, 跟随, 攻击, 返回, 特殊), 目标选择器, 寿命/资源(如猎虫耐力), 攻击数据(投射物或直接命中).
- 能力: summon, despawn, command, recall, query owner/state; 命中回调返回 HitResult 与部位数据(供采集类效果使用); 同步与持久化策略由定义声明.
- 事件: CompanionSummoned, CompanionStateChanged, CompanionHit, CompanionReturned, CompanionDespawned.

#### 四、伤害与跨库结算族

**10. DamageApi 与 DamagePacket(伤害通道与伤害包; 覆盖 G11, 跨库)**
- DamageChannel: 可注册的通道定义(物理斩/打/弹, 属性, 异常积蓄, 固定/无视肉质, 部位破坏补正等); 每通道含数值, 元素/状态 id, 忽略肉质/防御等标志.
- DamagePacket: 来源(攻击者, 武器栈, 招式 id, 命中 id), 通道列表, 标签, 命中上下文(部位, 命中位置, 来源与目标距离/夹角, 时序, 部位数据), 倍率信息.
- DamageApi: build/combine/modify(通过攻击方伤害修正链), preview, resolve; 本库只构建并输出伤害包(各通道原始值与攻击侧标志); 事件 DamagePreResolve(可改写), 受击结算后由 Somatics-Core 回执最终伤害与受击结果, 本库再抛出 DamageResolved; 最终把选中的单一部位交给 Somatics-Core 结算并回传结果.
- 命中上下文同时为远程会心距离, 部位条件效果提供统一输入.

**11. RiderDamageApi(额外命中/追加伤害; 覆盖 G15)**
- RiderDamageRule: 触发源(主命中, 主命中后的通道 tick, 状态 tick, 资源消耗时), 条件(资源等级/状态/冷却/部位标签), 伤害包模板(可引用武器固有参数, 资源等级, 命中上下文), 目标策略(与主命中同部位, 同目标, 范围), 程序间隔或内置冷却, 最大触发次数.
- 能力: 注册规则, 在触发点结算并发出 RiderDamageTriggered; 与主伤害的事件顺序: 主伤害包的 PreResolve -> 主 Resolved -> 追加包 PreResolve -> Resolved; 覆盖剑斧觉醒瓶爆, 盾斧红斧附加段, 音波/特殊弹附加爆炸.

**12. AccumulationApi(积蓄值系统; 覆盖 G10, 跨库)**
- 作用: 统一气绝, 减气, 骑乘, 部位破坏积蓄与异常状态积蓄的贡献, 阈值, 衰减与抗性增长.
- AccumulationType 定义(注册): 阈值表或公式, 自然衰减规则, 触发后抗性递增/重置规则, 触发事件与目标状态.
- 攻击侧(本库): DamagePacket 或 RiderDamageRule 携带 AccumulationContribution(类型, 数值计算, 标签); 受击侧(Somatics-Core 第23条): 存 Gauge(当前值, 下一阈值, 抗性层数, 到期时间), 负责阈值, 衰减, 抗性递增与状态触发.
- 事件: AccumulationContributed, ThresholdReached, AccumulationTriggered, ResistanceChanged.

**13. PartDataApi(部位数据与采集; 覆盖 G12, 跨库)**
- 作用: 受击结果携带部位引用与使用方注册的数据, 支持操虫棍精华采集与任意部位条件效果.
- 能力: PartRef(id, 宿主, 部位标签, 附加数据); PartDataProvider 由使用方为怪物部位注册数据; HitResult.getPartData(key) 与采集查询接口.
- 与 Somatics-Core 第18条对应.

#### 五、资源、状态与数值族

**14. WeaponTraitApi(武器静态特性; 覆盖 G8)**
- 作用: 按 Item 注册类型安全的静态参数, 与现有运行期 WeaponResourceProfile 分离.
- WeaponTraitKey<T>: 键 id, 类型, 校验器, 默认值, 序列化方式; 按 Item 绑定; 支持按 ItemStack 上下文查询与 NBT 覆盖(若启用).
- 典型键示例(仅键位类别, 不含具体值): 瓶类型, 炮击类型/等级, 弹药与装填数, 蓄力等级与各等级箭种, 音符集, 猎虫性能, 防御等级等.

**15. StateApi / BuffApi 与 FocusModeApi(状态, 增益与集中模式; 覆盖 G7, G21)**
- StateDefinition: 状态 id, 来源(技能/强化态/旋律/精华/物品), 默认时长, 叠层与刷新规则(刷新/延长/独立/最大层数), tick 间隔, 携带的 Modifier 列表, 能力标签, 移除条件(到期/死亡/脱战/切维度/来源卸下), 同步与持久化范围.
- StateApi: apply, remove, refresh, getStacks, queryActive, tick; 支持目标范围(自己/友方/敌方/区域), 团队光环由 HazardApi 或范围目标策略驱动; 事件 StateApplied, StateStackChanged, StateTicked, StateRemoved.
- FocusModeApi: 不作为独立系统; 集中模式是一种由部分强化态/状态通过能力标签(如 FOCUS_MODE)声明支持的模式. 提供 canUse(player), isActive(player), requestToggle(player), getModeState; 效果(方向修正/瞄准辅助/可用招式变化/资源消耗)由声明该能力的强化态或状态定义描述; 哪些强化态声明该能力与具体参数见 open_issues.md.

**16. ModifierApi(数值修正器; 覆盖 G7)**
- StatKey<T>: 可扩展的数值键(玩家属性, 武器属性, 招式属性, 资源属性, 冷却/蓄力速度等), 不写死具体武器; 防御力/属性耐性/受击减伤等受击侧数值由 Somatics-Core 提供修正接口.
- ModifierDescriptor: 来源 id, 操作(固定值/百分比/最终乘区等, 枚举待定), 数值(可带上下文供应器), 优先级或应用顺序, 唯一来源与叠加规则, 可选持续时间.
- 能力: 按上下文(玩家/武器栈/动作/命中)收集并结算有效值; 统一舍入与顺序; 现有强化态通用数值结构与技能均作为 Modifier 来源; 事件 ModifierCollected/ValueChanged; 服务端权威并同步必要快照.

**17. CooldownApi(冷却与次数充能; 覆盖 G6)**
- CooldownSpec: 键与作用域(玩家/武器/技能/招式/共享组), 最大次数与充能次数, 每段时间 tick 或条件恢复, 触发扣除, 持久化范围.
- 能力: start, tryConsume, getRemainingTicks, getCharges, isReady, reset, addRecovery; 事件 CooldownStarted, CooldownChargeRestored, CooldownReady.
- 边界: 与 Somatics-Core 玩家状态值(翔虫等)及武器资源 Meter 的分工见 open_issues.md; 冷却动作本身不写死具体来源.

**18. 现有 WeaponResource 的扩展(覆盖 G9, 不新增顶层 API)**
- Meter 增加阶段定时衰减/降级, 持续消耗与阈值触发强制退出, 溢出/惩罚规则.
- 资源与招式/强化态/状态联动: 动作条件可引用资源值/等级, 招式数值可通过 ModifierApi 引用当前资源等级, 命中回充与未命中惩罚由 Trigger/Condition/Effect 声明.
- 仍保持现有 3 个 API 类型(WeaponResourceRegistry, WeaponResourceApi 三视图, WeaponResourceEvents)的划分.

#### 六、公共触发模型与数据对象

**19. Trigger/Condition/Effect(声明式触发契约, 与技能系统共用)**
- TriggerEvent: 动作开始/阶段/结束, 蓄力释放, 通道 tick, 输入意图, 投射物命中, 区域触发, 伤害结算前后, 格挡/反击/相杀触发, 资源变化, 冷却就绪, 状态进入/退出, 部位命中, 附属实体命中.
- Condition: 资源比较(值或阶段), 状态存在与层数, 冷却就绪, 武器固有参数, 部位标签/数据, 目标关系与距离, 概率等组合条件(与/或/非).
- Effect: 造成伤害/追加伤害, 贡献积蓄值, 修改资源, 施加/移除状态, 施加/移除修正器, 发射投射物, 生成区域, 召唤附属实体, 触发冷却, 位移等.
- 招式, 强化态, 状态, 技能与物品共用; 执行顺序与优先级见 open_issues.md.

**20. 共用数据对象(建议统一)**
- CombatContext: 玩家/实体, 武器栈, 当前动作, 状态集合, 资源快照, 命中上下文.
- HitContext: 攻击者, 受击者, 命中部位与位置, 距离/夹角, 招式/段 id, 来源武器栈, 命中时状态与资源快照.
- SourceRef: 技能, 强化态, 状态, 装备, 物品, 区域等来源的标识信息.
- 所有 API 的事件参数尽量复用以上对象, 避免每个 API 各自定义重复字段.

#### 七、G 项到通用 API 的映射

- G1 蓄力 -> ChargeApi.
- G2 通用架势与防御 -> 攻击方架势与动作窗口对应 ActionWindowApi/ReactionApi; 格挡/防御体系(普通格挡, 精准防御, 自动格挡等)归本库(2026-12-22 分工裁定); 无敌/霸体/减伤等响应的剩余归属见 Somatics-Core 第26条与 design.md 跨库衔接.
- G3 投射物与弹道 -> ProjectileApi.
- G4 延时与滞留判定体 -> HazardApi.
- G5 持续引导与通道 -> ChannelApi.
- G6 冷却与次数充能 -> CooldownApi.
- G7 数值修正与 Buff/光环 -> StateApi 与 ModifierApi.
- G8 武器静态特性 -> WeaponTraitApi.
- G9 武器资源扩展 -> 现有 WeaponResourceApi 扩展.
- G10 积蓄值系统 -> 攻击侧贡献值输出对应本库; 受击侧累积/阈值/抗性/触发见 Somatics-Core 第23条.
- G11 伤害通道与伤害包 -> 攻击侧 DamageApi 与 DamagePacket 构建输出; 受击侧减伤结算见 Somatics-Core 第22条.
- G12 部位数据与采集 -> 部位数据接口见 Somatics-Core 第18, 28条; 本库负责命中结果使用与采集效果触发.
- G13 输入模型 -> InputApi.
- G14 动作位移/空中/附着 -> MotionApi(含 AttachmentSpec).
- G15 额外命中/追加伤害 -> RiderDamageApi.
- G18 投射器/副武器弹射 -> 吸收为 Loadout + ProjectileApi + ActionWindowApi 的强化射击触发, 不单列.
- G19 相杀扩展 -> ActionWindowApi + ReactionApi 的 OFFSET 预设.
- G20 狩猎笛旋律与区域 -> 现有 Sequence 视图扩展 + HazardApi + StateApi(响玉/回声泡区域).
- G21 集中模式 -> StateApi 能力标签 + FocusModeApi(仅部分强化态可启用).
- 逐武器清单中遗漏的猎虫类附属实体 -> CompanionApi.

## 武器招式资源与强化态修正分析

### 问题的提出

- 先前设计把盾斧的属性瓶放在"选择装填型"资源中，与弩子弹、弓瓶并列，并把瓶种当作可选择装填的选项；同时打算为操虫棍的灯新增第四种武器招式资源形态(布尔标记型)。经纠正，这两点都需要修正。

### 盾斧属性瓶

- 瓶种绑定武器的静态属性，玩家不能选择、切换或装填瓶种；运行期只有"充能—释放指定类型的瓶子"的数值过程，与斩斧能量属于同类设计，应归入数值槽(Meter)，而非选择装填(Loadout)。
- 瓶种差异不由本库认识或建模：使用方在注册时定义多个并行的 Meter，本库只提供 Meter 通用 API。
- 影响：武器招式资源仍保持三类形态(数值槽、选择装填、序列)，不新增第四种形态；W1、W2、W3、W6 中有关瓶种选择或"瓶种->Loadout"的示例与映射需要删去或改写。

### 操虫棍的灯

- 灯的状态只有点亮与未点亮两种；所谓"一段时间后会被消耗"只是带倒计时的点亮，因此可以用独立布尔标记表示(每种颜色一个独立标记)。再次点亮的倒计时由定义配置，是否到期熄灭由使用方配置，具体增益由使用方自行施加。
- 进一步分析认为：点灯本身也是一种强化态，与盾斧的红盾、红剑、红斧以及太刀的气刃层数类似。资源(Meter 等)保存状态量，强化态承载状态语义与修正；气刃槽是数值槽资源，气刃层数则是等级型强化态。
- 关于"灯、红盾/红剑/红斧与变形模式是否可以共用同一个 API"的评估：
  - 形式共性：都挂在玩家与当前武器 ItemStack 上，服务端权威，需要同步与持久化，都会影响后续招式表现。
  - 实质差异：
    - 模式(盾斧/斩斧变形)：互斥二选一，切换招式占用动作与连携态，需要通过资源条件校验，条件不足时不切换且不消耗资源，切换后替换招式派生表；
    - 强化态：可叠加共存，核心是通用数值结构对动作值、属性补正、异常补正、会心、斩味消耗、硬直倍率等修正并改变招式；
    - 灯：可任意叠加的独立布尔标记加倒计时，增益由使用方施加，不直接改派生表或数值结构。
  - 结论：不建议把三者统一为同一个对外语义 API。模式保持独立(动作占用、互斥与派生表切换不能由标记模型表达)。灯与红盾、红剑、红斧同属强化态。
  - 曾提出的备选方案是"对外分开、底层复用计时内核"；在确认"点灯也是一种强化态"后，撤回灯作为资源形态的定位，改由强化态统一承载：强化态注册分为等级型与布尔型两种类型，具体强化态全部由使用方注册，本库只提供 API。

### 强化态模型结论

- 两种可注册的强化态类型：
  - 等级型：以等级/层数表示(如太刀气刃层数)，使用通用数值结构修正各通道数值；
  - 布尔型：由独立布尔标记组成(如操虫棍红/白/橙三色灯)，可携带倒计时；再次点亮的倒计时由定义配置，是否到期熄灭由使用方配置；具体增益与组合增益由使用方施加。
- 本库不注册任何具体强化态：灯的强化态由使用方注册，盾斧的红盾、红剑、红斧也由注册盾斧武器的使用方注册。
- 强化态的进入与退出由使用方调用本库 API；进入条件的表达范围允许扩展。
- 影响：design.md 的强化态术语条、数据与注册 API、武器招式资源与事件/扩展点条文相应修改，并新增"强化态 API"小节；open_issues.md 新增"强化态 API 细化"待定条目。

### 文档分工口径

- 已裁定条目从 open_issues.md 移出，不标注裁定日期。
- 所有分析内容(原因、比较、备选方案与评估过程)写入 analysis.md。
- design.md 只写会提供哪些 API 的定稿内容。

### W 系列迁移与持久化裁定

- W1-W4 迁移至 design.md: 在 design.md 的武器招式资源 API 中以 API 能力清单呈现(通用注册与同一资源 id 按需提供多视图; Meter 的数值类型/上下限/阶段阈值及阶段变化与衰减规则来源; Loadout 的选项定义/类别校验/物品或 NBT 映射/可用选项集合/初始选项与数量容量/招式衔接; Sequence 的音符与旋律定义/匹配窗口/队列上限/多旋律并存/刷新结束/团队效果注册/重奏安可与延长/响玉回声泡/相杀旋律/奏击), 不写具体设计原型(类名, 方法签名, 字段结构等留待实现阶段).
- W5: 武器招式资源的保存选择更节省资源的方案: 运行期状态以玩家为作用域保存, 不写入物品 NBT, 重点避免物品 NBT 数据溢出。理由: 按玩家保存只需一份数据, 不随武器 ItemStack 的拷贝或流转复制状态, 也避免物品 NBT 因附加运行期字段而膨胀。该内容写入 design.md 的武器招式资源条文。
- W5 后续裁定: 切武器, 切槽, 死亡与重进不保留强化态与资源; 该裁定已并入 design.md(武器招式资源条文与强化态 API 状态条文), W5 已从 open_issues.md 全部移出, 原先未明的同步字段与同 tick 结算顺序等实现细节不再作为待裁定项保留。
- 强化态生命周期: 强化态不随物品保留; 玩家取下武器后强化态清除, 重新装备该武器需要重新积攒强化态; 切武器, 切槽, 死亡与重进同样不保留强化态。已写入 design.md 的强化态 API 状态条文。

### 伤害计算与招式数据裁定分析

- 攻击侧以怪物猎人: 崛起为基准: design.md 的攻击侧伤害计算与招式数据章节开头写明基准, 斩味补正数值的基准标注由世界/冰原系改为崛起。
- 武器倍率由使用方提供: 与 design.md 原有条文「武器倍率由使用方按武器种类提供」一致, 不属于本库内置内容。
- 属性种类: 本库不提供具体属性种类, 做成可扩展注册; design.md 原先的内建五属性表述改为由使用方扩展注册。
- 伤害包标识: 属性伤害与物理伤害没有太大的本质区别, 共用类似路径进行结算, 因此不做额外标识。
- 上限: 属性值与攻击力上限暂不添加, 如实际需要由使用方自行添加。
- 刃中补正与站位补正: 刃中补正收益过小且很少被考虑, 予以删除; 站位补正没有太大的存在必要, 且增加相对位置的计算量影响性能, 也一并删除。design.md 与分工说明去除两项补正相关条文, 本文件原有相关表述同步去除。
- 性能取向: 尽可能减少对碰撞箱的大体积遍历, 尤其是世界中大量存在, 各不相同的方块碰撞箱; 站位补正的删除理由之一即避免额外的相对位置计算。
- 动作打断: 本库动作是否被打断单独提供 API, 由使用方将其与 Somatics-Core 功能关联; 因为后续会以这两个库为依赖搭建注册武器与怪物的 mod。
- 仍未裁定并保留在 open_issues.md 的条目: 攻击侧各通道内部的取整规则, 伤害包通道字段, 招式数据模型的字段范围, 数据以代码注册还是数据包提供, 条件分支如何表达, 弹刀回执字段, 冲击源字段格式, 攻击侧事件接口清单与优先级, 受击侧事件回执接口。

### 范围伤害、玩家状态值与特殊判定裁定分析

- 范围伤害: 采用弱点优先还是距离优先由使用方决定, 本库只提供弱点优先与距离优先两种逻辑的 API; design.md 的范围伤害部位判定, 跨库衔接与扩展点条文去掉了按伤害类型绑定策略与自定义策略的旧表述; open_issues.md 的 S2-R 剩余待定收窄为「距离优先的基准点」与「肉质或距离并列时的取舍规则」。后续裁定补齐这两项并已移出（见文末续条）。
- 范围伤害部位判定细节(续): 距离优先的基准点为发起 AOE 伤害的中心点; 当距离或肉质并列时, 先判定头部优先, 若没有头部, 则在距离并列中进行一次肉质优先, 在肉质并列中进行一次距离优先. design.md 的运行时服务 API 与跨库衔接条文已补充; S2-R 因此全部裁定并移出 open_issues.md。
- 玩家状态值: 初始值, 上限, 消耗, 恢复等由使用方决定; design.md 的耐力, 运行时服务玩家状态值与跨库衔接条文补充此点; open_issues.md 的 S6-R 剩余待定收窄为「变更事件, 同步与持久化」。
- 特殊判定: 见切, GP 等具体特殊判定不再由库注册; 本库提供通用 API 供使用方自行选取具体效果; 判定仅在使用端激活时开始; 判定成功时抛出事件。design.md 的「特殊判定」章节删除四个库内命名判定(见切/GP/精确闪避/相杀)的条文, 改为通用 API 描述; 运行时服务 API, 事件与扩展点 API 同步修改; open_issues.md 的 S7-R 与 ActionWindowApi/ReactionApi 条目改写, 只保留效果执行方与受击响应窗口边界, 多窗口优先级/冲突规则等未决部分; 3.1 事件驱动特殊判定 候选方案中的具体命名示例同步改为通用称呼并注明仅在使用端激活后开始判定。
- S6-R 原先将玩家状态值的变更事件、同步与持久化归给 MotionValue。后续跨库核对已修订该项，三者统一归 Somatics-Core，详见文末「弱点特效与玩家状态值的跨库核对」。
- 武器 API 命名: 暂时使用 analysis.md「武器机制扩展 API 草案」中的建议命名; design.md「API 草案」已注明暂用建议命名; open_issues.md「武器机制扩展 API 待定」首条去掉 API 命名, 保留签名, 包归属, 最终类/接口数量与是否接受草案合并的待定。
- 特殊判定判定逻辑: 常规特殊判定在激活的判定时间内玩家本体受击即可判定; GP 类判定为有角度限制的防御判定, 从 GP 角度以外方向来的攻击判定不成功; 直接封装 Minecraft 原版盾牌的防御判定与防御成功事件调用. design.md 的特殊判定通用 API 与运行时服务 API 条文已补充; S7-R 因此全部裁定, 已从 open_issues.md 移出并清理其对 design.md 定界标准、跨库职责接口与 Dragon-Motion 复用对照的引用; open_issues.md 的 ActionWindowApi/ReactionApi 条目仍保留其与统一窗口模型关系及多窗口优先级/冲突规则的未决事项。

### 攻击侧浮点运算、冲击源与 Somatics-Core 依赖裁定分析

- 前置依赖: build.gradle 配置 implementation files('libs/somatics_core-1.0.0.jar'); 该 jar 为 Forge 1.20.1 的 Somatics-Core 1.0.0 成品 mod, 类名为 official mappings, 包路径 top.matcha.somatics.*; 已阅读 API 使用指南并用 javap 核对 DamagePacket, DamageChannelEntry, DamageChannelRegistry, ImpactSpec, DamageFlag, ChannelReceipt 等签名.
- 攻击侧取整规则: 确认采用浮点运算; 物理, 属性通道及各中间修正均保持浮点, 不做逐步取整; 传入 Somatics-Core DamagePacket 的通道原始伤害为 float; 受击结算的合计最终伤害(float)与分通道最终整数(int)由 Somatics-Core 计算并回执. design.md 基础伤害与通道补充取整条文; open_issues.md 移除攻击侧取整规则, 仅保留伤害包通道字段.
- 冲击源字段格式: 维持推荐方案的五级冲击硬直参数表(每级整数 tick 硬直时长与位移量)作为攻击侧配置与求解结构; 读取 Somatics-Core API 指南后按真实契约适配: DamagePacket.impact 为单级的 ImpactSpec(ImpactLevel level, int staggerTicks, Vec3 knockback[, ResourceLocation kind]), 五级中打断/后仰/坐倒/击倒/击飞分别对应 INTERRUPT/STAGGER/SIT_DOWN/KNOCKDOWN/LAUNCH; 命中时按本次冲击等级从五级表取出硬直时长(整数 tick)与位移量并冻结为 ImpactSpec 传入 DamagePacket, 受击方霸体比较与硬直执行由 Somatics-Core 承载. design.md 冲击源参数条文已更新; open_issues.md 移除冲击源字段格式条目.
- 伤害包通道字段: 直接采用 Somatics-Core 的 `DamagePacket` 与 `DamageChannelEntry`, 不另建第二套通道结构与属性种类注册表. 通道条目五字段: `channelId` (DamageChannelRegistry 注册 id, 同包内至少一项且唯一), `rawDamage` (float, 攻击侧原始伤害, 有限非负), `damageTypeTag` (肉质查表标签), `elementId` (可空, 物理必须为 null, 仅元素通道使用), `flags` (DamageFlag 集合: IGNORE_HITZONE, IGNORE_DEFENSE, IGNORE_RESISTANCE, IGNORE_SHIELD, FIXED, PERCENT_MAX_HEALTH). 固定伤害使用 FIXED 标志, 按最大生命百分比伤害使用 PERCENT_MAX_HEALTH 标志, 二者互斥; 物理与元素通道共用统一通道条目; 属性种类与自定义通道由使用方通过 DamageChannelRegistry 扩展注册, MotionValue 只在攻击侧计算后填充 Somatics-Core 既有字段. design.md 的基础伤害与通道, 属性与异常, 伤害交接条文已更新; open_issues.md 已移出伤害包通道字段条目.

### 招式数据模型、注册方式与条件分支原型沿用裁定分析（已被后续裁定推翻，仅作对照）

> 说明: 本节曾按原型方案写入裁定; 用户后续裁定原型方案不好用, 三项改回推荐方案执行. 最终裁定见文末「招式数据三项最终裁定（推荐方案）」与「攻击侧事件、受击回执与特殊判定性能裁定分析」.

- 参照原型: D:\github_repos\Dragon-Motion, commit 7bde177. 核对了 addition/hunter 下的 ActionDefinition, ActionDefinitionBranch, ActionDefinitionTurnWindow, ActionEvent(Move/Turn/Strike/Sweep/Cue), ComboTable, WeaponModule, WeaponBehavior, ContentModules 与各武器注册类.
- 招式数据模型: 原型 ActionDefinition 是不可变动作定义, 字段为 id, durationTicks(20Hz逻辑tick, 可为小数), priority(0..100), costs(Map<ContentId,Double>), controls(Set<ControlChannel>), events(List<ActionEvent>: Move/Turn/Strike/Sweep/Cue), branches(List<ActionDefinitionBranch>: command,targetAction,fromTick,untilTick,bufferTicks), sustainedInput(Optional<ContentId>), turnWindows, completionTargets, reactionTargets; 同刻事件顺序为转向, 位移, 命中判定, 音画提示; 构造时校验目标引用与事件/成本/分支等预算. 另有 ComboTable(starters, recoveryTicks, idleReactions) 与 WeaponModule(id, actions, combos, Supplier<WeaponBehavior>) 及 WeaponBehavior 生命周期钩子. 原型有实现, 因此按原型方案采用其动作骨架, 而不是泛化的扁平或纯数据模型; MotionValue 的攻击数值字段作为 Strike/Sweep 的攻击载荷扩展保留, 武器专属数据由使用方提供.
- 注册方式: 原型武器, 招式与模块均为代码注册 (ContentModules 静态列表, 武器 Registration 类, HunterEngine.registerWeapon 等), ActionDefinition/ComboTable/WeaponModule 在 Java 中构造; 个别武器通过 getResourceAsStream 读取内嵌 assets JSON (如 greatsword_combat.json, action_motion.json, piercing_bind_shell.json) 仅作为武器内部适配数据; 未发现通用数据包招式注册或动作重载加载器 (只有客户端动画/资源的重载监听). 因此采用原型方案: 招式, 连段, 武器模块以代码注册为主, 不提供通用数据包招式注册格式.
- 条件分支: 原型未提供通用声明式条件树或数据包表达式; ActionDefinitionBranch 仅声明候选分支的命令, 目标, 起止时间与预输入缓冲; WeaponBehavior.branches(actor,currentAction) 按只读 ActorSnapshot 从当前动作已声明的分支中筛选当前可用子集, 且不能临时新增窗口或目标; prepareAction 返回空表示不满足状态条件, acceptsState/continuation/afterHit 等钩子按快照判定; GreatswordGraph.conditionMatches 读取的是原作提取的内嵌 JSON 条件(CmdType 等), 属大剑专属适配代码, 不是库级条件契约. 因此采用原型方案: 条件分支由代码钩子(propose, branches, prepareAction, acceptsState 等)与声明式候选分支窗口共同表达, 由核心校验后提交, 不提供声明式条件树.
- 已将三项裁定写入 design.md 的招式数据, 数据与注册 API, 派生模式与强化态条文; open_issues.md 移出招式数据模型字段范围, 注册方式与条件分支条目.

### 招式数据三项最终裁定（推荐方案）

- 用户裁定: 第二轮沿用 Dragon-Motion 原型的方案不好用, 改按推荐方案执行. 之前原型沿用分析仅作对照保留, 最终以本节为准.
- 招式数据模型字段范围: 采用推荐方案 B 分层组合模型. 公共基础层含招式 id, 所属攻击者(玩家武器或怪物), 类型, 模式与强化态需求, 资源消耗与冷却等; 动作层含动作时长, 判定窗口与动作窗口, 输入/蓄力/持续通道, 派生/取消/连携规则, 转向与位移等动作事件; 判定段列表每段含判定体积与形状, 判定窗口, 命中组与去重标签, 伤害参数(动作值, 属性补正, 异常补正, 伤害类型标签与伤害通道, 斩味/会心等适用修正, 卡肉时间, 心眼, 冲击等级与冲击源参数, 段数等); 效果引用层在命中/触发点引用代码注册的 Trigger/Condition/Effect 处理器 id; 扩展层由使用方以武器专属载荷承载(如太刀气刃槽增加, 盾斧瓶积蓄), 核心只存取不解析. 受击结算, 肉质与硬直执行不进招式数据; 动画/音效/粒子仅存引用 id.
- 代码注册还是数据包提供: 采用推荐方案 C 双轨统一模型. 纯数据(基础字段, 动作层, 判定段, 数值, 条件变体等)可由代码注册或数据包 JSON 提供; 行为逻辑(判定算法, 修正器, 命中/效果处理器, 自定义条件求值器等)必须代码注册并以 id 引用; 两种来源进入同一注册表, 经同一校验/解析/重载得到同一不可变定义模型; 数据包只引用代码已注册的处理器 id, 不执行脚本; 数据包重载重建招式定义并保持 id, 校验失败条目报错并跳过.
- 条件分支表达: 采用推荐方案 B 声明式条件树加有序变体. 招式提供基础值, 每个变体由条件组与该变体覆盖的参数集合组成; 按列表顺序首个条件成立者生效, 无匹配使用基础值. 叶节点覆盖资源比较, 强化态与等级, 蓄力等级, 模式, 冷却, 概率等; 组合节点支持与/或/非; 条件契约与 Trigger/Condition/Effect 共用同一套 Condition 模型; 条件作用于招式内部数值, 资源消耗/冷却与派生选择等, 服务端求值; 数据包只序列化条件树, 自定义条件节点仅通过代码注册的扩展节点接入; 受击效果由 Trigger/Condition/Effect 处理, 不写入条件树.

### 攻击侧事件、受击回执与特殊判定性能裁定分析

- 攻击侧事件接口与优先级: 采纳推荐方案 A, 先按现有清单设计, 非必要不新增事件; 固定阶段顺序为动作生命周期事件 -> 命中前 -> 特殊判定成功/失败 -> 攻击侧伤害计算前 -> 修正器链 -> 攻击侧伤害计算后 -> 命中后(取得受击回执后); 阶段间顺序不可调整, 阶段内按整数 priority 降序, 同优先级按注册顺序, 取消后不再进入后续阶段; 攻击侧事件仅服务端触发. design.md 的补正与事件及事件与扩展点 API 已更新.
- 受击侧回执: 采纳推荐方案 A, 直接复用 Somatics-Core 既有 HitReceipt 与受击侧事件, 不另建回执结构; 本库命中后事件仅包装原攻击上下文(原始 DamagePacket, 招式/hit/group 标识, 目标, 攻击者等)与原始 HitReceipt; finalDamage, 分通道结果, 命中部位, deflected 与有效肉质快照以 HitReceipt 为准, 本库不二次取整, 不要求受击侧新增专用事件. design.md 的伤害交接与事件与扩展点 API 已补充受击回执条文.

### Curios 接入、狩猎模式输入与装饰品等级裁定分析

- 用户裁定: 上一轮推荐整体执行并作补充修正; 槽位等级匹配置于怪物猎人式规则, 快速使用按当前方案写入. 本项目添加的武器无耐久值; 所有招数仅在覆盖原版操作的狩猎模式下启用, 因此不把与前提无关的细节写死.
- Curios 源码核对: 本地 5.14.1+1.20.1 中 addTransientSlotModifiers/removeSlotModifiers 在槽位修饰器 map 上更新并在 Curios 自身 tick 末尾通过 getUpdatingInventories 发送 SPacketSyncModifiers; 临时修饰不序列化, 反序列化后消失, 必须由本库重算重施. 缩容路径 CurioStacksHandler.loseStacks 移除末尾槽位, 直接调用饰品 onUnequip 并将被移除物品排入 invalidStacks 由 handleInvalidStacks 返还玩家/掉落, 不经过 CurioUnequipEvent 的 canUnEquip 检查. Curios 不提供技能定义/触发器/效果引擎; 装饰品技能仍需本库技能系统承接.
- Curios 数据与武器槽: 本库为强制前置(5.14.1+1.20.1 开发锁; 构建配置由用户执行), 自带武器槽 motion_value:hunting_weapon 与装饰品四等级槽位数据, 不内置通用饰品槽位. 武器槽 size=1 仅接受本库注册武器 Item, 不强制 ICurioItem/registerCurio; 武器在 Curios 槽内也可由本库按玩家重算提供装饰品槽位, 无需降级为独立物品栏槽位. 原型 Dragon-Motion 无 Curios 引用, 其 HuntingMode 依赖手持物品与持久化数据, 不复用; H9 移除.
- 狩猎模式: 取消独立战斗状态与脱战计时, 狩猎模式即唯一战斗状态; 默认按键 B(可配置, 按一次切换), 不因伤害自动进退, 死亡/重生/切维度/重连后保持未激活. 武器槽 ItemStack 为唯一武器, 主手/副手/快捷栏不代替; 同一武器内模式与强化态切换允许; 激活期间禁止武器槽换装, 强制移除由服务端检测并退出; 退出时取消动作/蓄力/引导/窗口/位移等瞬态状态, 手动退出且武器仍在槽内时保留资源与强化态.
- 输入覆盖: 狩猎模式不仅覆盖战斗操作, 也接管移动逻辑, 以怪物猎人系列为基准; W/A/S/D 为方向输入, 速度/加减速/转向约束/招式移动限制/根运动由武器与招式数据决定; 原版跳跃, 潜行, 疾跑不生效. 空格键改为闪避/翻滚输入, 翻滚方向/位移/后摇属于动作数据, 无敌帧仍由 Somatics-Core 承载; Shift/Ctrl 默认不作原版潜行/疾跑, 是否用作修饰键由模式或招式定义决定. 键盘 1-9 不再切换快捷栏选中槽位, 改为快速使用对应快捷栏格道具且不改变选中槽位; 仅限可直接使用的消耗品, 食物, 药剂与投掷物; 武器/盾牌/工具/可放置方块不触发; 空槽, 不可用或数量不足不触发; 鼠标滚轮在狩猎模式下也不切换快捷栏选中槽位; 使用由服务端校验和执行.
- 装饰品槽位: 撤销上一轮按护甲来源拆五类的设计. 槽位由当前武器与四件护甲各自提供数个, 不按护甲类型分别. 每个槽位及装饰品均分 1-4 级, N 级槽位只接受等级不高于 N 的装饰品; Curios 侧按槽位等级设 motion_value:decoration_1 至 decoration_4 四类, 各类型数量为当前装备提供的该等级槽位总数; 这是等级匹配的承载方式, 不是按护甲类型拆分. 槽位数量由使用方 EquipmentDecorationProvider 按玩家/ItemStack/装备返回各等级数量, 本库汇总当前五件装备贡献; 使用每等级一个固定 ADDITION 的 transient 修饰器(UUID 按本库与等级确定)手动施加并重算, 不依赖 Curios SlotAttribute 自动读取; 禁止 clearSlotModifiers 误删其他模组修饰.
- 缩容/重算: 更换或卸下任一装备只调整对应等级总数, 由 Curios 自动移除该等级末尾槽位并返还原玩家, 背包满时按原版规则掉落附近; 不提前手动搬移, 不按装备来源维护归属, 不允许饰品阻止装备卸下. 技能清理以槽位实际内容对账为准, 不假设 CurioChangeEvent/CurioUnequipEvent 被同步触发. 重算时机为登录, 重生, 切维度, Curios 重置, 数据包重载, 护甲装备变化, 武器槽 Curios 变化与使用方显式刷新; 重算幂等重施绝对数量; 临时修饰不持久化, 每次生命周期重新施加; 槽位数量由 Curios 自动同步, 狩猎模式状态由本库同步, 退出登录清理缓存.
- 落盘结果: design.md 重写「狩猎模式与 Curios 集成」并更新 API/实现要点的 ActionRuntimeApi, HuntingModeApi, 武器槽查询, DecorationSlotApi, EquipmentDecorationProvider; analysis 追加本节; open_issues.md 移出 C1, C2, C3, C7, C12, C13 与 H1-H9, 未决由 23 条降至 8 条(C4, C5, C6, C8-C11, H10), 只剩技能系统与装饰品技能衔接.

### 技能系统最终裁定分析

- 用户裁定: 整体确认上一轮技能系统方案, 即装备技能只做被动与条件触发, 不做独立按键施放系统; 新增 SkillRegistry/SkillApi; 装备提供技能点并累加换算等级; 装备来源、触发器、效果、数值强化、运行时状态与装饰品衔接全部按推荐执行.
- 原型对照与定位: 核对 Dragon-Motion 的 SkillRegistry 只是写死约八十项技能名称与等级上限的 Map, 不含技能定义、触发、条件、效果或运行时框架; 因此不沿用其技能表, 也不为原型的主动切换技能另建输入系统. 本库技能面向装备与装饰品携带的被动/条件触发能力, 按输入释放的主动能力继续由招式与动作系统承载; 全部装备技能仅在狩猎模式激活时生效.
- 定义与注册(C4): SkillRegistry 注册不可变 SkillDefinition, 每级点数阈值与效果定义, 以及按 Item 注册的 EquipmentSkillProvider; SkillApi 提供服务端点数/有效等级/冷却/层数/持续时间/快照查询与刷新. 装备来源给的是技能点而非直接最终等级, 多来源累加后按阈值换算整数等级; 静态定义/阈值/数值/条件树/内置效果引用支持代码与数据包双轨, 行为逻辑仍代码注册 id; 物品 NBT/组件只保留随机词条或强化等级等紧凑来源数据, Provider 解析为技能点, 不在物品上复制定义或保存运行时状态, 避免 NBT 膨胀与副本不一致.
- 装备来源与装饰品(H10, C6): 默认来源为 motion_value:hunting_weapon, 四件护甲, decoration_1..4 与其他 Curios 槽; 主手与副手默认不计, 避免狩猎模式下工具/消耗品成为常驻技能源, 使用方可显式接入附加来源. 防具/武器/装饰品/其他 Curios 饰品统一由 EquipmentSkillProvider 按玩家, ItemStack 与来源解析; 支持随机词条, 强化等级等实例差异. 装饰品的物品等级 1-4 只决定能进哪级 Curios 槽, 技能强度由装饰品自身定义的技能点决定; 同技能多来源累加. Curios 缩容直接调用 onUnequip 并绕过 CurioUnequipEvent 的 canUnequip, 所以技能清理不依赖该事件, 以实际槽位物品重算为准; 来源卸下/替换/缩容后仅移除失去的那部分点数与效果.
- 触发与效果(C5, C10): 沿用唯一一套 Trigger/Condition/Effect 注册表与执行器, 不再另建技能引擎或独立 Forge 事件集. 触发点覆盖动作/翻滚等动作事件, 命中前/后, 会心, 弱点, 特殊判定, 武器资源与强化态/模式/技能等级变化, Somatics-Core 实体状态与玩家状态值变化及受击; 不开放通用每 tick 全量遍历, 周期效果走定时器或具名触发点. 同触发按 priority 降序, 同优先级注册顺序; 后置只读阶段不得改写已结算数据; 新攻击/新触发的效果带递归保护. Effect 可扩展, 内置追加伤害/修正器增减/SC 玩家状态值/SC 实体状态/回复/资源/开放反应窗口等; 目标选择器提供自身/触发者/触发目标/半径范围, 敌我筛选由使用方谓词决定, 因而可覆盖自身, 队友/附近玩家与怪物; 全部服务端执行.
- 数值强化(C8, C9): 沿用 ModifierApi 与强化态同一套通用数值结构, 不引入技能专用修正器. 原版 Attribute 用 AttributeModifier, 每个技能固定 UUID, 等级变化时先移除旧修饰器再按新等级施加, 失效即移除, 避免重载叠加. 核对 SC PlayerStateValueApi: 已提供 addMaxModifier/removeMaxModifier(ModifierOperation, value, priority, durationTicks), 所以玩家状态值上限直接委托 SC 临时上限修正器; MV 发起的消耗/恢复在本库调用 SC 前按数值修正后的请求值计算, 不直接写 SC 内部状态. 武器可修正攻击力面板, 武器倍率, 动作值, 属性/异常补正, 会心/超会心, 斩味消耗, 硬直倍率, 特殊判定窗口, 蓄力/冷却等已定义键; 动作开始时快照动作参数/窗口/消耗, 每次命中伤害计算开始时取最新修正快照并在本次命中内稳定; 叠加阶段/取整/优先级沿用既有规则.
- 运行时与生命周期(C11): 运行时状态以玩家 UUID + 技能 id 存服务端内存, 不写物品 NBT; 含冷却, 内置冷却, 层数, 持续时间与临时效果启用态; 有效点数, 等级与被动修正为派生结果. 手动退出狩猎模式撤销全部修正与临时效果, 清空层数/持续时间, 冷却保留并继续按服务端 tick 倒计时, 防止 B 键反复切换重置冷却; 重进按当前装备重算并重施. 技能等级归零或来源失效清除该技能全部运行时状态; 死亡/重生/切维度/退出登录清全部技能运行时状态; 数据包重载重建定义后对在线玩家重算, 保留 id 未变且仍有效技能的冷却/层数, 清除失效技能. 服务端权威, 客户端仅收只读快照(id/点数/有效等级/冷却/层数/剩余时间), 状态变化或粗粒度周期同步; 库只提供数据与查询, 不内置 HUD 外观.
- 架构取舍: 不将 CooldownApi/StateApi/BuffApi 单列为顶层 API——战斗状态由 SC 状态系统承载, 数值增益由 ModifierApi 承载, 冷却属于技能/动作运行时内部状态; 不要求每个装备物品实现技能接口或把定义写入 NBT; 不新增第二套主动技能输入/事件执行栈, 避免与招式, 反应和 SC 状态系统重叠. design.md 新增「技能系统 API」并更新入口收敛, Effect 内置类型与共用规则; analysis 追加本节; open_issues.md 移出 C4, C5, C6, C8-C11 与 H10, 该轮结束时未决为 0 条(保留原有一条 [x] 弹刀裁定记录; 本次新增 CameraAPI 后曾为 4 条待确认, 已于 2026-12-30 全部按推荐方案裁定, 见 open_issues.md).

## 校验分析与 CameraAPI 设计（2026-12-30 定稿）

> 校验基准: MotionValue HEAD 4f5942b 及其文档, Dragon-Motion HEAD 7bde177, Somatics-Core 本地源码与 libs/somatics_core-1.0.0.jar. 按 AGENTS.md 约定本次未执行 Gradle 构建, 全部为静态校验(javap, git 与源码阅读).

### 现有文档与契约校验

- 通过项:
  - design.md「攻击段与格挡后目标去重」列出的 AttackSegmentRuntime/AttackSegmentHandle 接口与源码一致: beginNextSegment, endSegment, isActive, isTargetBlocked, isTargetResolved, markTargetBlocked, markTargetResolved, getBlockedTargets, getResolvedTargets, getSegmentToken, getActiveSegment 与上下文 getter 均存在; 过期句柄查询返回 false/空集合, 写操作抛 IllegalStateException, 与文档一致.
  - 以 javap 核对 libs/somatics_core-1.0.0.jar: DamageChannelEntry(channelId, rawDamage float, damageTypeTag, elementId, flags), DamageFlag 六项(IGNORE_HITZONE, IGNORE_DEFENSE, IGNORE_RESISTANCE, IGNORE_SHIELD, FIXED, PERCENT_MAX_HEALTH), ResolutionStage 含 DEFLECTION, ResolutionContext 提供 markDeflected()/isDeflected(), ChannelReceipt 提供 hitzonePercent() int 与 finalDamage() int, DamagePacket.deflection() 与 HitReceipt.deflected() 均存在; 与 design.md 的伤害包, 弹刀与命中反馈条文一致.
  - 分工与依赖方向在 MV/SC 两侧文档一致: SC 不实现 DeflectionRuleRegistry/DeflectionRule/攻击侧 staggerResult, 弹刀攻击方硬直归 MV; SC 只通过 HitReceipt 提供最终伤害/分通道/肉质快照, 不判定暴击与弱点.
- 发现并修正:
  - design.md「基础伤害与通道」原写「受击结算的最终整数伤害与分通道最终整数由 Somatics-Core 计算并回执」; 实测 HitReceipt.finalDamage() 返回 float, 仅 ChannelReceipt.finalDamage() 返回 int. 已改为「合计最终伤害(float)与分通道最终整数(int)」; 本文件同一句已同步更正.
  - docs/实现交接状态.md 的仓库现状已过时: 原文记录 libs/somatics_core-1.0.0.jar 未跟踪且工作区有未提交改动; 实际 git status 干净, jar 已由 4f5942b 纳入版本库(533912 字节). 已刷新该节.
  - docs/项目结构.md 原缺失(AGENTS.md 要求维护), docs/记忆体.md 缺失(实现交接状态已说明). 本次补建 docs/项目结构.md; 记忆体.md 仍为空位待建.
  - 本文件多处历史分析(如「伤害计算与招式数据裁定分析」中的「仍未裁定并保留在 open_issues.md 的条目」及各处「open_issues.md 移出...」)是当时过程的快照, 其中列出的待定项现已全部裁定并移出; 这些段落只作历史对照, 当前以 design.md 与 open_issues.md 为准.
  - design.md 原文未设任何相机/镜头 API 顶层入口, 仅在本文件 G21(集中模式)与 MotionSpec 草案中顺带提到视角/瞄准/锁定; 与原型 Dragon-Motion 中成熟的相机实现相比是明确缺口, 本次新增 CameraAPI.
  - design.md 原「模型, 动画与渲染由使用方负责」「本库只提供数据, 判定与事件 API」「客户端只发送输入意图并读取只读快照」三处表述与新增的客户端镜头机制需要协调; 已分别补充相机 API 为例外并保留「只改渲染相机, 不写回权威状态」边界.

### Dragon-Motion 相机原型核对(HEAD 7bde177)

- 核心库: lib 下有 CameraFraming(pivot/boom/fov/yaw/pitch/roll/damping/clearance/recover 的静态适配函数)与 CameraFramingFovTarget(target, weight).
- hunter 客户端: client/control 下的 WeaponCamera(合成入口, 震动实例, 命中冲击 dolly/FOV 与接触取消, 源数据求值与事件订阅), WeaponCameraSource(JSON 轨道解析, 别名/片段/曲线焦点/角度限制/FOV 目标), NativeCameraTracks(关键帧字段与缓动), WeaponCameraSample(pivot, boom, fov, roll, spring, yaw, pitch), WeaponCameraKey/Frame/Segment/Track/AngleLimit/CurveFocus/VibrationInstance; ActionCameraFollow(第三人称后视枢轴跟随, 遮挡恢复, 受击反应镜头); CommonCamera(公共来源镜头轨); 各武器相机(BowAimCamera 肩移与推近, DualBladesCamera, SwitchAxeCamera, ChargeAxeClientCameraSource, LongswordCameraPhases 的相位/落地/翻滚镜头选择与 FOV 帧), 以及 CameraMixin(枢轴/镜头臂接管), HurtCameraMixin(狩猎模式取消原版受击镜头旋转).
- 数据: 各武器 rig 下的相机 JSON(common_camera.json, 各武器 native_action_camera/dualblades_camera/switchaxe_camera, huntmobs 的 ender_dragon/camera.json); 震动来自 CombatFeelParams 的玩家/怪物震动预设索引.
- huntmobs: RideCamera 与 CameraMixin 直接接管 Camera 做坐骑/演出镜头.
- 可复用机制提炼: 关键帧轨道与触发段/条件, 多来源合成(轨道+命中冲击+震动), 时间适配(轨道随动作逻辑时间, 震动按真实时间不被卡肉冻结), 枢轴/镜头臂遮挡(遮挡立即收近, 仅平滑恢复), 目标 FOV 权重混合, 角度限制与焦点曲线, 阻尼/spring.
- 不应照搬的部分: 武器专属镜头系数与手调常量(如 yaw/pitch 0.65, roll 0.60, pivot 0.55 与 0.32 FOV 适配, 0.085 恢复时间常数, 0.25/0.035 震动封顶, 命中 dolly 25ms/115ms 包络等)属于内容/调参, 由使用方定义提供; 震动索引 0..11/0..5 表与具体武器 JSON 属内容, 不内置; 多处静态可变状态(全局 ACTIVE_VIBRATIONS, impactClock 等)与对 Minecraft 客户端的直接依赖是原型实现细节, 新 API 以「定义注册 -> 运行时实例/句柄 -> 客户端只读上下文 -> 镜头样本」解耦.
- 范围取舍: 原型的腾挪/攀爬公共镜头, 坐骑镜头, 狩猎模式取消原版受击镜头旋转等属于 hunter/huntmobs 的具体玩法表现; MV 的 CameraAPI 只提供通用机制, 2026-12-30 已裁定不纳入这些专用镜头.

### CameraAPI 设计依据

- 为什么归 MV: 动作/招式/命中/武器表现是 MV 的职责边界; 原型中相机轨道高度绑定武器动作帧(帧号/片段/别名)与命中/受击事件; SC 不管表现且原型 SC 无任何 camera 引用; 因此相机机制归 MV 且不依赖 SC.
- 为什么纯客户端: 相机不改变命中/伤害/资源/位置权威, 服务端模拟相机只会增加每帧网络包与插值延迟; 动作是否进行, 命中是否发生已由服务端同步/回执决定, 客户端据同步状态在本地按 partialTick 采样即可; 服务端仅对「无本地权威状态的语义事件」(如范围震动/怪物吼叫)发送 id+强度+来源位置的提示.
- 为什么注册机制双轨: 沿用招式/技能/强化态同一口径: 镜头轨道与震动预设本质是纯数据(可由代码或数据包 JSON 提供), 修正器/自定义曲线/自定义条件求值是行为逻辑(只能代码注册 id); 统一进 CameraRegistry, 经同一校验/重载得到不可变定义.
- 为什么镜头条件不复用服务端 Condition: Condition 的输入(资源/状态/冷却等)在服务端求值; 镜头条件的输入(视角俯仰, 瞄准, 着地, 蓄力等级, 镜头模式)是客户端本帧现状且逐帧变化, 放在服务端既增加同步也无意义; 因此单独定义客户端 CameraContext 条件树, 只复用「与/或/非 + 代码注册自定义叶节点」的表达形式.
- 为什么固定合成顺序与通道可加: 原型 WeaponCamera.merge 对 pivot/boom/fov/roll/yaw/pitch 做加法并取 spring; 新设计将加法通道与阻尼乘数分开, 固定阶段顺序避免多个模组改写顺序互相覆盖; 使用方修正器只在修正阶段按 priority 降序介入; 每帧钳制 FOV/俯仰/振幅, 防止镜头污染.
- 为什么轨道/冲击/震动分时间基: 原型注释与实现表明轨道姿态在卡肉时保持, 震动按真实时间推进以免卡肉冻结抖动, 冲击 dolly 以纳秒包络推进; 新设计保留该区分, 并统一以定义 tick + 真实渲染时间换算.
- 为什么遮挡规则不可关闭: 原型的 CameraFraming.clearance/recover(单射线枢轴 + 原版八角镜头臂; 遮挡立即收近, 仅恢复平滑)是避免镜头穿墙的关键机制; 新设计把它列为核心默认规则, 无枢轴/boom 修改时不额外发射线以满足性能要求.
- 备选方案与否决理由:
  - 服务端全权同步相机姿态: 每帧发包, 增加延迟与抖动, 且相机不影响判定; 否决.
  - 仅提供震动/命中冲击而无轨道系统: 无法承接原型武器动作镜头; 否决.
  - 把原型 CameraFraming 常量直接封装为 API: 系数属于内容调参, 写死会违反「只提供机制不内置内容」; 否决, 仅提炼机制, 系数由定义给出.
  - 新增 CameraEvents 服务端事件: 与「事件仅服务端, 非必要不新增」冲突; 相机是客户端表现, 用 CameraModifier/自定义求值器扩展; 否决.

### CameraAPI 裁定结果（2026-12-30）

用户裁定原四项待确认事项全部按推荐方案执行, 已并入 design.md「相机 API」并移入 open_issues.md 已裁定历史记录:

- [x] 命中镜头冲击: 由使用方/武器内容在合适的本地时机显式调用 CameraApi 触发, 强度由调用方按既有语义给定; 相机核心不自动播放, 本库命中反馈客户端也不默认自动触发.
- [x] 非战斗专用镜头: 不纳入本 API; 坐骑, 腾挪/攀爬, 公共探索与受击位移等原型玩法镜头不属于默认职责, 本 API 只提供可复用轨道/震动/修正机制.
- [x] 第一人称/前视震动: 默认只在第三人称后视生效; 只有镜头或震动定义显式声明时才支持第一人称角度微颤.
- [x] 服务端语义提示入口: 并入 CameraApi 的逻辑服务端方法, 不单列 CameraCueApi; 只发送定义 id, 强度, 来源世界坐标与受众范围等语义.

## 客户端慢放可行性分析（2026-12-30 分析，同日裁定）

> 问题: Minecraft 底层是否存在一个方案, 能在指定时间段保持服务端正常运行, 仅让客户端画面短时间慢放. 核对基准: 本项目 MC 1.20.1 / Forge 47.4.32 的官方映射源码(ForgeGradle 缓存内的 mapped_official_1.20.1-sources.jar), 未做实机验证. 本节记录可行性分析与裁定依据, 裁定结果见下文「对 CameraApi 的处理与裁定结果」及 open_issues.md.

### 结论

- 原版与 Forge 没有可直接使用的「按客户端生效的全局时间缩放」API 或现成开关. 服务端 tick 与客户端 tick 本来就是独立时钟, 「服务端照常运行」并不难; 难的是让客户端整幕(实体, 粒子, 动画, 音效, HUD, 第三人称动画)一致地慢放, 同时不破坏本地输入预测与服务端权威同步.
- 可行做法分三档: 只慢镜头/自管表现的局部时间(稳定, 推荐); 用 mixin 缩放客户端 tick 速率(改动小但只适合极短且输入锁定的演出, 副作用明显); 客户端状态快照或帧缓冲延迟重放(理论最接近整幕慢放, 成本与兼容性不适合作为本库能力).

### 底层事实(MC 1.20.1 / Forge 47.4.32)

- 客户端时钟: `Minecraft` 持有 `private final Timer timer = new Timer(20.0F, 0L)`; `Timer.msPerTick = 1000.0F / 20 = 50ms` 为 final, `advanceTime(Util.getMillis())` 把真实经过时间换算为 `tickDelta` 并累加进 `partialTick`, 返回应执行的 tick 数. `Minecraft.runTick` 每帧最多执行 `min(10, j)` 次 `tick()`, 再用 `timer.partialTick` 渲染一帧. 渲染帧率与 20Hz 客户端 tick 相互解耦.
- 服务端时钟: `MinecraftServer` 以 `nextTickTime += 50L` 独立推进服务端 tick, 专用服务器的 tick 不受任一客户端 `Timer` 影响. 单人集成服务器的 `IntegratedServer.tickServer` 仅在 `Minecraft.isPaused()`(单人暂停菜单且未对局域网发布)时暂停; 客户端只放慢自己的 `Timer` 不会触发该暂停.
- 插值与同步: 渲染阶段以 `partialTick` 在当前 tick 与上一 tick 的状态间插值, 例如 `Camera.setup` 对 `xo` 与当前坐标插值, `EntityRenderDispatcher` 对 `xOld` 与当前坐标插值. 客户端实体在 `ClientLevel.tickNonPassenger` 中先 `setOldPosAndRot()` 再 tick; `LivingEntity` 的服务端位置更新经 `lerpTo(target, lerpSteps)` 逐 tick 逼近, 常见移动包 `lerpSteps = 3`. `partialTick` 只描述两次 tick 之间的相位, 不保存历史.
- 事件能力: Forge 47.4.32 提供 `TickEvent.ClientTickEvent`, `TickEvent.RenderTickEvent`(只携带 final 的 renderTickTime, 供观测)与 `ViewportEvent.ComputeCameraAngles`/`ComputeFov`(只改相机角度与 FOV); 映射源码中没有可写的全局时间缩放钩子, 也没有 `TickRateManager`, `/tick` 子命令或 `RenderFrameEvent`(1.20.1 原生无 /tick; 更高版本的服务端 /tick rate 也只作用于服务端全局). 服务端持续发包的节奏由服务端 tick 决定, 客户端协议没有随客户端时钟减速的字段.

### 可选层次与代价

| 层次 | 做法 | 能慢放的部分 | 不一致或代价 |
| --- | --- | --- | --- |
| 1. 局部表现时间(已采纳) | 使用更长的镜头轨道时长, 震动/冲击包络时长与使用方自管的表现动画时钟; 不修改 Minecraft 或客户端 tick | 镜头运动, 震动/冲击包络, 依赖自管时钟的演出动画 | 世界实体, 粒子, 服务端动作与判定照常; 不是整幕慢放, 但无需修改客户端核心时钟, 无同步风险, 也无需给 CameraApi 增加新的时间缩放通道 |
| 2. 客户端 tick 率缩放 | mixin `Timer.advanceTime` 或 `Minecraft.runTick` 的推进量, 指定时长按系数 s 缩放, 结束后恢复 | 客户端 tick 驱动的实体动画/`tickCount`, 粒子, 本地预测与部分渲染表现 | 服务端仍以 20Hz 发包; 其他实体/投射物相对本地玩家变快, `lerpTo` 的步数被较慢的客户端 tick 消费并不断被新包覆盖; 本地玩家输入与移动预测被拖慢, 易与服务端权威不一致而回拉; 多数音效由音效引擎按真实时间播放, 不随之变慢; HUD, 部分天空/界面与第三方动画(如 GeckoLib)各按自身时钟, 不保证一致; 适合约 0.2~0.5 秒且锁定输入的演出, 不适合常规战斗操作 |
| 3. 整幕快照/帧缓冲重放 | 客户端正常 tick 保持输入, 另存过去一段世界渲染状态或画面帧, 按放慢时间线渲染并最终追帧 | 理论上可覆盖全部画面 | 原版没有实体/粒子/第三方渲染器的历史快照, 需自建全部状态的记录与重放, 兼容性差; 帧缓冲重放引入延迟, 内存与追帧跳变, 观众看到的是延迟世界; 不适合作为本库通用能力 |
| 4. 服务端全局时缓 | 降低服务端 tick 率或暂停服务端 | 所有玩家与全部逻辑 | 影响全服且服务端不再按原速运行, 与问题前提相反, 不采用 |

### 对 CameraApi 的处理与裁定结果

- 不把全局客户端慢放并入 CameraApi: 相机只修改渲染相机姿态, FOV 与镜头表现的合成采样, 不拥有实体 tick, 粒子, 动画, 输入预测或服务端同步, 因而无法对「整幕慢放」负责.
- 若后续需要命中慢放/击杀演出的观感: 通过镜头的轨道/包络时长与幅度, 以及使用方自管的可见表现(动画, 粒子, FOV)配合短暂的输入/动作演出控制; 本次不设立客户端时间缩放模块, 若日后确实出现缩放客户端 tick 的独立需求, 必须另立设计提案并单独实机验证, 不作为本 API 的默认或内置能力.
- [x] 裁定结果(2026-12-30): 用户裁定按推荐方案 A 执行: 客户端短时慢放不纳入 CameraApi 核心, 也不提供全局客户端时钟缩放, 本次不单列客户端时间缩放模块; 演出慢放通过更长的镜头轨道/包络时长与使用方自管的表现动画实现. 已同步 design.md「相机 API」的边界与时序条文, 并将 open_issues.md 该条移入已裁定历史记录.

## 弱点特效与玩家状态值的跨库核对

- 弱点特效采用方案 A。正式回执在扣血后返回，已无法改变本次会心。选定部位后按伤害类型标签查询 `HitzoneApi.getEffective`，即可在本次攻击计算前取得含阶段覆盖的有效肉质，无需调用 `DamageResolver.preview`。命中反馈按正式回执的 `ChannelReceipt.hitzonePercent` 显示，避免部位破坏后重新查询得到下一阶段的肉质。
- Somatics-Core 的 `PlayerStateValueRuntime` 已发布 `PlayerStateValueChangedEvent`、同步客户端快照并写入玩家 `PersistentData`。MotionValue 复用这套机制，通过 `PlayerStateValueApi` 封装动作消耗与恢复，避免重复事件、网络同步与存档写入。武器招式资源仍独立管理。
