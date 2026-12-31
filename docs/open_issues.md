# MotionValue 待裁定事项

> 已定稿设计见 [design.md](design.md). 「待裁定」为当前未决事项; 「已裁定历史记录」保留 [x] 记录.

## 待裁定

当前无未决事项.

## 已裁定历史记录

### 攻击侧伤害输入

- [x] 使用方指定弱点特效标签、肉质阈值和会心加成。同一 hit 任一符合只加一次，共用一次会心判定。
- [x] 调用方提供当前斩味颜色或无斩味，消耗交给命中调度。攻击者提供面板属性与基础积蓄，招式逐段补充积蓄后统一应用异常补正。

### 攻击者与招式的同 id 定义

- [x] 数据包按文件路径确定 id。有效定义覆盖代码，错误条目报错并回退代码，移除覆盖后恢复代码。

### 命中后规则

- [x] 仅 SC 返回 `SETTLED` 且未失效时触发 `HIT_POST`，包括零伤害。其余回执原样返回，不触发命中后效果。

### 弱点特效与玩家状态值

- [x] 弱点特效采用方案 A。选定部位后，在本次会心与伤害计算前查询 `HitzoneApi.getEffective`。结算后的弱点提示只读正式 `HitReceipt`。
- [x] 玩家状态值的变更事件、同步与持久化统一由 Somatics-Core 负责。MotionValue 通过 `PlayerStateValueApi` 查询状态值并封装动作消耗与恢复。

### CameraAPI 新增设计（2026-12-30 裁定）

- [x] 命中镜头冲击的默认触发方式（2026-12-30 裁定）: 按推荐 A 执行, 由使用方/武器内容在合适的本地时机显式调用 CameraApi 触发, 强度由调用方给定; 相机核心不依赖命中反馈规则, 不自动播放, 本库命中反馈客户端也不默认自动触发.
- [x] 非战斗专用镜头的职责（2026-12-30 裁定）: 按推荐 A 执行, 本 API 不承担原型 hunter/huntmobs 的坐骑, 腾挪/攀爬, 公共探索与受击位移等专用镜头, 只提供可复用轨道/震动/修正机制.
- [x] 第一人称/前视的震动表现（2026-12-30 裁定）: 按推荐 A 执行, 默认只对第三人称后视生效, 允许镜头/震动定义显式声明第一人称角度微颤.
- [x] 服务端语义提示入口形态（2026-12-30 裁定）: 按推荐 A 执行, 并入 CameraApi 的逻辑服务端方法, 不单列 CameraCueApi, 只发送定义 id, 强度, 来源世界坐标与受众范围等语义.

### 客户端短时慢放是否纳入设计（2026-12-30 裁定）

- [x] 客户端短时慢放的定位与形态（2026-12-30 裁定, 按推荐 A 执行）: 不纳入 CameraApi 核心, 也不提供全局客户端时钟缩放, 本次不单列客户端时间缩放模块; 演出慢放通过更长的镜头轨道/包络时长与使用方自管的表现动画实现. 分析见 analysis.md「客户端慢放可行性分析」: Minecraft 1.20.1 与 Forge 47.4.32 没有可用的全局客户端时间缩放 API, 缩放客户端 tick 会使输入预测, 实体同步, 音效与第三方动画不一致; 本 API 不新增时间缩放通道.

### 伤害计算与招式数据待定

- [x] 弹刀回执与分工（2026-12-29 裁定）: 弹刀后攻击方反震硬直归 MotionValue; Somatics-Core 提供 `HitReceipt.deflected`/`DamageResultFlags.DEFLECTED` 回执与 DEFLECTION 阶段处理器接口, 不实现攻击侧硬直表; 详见 design.md「弹刀与攻击方硬直」. 本库自己的弹刀规则/反震动作字段仍按招式数据实现阶段确定.

## 参考资料

### Dragon-Motion 复用对照

**来源**: [Rotten-flower/Dragon-Motion](https://github.com/Rotten-flower/Dragon-Motion) `master` 的 `README.md`, `AGENTS.md`, `CONTRIBUTING.md`(该仓库无独立 `docs` 目录, `README.md` 即当前开发与扩展说明), 以及 `lib/` 与 `addition/hunter/` 的关键公开接口. 因仓库过大未克隆, 通过 GitHub API 读取文档与源码.
**定位**: 本项目与 Somatics-Core 由 Dragon-Motion 的 HuntLib 拆分而来. 以下仅作原型对照参考, 具体设计以 design.md 定稿为准; 招式数据, 注册方式与条件分支已按 design.md 的推荐方案定稿, 不再沿用原型的武器动作定义与行为工厂模型.

#### 武器插件与装备条目(仅供原型对照)

- `WeaponPlugin`: 服务端武器插件接口(`id`/`controls`/`selected`/`step`/`afterMovement`/`close`/`defend`); 每次 tick 一步, 每次接触一次结算. 作为武器插件与服务端结算模型的参考.
- `EquipmentDefinition(id, source, weaponType, ruleset)`: 外观来源, 武器类型与作品规则分离; `WeaponCategory` 现有 LONGSWORD/GREAT_SWORD/DUAL_BLADES/SWITCH_AXE; 作为装备与武器静态特性注册的复用基线.
- `WeaponVariants`/`WeaponVariantBases`/`WeaponPacks`: 武器包 ZIP 注册, 以原型继承数值, 服务端重载用 PackStats 合并后同步客户端; 作为武器包与动态注册的复用基线.
- 伤害与防御事件: `HunterDamageEventHit(player, target, source, contact, raw, element, elementDamage, affinityMultiplier)` 与 `HunterDamageEventPre/Post` 作为攻击侧伤害包与事件模板; `WeaponPlugin.defend(ServerPlayer, DamageSource, float): double` 与 `HunterDefenseEventPre/Post/Triggered/Outcome` 作为受击响应窗口的现有参考实现(现位于 Hunter 侧; 格挡/防御体系已裁定归本库, 特殊判定由本库通用 API 承接).

#### 怪物注册与承伤(归 Somatics-Core, 本库读取其接口)

- `Hitzone`(cut/blunt/shot/fire/water/thunder/ice/dragon/stun 九项) + `HitzoneProvider.hitzone(Entity part, Vec3 origin)` + `enraged()`; 对应 Somatics-Core 第19/20/21/28条, 复用为肉质, 属性吸收与愤怒补正的基线.
- `PartAnchorProvider`/`PartAnchor`: 相对宿主原点的部位锚点; `Combat`: 每只怪物一个服务端实例, 逐 tick 推进并随宿主存档, `hit` 只执行实际扣血并返回扣血量, 部位/异常/掉落统一结算; `HitEvent`/`HitEventResult(damage, stages, statuses)`; `PartBreakEventPre`(可取消)/`PartBreakEventPost`(带 dropped); `PartRuleProfile`(schema=1 的不可变 JSON 规则, 含 counters 的 gain source/scale/fixed, round_size, decay delay_ticks/per_tick, thresholds 的 id/value/mode/reset/states 与 damage_rules); `Ailment`(POISON/PARALYSIS/SLEEP/BLAST/STUN/EXHAUST)与 `StatusProfile`/`StatusState`; `Impact(source, point, region, part, kind, damage, rates, buildup, hitzoneApplied, suppliesResolved)` 与 `ImpactKind`(CUT/BLUNT/SHOT/OTHER).
- 上述怪物侧接口由 Somatics-Core 承接并尽量保持原形; 相关受击待裁定先评估复用这些既有接口, 只有拆分后需要扩展的差异(例如按 DamageType 标签索引肉质, 属性肉质/耐性扩展)才进入待裁定.
