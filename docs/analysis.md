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
- **G2 通用架势与防御 API(GuardApi/StanceApi)**: 攻击方的架势与防御动作窗口、招式数据; 受击侧的格挡(格挡等级/防御性能/防御强化, 无法格挡攻击, 耐力消耗, 削血, 击退硬直), 无敌帧/减伤/霸体等响应的接口边界; GP, 见切, 精确闪避, 相杀的受击响应窗口归属见 S7-R.
- **G3 投射物与远程弹道 API(ProjectileApi)**: 实体弹/射线命中/抛物线/重力; 散射多弹与穿透多段命中(需区别于近战每段同目标一次); 弹速/寿命/碰撞/失效; 发射者与弹药数据上下文; 速射/多发时序; 射击动作, 装填, 后坐力; 会心距离/距离补正.
- **G4 延时与滞留判定体 API(HazardApi)**: 延迟引爆/地雷/曲射雨/龙杭炮/瓶爆/粉尘/音波区域; 世界或附着坐标, 触发条件, 周期 tick, 寿命, 归属者; 每次结算复用范围伤害部位判定与去重.
- **G5 持续引导与通道攻击 API(ChannelApi)**: 按住持续开火/持续多段动作(机关龙弹, 属性解放, 鬼人乱舞等); tick 间隔与命中段, 每 tick 资源/弹药消耗, 热量或累积槽, 中断/收招事件.
- **G6 冷却与次数充能 API(CooldownApi)**: 招式/特殊动作的冷却, 次数充能与自动回复; 龙击炮, 起爆龙弹, 特殊弹, 翔虫技冷却等; 与 Somatics-Core 玩家状态值/武器 Meter 的边界.
- **G7 数值修正器与 Buff/光环 API(ModifierApi/BuffApi)**: 对玩家与武器属性的固定值/百分比/乘区修正; 来源(技能, 强化态, 旋律, 精华, 药)与优先级, 叠加/互斥; 持续时间/刷新/层数/到期; 团队范围增益/减益与作用对象. 现有强化态通用数值结构可复用为一种来源.
- **G8 武器静态特性 API(WeaponTraitApi)**: 按 Item 注册类型安全的静态参数(瓶种, 炮击类型/等级, 弹药/装填数, 蓄力等级与各等级箭种, 音符集, 猎虫性能等), 与 WeaponResourceProfile 的运行期状态区分.
- **G9 武器资源扩展**: Meter 的阶段定时衰减/降级; 持续消耗与阈值强制退出; 资源等级改变可用招式与动作值; 命中回充/未命中惩罚的声明式联动; 资源条件与强化态/招式修正绑定.
- **G10 积蓄值系统 API(AccumulationApi, 跨库)**: 本库负责每次命中的异常/气绝/减气/骑乘/部位破坏积蓄贡献值字段与调用衔接; 受击侧相关接口见 Somatics-Core 第23条; 接口字段待双方裁定.
- **G11 伤害通道与伤害包 API(DamagePacketApi, 跨库)**: 本库构建并输出伤害包: 物理(斩/打/弹), 属性, 异常积蓄贡献, 固定/无视肉质伤害(炮击/音波/瓶爆), 部位破坏补正, 忽略肉质/防御等输出标志; 受击侧接收与减伤结算见 Somatics-Core 第22条; 接口字段与事件顺序待双方裁定.
- **G12 部位数据与采集 API(跨库)**: 部位标签/肉质/附加数据接口见 Somatics-Core 第18, 28条; 本库读取部位数据用于弱点优先等攻击过程, 并在命中后向使用方提供采集类效果所需的部位结果.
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
- 覆盖子弹, 箭矢, 速射多发, 散射, 贯穿多段, 龙之箭, 标示/追踪箭与投射器弹药; 会心距离等站位补正通过 DamageApi 的命中上下文与 ModifierApi 计算.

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
- 命中上下文同时为刃中/站位补正, 远程会心距离, 部位条件效果提供统一输入.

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
- G2 通用架势与防御 -> 攻击方架势与动作窗口对应 ActionWindowApi/ReactionApi; 受击侧的格挡/精准防御/自动格挡/无敌/霸体/减伤响应见 Somatics-Core 第25, 26条(特殊判定窗口边界见 S7-R).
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