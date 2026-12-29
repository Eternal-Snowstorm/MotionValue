# MotionValue 待裁定事项

> 当前无未决事项; 已定稿设计见 [design.md](design.md). 下方 [x] 为保留下来的历史裁定记录.

## 待裁定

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