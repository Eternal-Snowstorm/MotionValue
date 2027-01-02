package dev.celestiacraft.motion_value.api.reaction;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.celestiacraft.motion_value.api.action.ActionWindows;
import dev.celestiacraft.motion_value.api.attack.AttackContext;
import dev.celestiacraft.motion_value.api.attack.AttackSegmentHandle;
import dev.celestiacraft.motion_value.api.attack.AttackSegmentRuntime;
import dev.celestiacraft.motion_value.api.move.MoveDefinition;
import dev.celestiacraft.motion_value.api.move.MoveRegistry;
import dev.celestiacraft.motion_value.api.rule.RuleContext;
import dev.celestiacraft.motion_value.api.rule.RuleValues;
import dev.celestiacraft.motion_value.api.rule.TriggerRegistry;
import dev.celestiacraft.motion_value.common.attack.IndirectSource;
import dev.celestiacraft.motion_value.common.event.ReactionEvent;
import dev.celestiacraft.motion_value.common.event.ReactionEvents;
import lombok.Getter;
import net.minecraft.core.Holder;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.event.entity.living.LivingAttackEvent;
import net.minecraftforge.event.entity.living.ShieldBlockEvent;
import net.minecraftforge.server.ServerLifecycleHooks;
import top.matcha.somatics.api.damage.HitContext;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public class ReactionTest {
	private static final ResourceLocation ATTACKER = id("attacker");
	private static final ResourceLocation MOVE = id("move");
	private static final String ATTACKER_JSON = "{\"kind\":\"weapon\",\"attack\":100,\"multiplier\":1,\"affinity\":0,\"max_sharpness\":10,\"modes\":[\"test:mode\"],\"enhancements\":[\"test:charge\"]}";
	private static final RuleValues MODE_VALUES = new RuleValues(id("mode"), 0, Map.of(), Map.of(), Map.of());
	private static final ResourceLocation CUSTOM = id("custom");
	private static int checks;
	private static MinecraftServer server;
	private static Object unsafe;
	private static DamageSource damageSource;

	public static void main(String[] args) throws Exception {
		SharedConstants.tryDetectVersion();
		try {
			Bootstrap.bootStrap();
		} catch (RuntimeException | LinkageError ignored) {
			// 独立测试只依赖原版注册表完成实体构造
		}
		installServer();
		// 独立 JVM 没有 Forge 字节码转换，隔离原版事件总线
		Field bus = ReactionEvents.class.getDeclaredField("bus");
		bus.setAccessible(true);
		bus.set(null, Proxy.newProxyInstance(ReactionTest.class.getClassLoader(), new Class<?>[]{IEventBus.class},
				(proxy, method, arguments) -> {
					if (method.getName().equals("post")) {
						ReactionEvent event = (ReactionEvent) arguments[0];
						RewriteListener.react(event);
						return event.isCanceled();
					}
					return null;
				}));
		registerCustomHandler();
		testMoveWindowLifecycle();
		testPriorityConditionAndAngle();
		testIndirectDirection();
		testConsumePolicies();
		testExternalActivationAndCleanup();
		testClassificationAndOverride();
		testShieldRequirementAndListener();
		testVanillaAttackAndRewrite();
		testVanillaShieldAndDedupe();
		testVanillaSkipDuringResolving();
		testExpiryWithoutCalls();
		testNoCacheWithoutWindows();
		testCustomHandlerArguments();
		testInvalidDuringReload();
		check(!ReactionEvents.isListening(), "listener cleaned up after tests");
		System.out.println("Reaction checks passed: " + checks);
	}

	// 安装可在独立进程中执行规则校验的服务端替身
	private static void installServer() throws Exception {
		server = (MinecraftServer) allocate(DummyServer.class);
		Field field = ServerLifecycleHooks.class.getDeclaredField("currentServer");
		field.setAccessible(true);
		field.set(null, server);
		@SuppressWarnings("unchecked")
		Holder<DamageType> type = (Holder<DamageType>) Proxy.newProxyInstance(ReactionTest.class.getClassLoader(),
				new Class<?>[] {Holder.class}, (proxy, method, arguments) -> {
					if (method.getReturnType() == boolean.class) {
						return false;
					}
					return null;
				});
		damageSource = new DamageSource(type, new Vec3(0.0D, 0.0D, 0.0D));
	}

	// 注册带参数读取和跳过逻辑的自定义处理器
	private static void registerCustomHandler() {
		ReactionHandlers.register(CUSTOM, (context) -> {
			if (!context.getArguments().has("value")) {
				return null;
			}
			if (context.getArguments().get("value").getAsInt() == 1) {
				return ReactionOutcome.SUCCESS;
			}
			return ReactionOutcome.FAILURE;
		});
		expectReject(() -> {
			ReactionHandlers.register(CUSTOM, (context) -> {
				return ReactionOutcome.SUCCESS;
			});
		}, "duplicate handler");
	}

	// 验证招式窗口解析与激活消耗生命周期
	private static void testMoveWindowLifecycle() throws Exception {
		DummyLiving actor = actor(0.0D, 0.0D, 0.0D);
		MoveDefinition move = move("[{\"start\":2,\"end\":6,\"reaction\":{\"type\":\"normal\",\"consume\":\"success\"}}]");
		ActionWindows.update(actor, move, 1);
		check(ActionWindows.active(actor).isEmpty() && !ActionWindows.hasActive(actor), "before window");
		check(!ReactionEvents.isListening(), "no listener before window");
		ActionWindows.update(actor, move, 2);
		check(ActionWindows.active(actor).size() == 1 && ReactionEvents.isListening(), "window activates");
		long first = ActionWindows.active(actor).get(0).getActivationId();
		ActionWindows.update(actor, move, 2);
		check(ActionWindows.active(actor).size() == 1 && ActionWindows.active(actor).get(0).getActivationId() == first, "same tick no duplicate");
		DummyLiving source = actor(0.0D, 0.0D, 5.0D);
		RuleContext context = context(actor, source, MODE_VALUES);
		TriggerRegistry.ReactionSource pending = ReactionApi.pending(context, move, () -> {
			return true;
		});
		check(pending.get() == TriggerRegistry.Reaction.BLOCKED, "normal maps blocked");
		check(ReactionHandlers.NORMAL.equals(pending.getType()), "selected guard type");
		check(ActionWindows.hasActive(actor), "success window survives until event acceptance");
		pending.accepted();
		check(ActionWindows.active(actor).isEmpty() && !ActionWindows.hasActive(actor), "success consumes window");
		check(!ReactionEvents.isListening(), "listener removed after consume");
		ActionWindows.update(actor, move, 3);
		check(ActionWindows.active(actor).isEmpty(), "consumed window not readded");
		ActionWindows.update(actor, move, 2);
		check(ActionWindows.active(actor).size() == 1, "new action resets consumed window");
		check(ActionWindows.active(actor).get(0).getActivationId() != first, "new activation order");
		ActionWindows.update(actor, move, 6);
		check(ActionWindows.active(actor).isEmpty() && !ReactionEvents.isListening(), "window ends at end tick");
		ActionWindows.clear(actor);
	}

	// 校验移动后的发起者不能改变命中方向或覆盖锁定的负责人
	private static void testIndirectDirection() throws Exception {
		DummyLiving defender = actor(0.0D, 0.0D, 0.0D);
		DummyLiving caster = actor(0.0D, 0.0D, -5.0D);
		MoveDefinition move = move("[{\"start\":0,\"end\":10,\"reaction\":{\"type\":\"normal\",\"angle\":90}}]");
		ActionWindows.update(defender, move, 0);
		UUID owner = UUID.randomUUID();
		AttackSegmentRuntime runtime = new AttackSegmentRuntime(UUID.randomUUID(), MOVE);
		AttackSegmentHandle handle = runtime.beginNextSegment(0);
		HitContext hit = new HitContext(Vec3.ZERO, new Vec3(0.0D, 0.0D, 1.0D), 1.0F, 0.0F);
		AttackContext direct = new AttackContext(MOVE, handle, defender, null, hit);
		AttackContext ranged = new AttackContext(MOVE, handle, defender, null, hit, owner);
		AttackContext unowned = new AttackContext(MOVE, handle, defender, null, hit, null);
		RuleContext melee = new RuleContext(caster, caster, defender, direct, 0, MODE_VALUES);
		RuleContext projectile = new RuleContext(caster, caster, defender, ranged, 0, MODE_VALUES);
		RuleContext area = new RuleContext(caster, caster, defender, unowned, 0, MODE_VALUES);
		check(!direct.isOwnerLocked() && IndirectSource.responsible(melee) == null, "unowned direct actor");
		check(owner.equals(IndirectSource.responsible(projectile)), "locked projectile owner");
		check(unowned.isOwnerLocked() && IndirectSource.responsible(area) == null, "explicitly unowned area");
		check(ReactionApi.react(melee, move) == TriggerRegistry.Reaction.NONE, "direct attack from behind");
		check(ReactionApi.react(projectile, move) == TriggerRegistry.Reaction.BLOCKED, "incoming projectile in front");
		runtime.endSegment(handle);
		ActionWindows.clear(defender);
	}

	// 验证优先级条件角度与稳定顺序
	private static void testPriorityConditionAndAngle() throws Exception {
		DummyLiving actor = actor(0.0D, 0.0D, 0.0D);
		DummyLiving front = actor(0.0D, 0.0D, 5.0D);
		DummyLiving back = actor(0.0D, 0.0D, -5.0D);
		MoveDefinition move = move("[{\"start\":0,\"end\":10,\"reaction\":{\"type\":\"perfect\",\"priority\":5,\"angle\":90,\"condition\":{\"type\":\"mode\",\"id\":\"test:mode\"}}},{\"start\":0,\"end\":10,\"reaction\":{\"type\":\"normal\",\"priority\":1,\"outcome\":\"success\",\"angle\":90}}]");
		ActionWindows.update(actor, move, 0);
		check(ActionWindows.active(actor).size() == 2, "both windows active");
		check(ReactionApi.react(context(actor, front, MODE_VALUES), move) == TriggerRegistry.Reaction.CONSUMED, "priority and condition select perfect");
		check(ReactionApi.react(context(actor, back, MODE_VALUES), move) == TriggerRegistry.Reaction.NONE, "angle rejects behind");
		check(ActionWindows.active(actor).size() == 2, "angle rejection does not consume");
		check(ReactionApi.react(context(actor, front, RuleValues.EMPTY), move) == TriggerRegistry.Reaction.SUCCESS, "condition failure falls through");
		ActionWindows.clear(actor);
		DummyLiving ordered = actor(0.0D, 0.0D, 0.0D);
		ReactionWindow low = ReactionWindow.builder().window(0, 5).priority(1).type(ReactionHandlers.NORMAL).outcome(ReactionOutcome.SUCCESS).build();
		ReactionWindow highFirst = ReactionWindow.builder().window(0, 5).priority(10).type(ReactionHandlers.NORMAL).outcome(ReactionOutcome.BLOCKED).build();
		ReactionWindow highSecond = ReactionWindow.builder().window(0, 5).priority(10).type(ReactionHandlers.NORMAL).outcome(ReactionOutcome.SUCCESS).build();
		ActionWindows.activate(ordered, low);
		ActionWindows.activate(ordered, highFirst);
		ActionWindows.activate(ordered, highSecond);
		check(ReactionApi.react(context(ordered, front, MODE_VALUES), move) == TriggerRegistry.Reaction.BLOCKED, "priority and activation order");
		ActionWindows.clear(ordered);
	}

	// 验证触发消耗成功消耗与不消耗策略
	private static void testConsumePolicies() throws Exception {
		DummyLiving actor = actor(0.0D, 0.0D, 0.0D);
		DummyLiving front = actor(0.0D, 0.0D, 5.0D);
		MoveDefinition move = move("[]");
		ReactionWindow onTrigger = ReactionWindow.builder().window(0, 3).type(ReactionHandlers.NORMAL)
				.outcome(ReactionOutcome.BLOCKED).consume(ReactionWindow.ConsumePolicy.ON_TRIGGER).build();
		ActionWindows.activate(actor, onTrigger);
		check(ReactionApi.react(context(actor, front, MODE_VALUES), move) == TriggerRegistry.Reaction.BLOCKED, "trigger consume result");
		check(ActionWindows.active(actor).isEmpty(), "trigger policy consumes");
		ReactionWindow onSuccess = ReactionWindow.builder().window(0, 3).type(ReactionHandlers.NORMAL)
				.outcome(ReactionOutcome.FAILURE).consume(ReactionWindow.ConsumePolicy.ON_SUCCESS).build();
		ActionWindows.activate(actor, onSuccess);
		check(ReactionApi.react(context(actor, front, MODE_VALUES), move) == TriggerRegistry.Reaction.FAILURE, "failure mapping");
		check(ActionWindows.active(actor).size() == 1, "failure does not consume on success");
		check(ReactionApi.react(context(actor, front, MODE_VALUES), move) == TriggerRegistry.Reaction.FAILURE, "failure repeat allowed");
		ActionWindows.clear(actor);
		ReactionWindow never = ReactionWindow.builder().window(0, 3).type(ReactionHandlers.AUTO)
				.outcome(ReactionOutcome.BLOCKED).consume(ReactionWindow.ConsumePolicy.NEVER).build();
		ActionWindows.activate(actor, never);
		check(ReactionApi.react(context(actor, front, MODE_VALUES), move) == TriggerRegistry.Reaction.BLOCKED, "never first");
		check(ReactionApi.react(context(actor, front, MODE_VALUES), move) == TriggerRegistry.Reaction.BLOCKED, "never second");
		check(ActionWindows.active(actor).size() == 1, "never keeps window");
		ActionWindows.clear(actor);
	}

	// 验证外部激活时长清理与重复监听防护
	private static void testExternalActivationAndCleanup() throws Exception {
		DummyLiving actor = actor(0.0D, 0.0D, 0.0D);
		DummyLiving front = actor(0.0D, 0.0D, 5.0D);
		MoveDefinition move = move("[]");
		actor.tickCount = 10;
		ReactionWindow window = ReactionWindow.builder().window(0, 5).type(ReactionHandlers.NORMAL).build();
		long id = ActionWindows.activate(actor, window);
		ActionWindows.activate(actor, window);
		check(ActionWindows.active(actor).size() == 2 && ReactionEvents.isListening(), "external windows and single listener");
		actor.tickCount = 14;
		check(ActionWindows.active(actor).size() == 2, "external before expiry");
		actor.tickCount = 15;
		check(ActionWindows.active(actor).isEmpty(), "external expires");
		check(!ActionWindows.consume(actor, id), "expired cannot consume");
		check(!ReactionEvents.isListening(), "expired removes listener");
		ReactionWindow blocking = ReactionWindow.builder().window(0, 10).type(ReactionHandlers.NORMAL).build();
		ActionWindows.activate(actor, blocking, 2);
		check(ReactionApi.react(context(actor, front, MODE_VALUES), move) == TriggerRegistry.Reaction.BLOCKED, "explicit duration react");
		ActionWindows.clear(actor);
		check(!ActionWindows.hasActive(actor) && !ReactionEvents.isListening(), "clear removes all");
		ActionWindows.clear(actor);
	}

	// 验证内置类别默认分类与结果覆盖
	private static void testClassificationAndOverride() throws Exception {
		DummyLiving actor = actor(0.0D, 0.0D, 0.0D);
		DummyLiving front = actor(0.0D, 0.0D, 5.0D);
		MoveDefinition move = move("[]");
		ResourceLocation[] types = {
			ReactionHandlers.NORMAL, ReactionHandlers.AUTO, ReactionHandlers.PERFECT,
			ReactionHandlers.GUARD_POINT, ReactionHandlers.COUNTER, ReactionHandlers.CLASH
		};
		TriggerRegistry.Reaction[] expected = {
			TriggerRegistry.Reaction.BLOCKED, TriggerRegistry.Reaction.BLOCKED, TriggerRegistry.Reaction.CONSUMED,
			TriggerRegistry.Reaction.BLOCKED, TriggerRegistry.Reaction.CONSUMED, TriggerRegistry.Reaction.CONSUMED
		};
		for (int index = 0; index < types.length; index++) {
			ActionWindows.clear(actor);
			ReactionWindow window = ReactionWindow.builder().window(0, 5).type(types[index]).build();
			ActionWindows.activate(actor, window);
			check(ReactionApi.react(context(actor, front, MODE_VALUES), move) == expected[index], "built-in " + types[index]);
		}
		ReactionOutcome[] outcomes = ReactionOutcome.values();
		for (ReactionOutcome outcome : outcomes) {
			ActionWindows.clear(actor);
			ReactionWindow window = ReactionWindow.builder().window(0, 5).type(ReactionHandlers.NORMAL)
					.outcome(outcome).consume(ReactionWindow.ConsumePolicy.NEVER).build();
			ActionWindows.activate(actor, window);
			check(ReactionApi.react(context(actor, front, MODE_VALUES), move) == outcome.toReaction(), "outcome " + outcome);
		}
		check(ReactionOutcome.EVADED.toReaction() == TriggerRegistry.Reaction.EVADED, "evaded mapping");
		check(ReactionOutcome.SUCCESS.toReaction() == TriggerRegistry.Reaction.SUCCESS, "success mapping");
		check(ReactionOutcome.CONSUMED.toReaction() == TriggerRegistry.Reaction.CONSUMED, "consumed mapping");
		check(!ReactionOutcome.FAILURE.isSuccess() && ReactionOutcome.BLOCKED.isSuccess(), "success predicate");
		ActionWindows.clear(actor);
	}

	// 验证非原版路径盾牌要求与按需监听注销
	private static void testShieldRequirementAndListener() throws Exception {
		DummyLiving actor = actor(0.0D, 0.0D, 0.0D);
		DummyLiving front = actor(0.0D, 0.0D, 5.0D);
		MoveDefinition move = move("[]");
		ReactionWindow shield = ReactionWindow.builder().window(0, 5).type(ReactionHandlers.GUARD_POINT)
				.requireShield(true).build();
		ActionWindows.activate(actor, shield);
		check(ReactionEvents.isListening(), "listener active with window");
		check(ReactionApi.react(context(actor, front, MODE_VALUES), move) == TriggerRegistry.Reaction.NONE, "shield not blocking skips");
		check(ActionWindows.active(actor).size() == 1, "skipped shield not consumed");
		actor.blocking = true;
		check(!ReactionEvents.wasShieldBlocked(actor, front), "no vanilla block observation yet");
		check(ReactionApi.react(context(actor, front, MODE_VALUES), move) == TriggerRegistry.Reaction.BLOCKED, "blocking satisfies shield");
		ActionWindows.clear(actor);
		check(!ReactionEvents.isListening(), "listener removed after clear");
	}

	// 验证原版受击真实触发取消与结果改写
	private static void testVanillaAttackAndRewrite() throws Exception {
		DummyLiving actor = actor(0.0D, 0.0D, 0.0D);
		DummyLiving front = actor(0.0D, 0.0D, 5.0D);
		DamageSource damage = new DamageSource(damageSource.typeHolder(), front, front);
		ReactionWindow consumed = ReactionWindow.builder().window(0, 5).type(ReactionHandlers.PERFECT)
				.consume(ReactionWindow.ConsumePolicy.ON_TRIGGER).build();
		ActionWindows.activate(actor, consumed);
		LivingAttackEvent handled = new LivingAttackEvent(actor, damage, 10.0F);
		ReactionEvents.attack(handled);
		check(handled.isCanceled(), "vanilla consumed cancels attack");
		check(ActionWindows.active(actor).isEmpty(), "vanilla triggered window consumed");
		ActionWindows.clear(actor);
		ReactionWindow writable = ReactionWindow.builder().window(0, 5).type(ReactionHandlers.NORMAL)
				.outcome(ReactionOutcome.BLOCKED).build();
		ActionWindows.activate(actor, writable);
		RewriteListener.reset(ReactionOutcome.CONSUMED, false);
		LivingAttackEvent rewritten = new LivingAttackEvent(actor, damage, 10.0F);
		ReactionEvents.attack(rewritten);
		check(rewritten.isCanceled() && RewriteListener.calls == 1, "vanilla outcome rewrite handling");
		ActionWindows.clear(actor);
		ActionWindows.activate(actor, writable);
		RewriteListener.reset(ReactionOutcome.CONSUMED, true);
		LivingAttackEvent cancelled = new LivingAttackEvent(actor, damage, 10.0F);
		ReactionEvents.attack(cancelled);
		check(!cancelled.isCanceled() && RewriteListener.calls == 1, "vanilla event cancellation skips handling");
		ActionWindows.clear(actor);
		ReactionWindow evaded = ReactionWindow.builder().window(0, 5).type(ReactionHandlers.NORMAL)
				.outcome(ReactionOutcome.EVADED).consume(ReactionWindow.ConsumePolicy.ON_TRIGGER).build();
		ActionWindows.activate(actor, evaded);
		RewriteListener.disable();
		LivingAttackEvent dodged = new LivingAttackEvent(actor, damage, 10.0F);
		ReactionEvents.attack(dodged);
		check(dodged.isCanceled() && ActionWindows.active(actor).isEmpty(), "vanilla evaded cancels attack");
		ActionWindows.clear(actor);
	}

	// 验证原版盾挡服从盾牌判定且同一命中不重复触发
	private static void testVanillaShieldAndDedupe() throws Exception {
		DummyLiving actor = actor(0.0D, 0.0D, 0.0D);
		DummyLiving front = actor(0.0D, 0.0D, 5.0D);
		DamageSource damage = new DamageSource(damageSource.typeHolder(), front, front);
		ReactionWindow gp = ReactionWindow.builder().window(0, 5).type(ReactionHandlers.GUARD_POINT)
				.requireShield(true).outcome(ReactionOutcome.BLOCKED).build();
		ActionWindows.activate(actor, gp);
		LivingAttackEvent attack = new LivingAttackEvent(actor, damage, 10.0F);
		ReactionEvents.attack(attack);
		check(ActionWindows.active(actor).size() == 1, "GP without vanilla shield does not trigger");
		actor.blocking = true;
		RewriteListener.reset(null, false);
		LivingAttackEvent blockedAttack = new LivingAttackEvent(actor, damage, 10.0F);
		ReactionEvents.attack(blockedAttack);
		check(RewriteListener.calls == 1 && ActionWindows.active(actor).size() == 1, "vanilla attack triggers GP once");
		ShieldBlockEvent shield = new ShieldBlockEvent(actor, damage, 10.0F);
		ReactionEvents.shield(shield);
		check(RewriteListener.calls == 1, "shield event skips evaluated hit");
		ActionWindows.clear(actor);
		ActionWindows.activate(actor, gp);
		RewriteListener.reset(ReactionOutcome.CONSUMED, false);
		ShieldBlockEvent dodged = new ShieldBlockEvent(actor, damage, 10.0F);
		ReactionEvents.shield(dodged);
		check(RewriteListener.calls == 1 && dodged.getBlockedDamage() == dodged.getOriginalBlockedDamage(), "shield event triggers full block");
		ActionWindows.clear(actor);
	}

	// 验证SC提交期间原版入口直接跳过
	private static void testVanillaSkipDuringResolving() throws Exception {
		DummyLiving actor = actor(0.0D, 0.0D, 0.0D);
		DummyLiving front = actor(0.0D, 0.0D, 5.0D);
		DamageSource damage = new DamageSource(damageSource.typeHolder(), front, front);
		ReactionWindow consumed = ReactionWindow.builder().window(0, 5).type(ReactionHandlers.PERFECT).build();
		ActionWindows.activate(actor, consumed);
		Field field = TriggerRegistry.class.getDeclaredField("RESOLVING");
		field.setAccessible(true);
		@SuppressWarnings("unchecked")
		ThreadLocal<RuleContext> resolving = (ThreadLocal<RuleContext>) field.get(null);
		resolving.set(context(actor, front, RuleValues.EMPTY));
		try {
			LivingAttackEvent attack = new LivingAttackEvent(actor, damage, 10.0F);
			ReactionEvents.attack(attack);
			check(!attack.isCanceled() && ActionWindows.active(actor).size() == 1, "resolving hit skips vanilla");
		} finally {
			resolving.remove();
		}
		ActionWindows.clear(actor);
	}

	// 验证外部窗口到期后无需调用也会注销监听
	private static void testExpiryWithoutCalls() throws Exception {
		DummyLiving actor = actor(0.0D, 0.0D, 0.0D);
		actor.tickCount = 0;
		ActionWindows.activate(actor, ReactionWindow.builder().window(0, 5).type(ReactionHandlers.NORMAL).build(), 2);
		check(ReactionEvents.isListening(), "external listener active");
		actor.tickCount = 2;
		ActionWindows.expire();
		check(ActionWindows.active(actor).isEmpty() && !ReactionEvents.isListening(), "tick expiry removes listener");
		ActionWindows.clear(actor);
	}

	// 验证无窗口实体不写入原版观测缓存
	private static void testNoCacheWithoutWindows() throws Exception {
		DummyLiving actor = actor(0.0D, 0.0D, 0.0D);
		DummyLiving front = actor(0.0D, 0.0D, 5.0D);
		DamageSource damage = new DamageSource(damageSource.typeHolder(), front, front);
		LivingAttackEvent attack = new LivingAttackEvent(actor, damage, 10.0F);
		ReactionEvents.attack(attack);
		ShieldBlockEvent shield = new ShieldBlockEvent(actor, damage, 10.0F);
		ReactionEvents.shield(shield);
		check(observationCount() == 0, "no cache without windows");
		check(!ReactionEvents.isListening(), "no listener without windows");
	}

	// 验证自定义处理器参数读取与空结果跳过
	private static void testCustomHandlerArguments() throws Exception {
		DummyLiving actor = actor(0.0D, 0.0D, 0.0D);
		DummyLiving front = actor(0.0D, 0.0D, 5.0D);
		MoveDefinition move = move("[]");
		JsonObject args = new JsonObject();
		args.addProperty("value", 1);
		ReactionWindow accepted = ReactionWindow.builder().window(0, 5).type(CUSTOM).arguments(args).build();
		ActionWindows.activate(actor, accepted);
		check(ReactionApi.react(context(actor, front, MODE_VALUES), move) == TriggerRegistry.Reaction.SUCCESS, "custom success");
		ActionWindows.clear(actor);
		JsonObject skipped = new JsonObject();
		skipped.addProperty("value", 0);
		ReactionWindow failure = ReactionWindow.builder().window(0, 5).type(CUSTOM).arguments(skipped).build();
		ActionWindows.activate(actor, failure);
		check(ReactionApi.react(context(actor, front, MODE_VALUES), move) == TriggerRegistry.Reaction.FAILURE, "custom failure");
		ActionWindows.clear(actor);
		ReactionWindow empty = ReactionWindow.builder().window(0, 5).type(CUSTOM).build();
		ActionWindows.activate(actor, empty);
		check(ReactionApi.react(context(actor, front, MODE_VALUES), move) == TriggerRegistry.Reaction.NONE, "custom null skips");
		ActionWindows.clear(actor);
	}

	// 验证非法招式反应配置在重载时报告
	private static void testInvalidDuringReload() throws Exception {
		DummyLiving actor = actor(0.0D, 0.0D, 0.0D);
		expectReject(() -> {
			MoveDefinition invalid = move("[{\"start\":0,\"end\":2,\"reaction\":{\"type\":\"missing\"}}]");
			ActionWindows.update(actor, invalid, 0);
		}, "unknown handler");
		ActionWindows.clear(actor);
	}

	// 读取招式窗口构造测试定义
	private static MoveDefinition move(String windows) {
		MoveRegistry registry;
		try {
			java.lang.reflect.Constructor<MoveRegistry> constructor = MoveRegistry.class.getDeclaredConstructor();
			constructor.setAccessible(true);
			registry = constructor.newInstance();
		} catch (ReflectiveOperationException error) {
			throw new IllegalStateException(error);
		}
		registry.registerAttacker(ATTACKER, JsonParser.parseString(ATTACKER_JSON).getAsJsonObject());
		String json = "{\"attacker\":\"test:attacker\",\"type\":\"test:cut\",\"mode\":\"test:mode\",\"action\":{\"duration\":20,\"windows\":" + windows + "}}";
		registry.registerMove(MOVE, JsonParser.parseString(json).getAsJsonObject());
		List<String> errors = new ArrayList<>();
		registry.reload(Map.of(), Map.of(), errors::add);
		if (!errors.isEmpty()) {
			throw new IllegalArgumentException(errors.toString());
		}
		return registry.snapshot().move(MOVE).orElseThrow();
	}

	// 构造受击侧规则上下文
	private static RuleContext context(DummyLiving actor, DummyLiving source, RuleValues values) {
		return new RuleContext(null, source, actor, null, 0, values);
	}

	// 分配未调用构造器的测试实体
	private static DummyLiving actor(double x, double y, double z) throws Exception {
		DummyLiving entity = (DummyLiving) allocate(DummyLiving.class);
		entity.pos = new Vec3(x, y, z);
		entity.look = new Vec3(0.0D, 0.0D, 1.0D);
		return entity;
	}

	// 通过反射分配未初始化实例以避免调用构造器
	private static Object allocate(Class<?> type) throws Exception {
		if (unsafe == null) {
			Class<?> unsafeType = Class.forName("sun.misc.Unsafe");
			Field field = unsafeType.getDeclaredField("theUnsafe");
			field.setAccessible(true);
			unsafe = field.get(null);
		}
		Method method = unsafe.getClass().getMethod("allocateInstance", Class.class);
		return method.invoke(unsafe, type);
	}

	// 读取观测缓存当前大小
	private static int observationCount() throws Exception {
		Field field = ReactionEvents.class.getDeclaredField("OBSERVATIONS");
		field.setAccessible(true);
		Map<?, ?> map = (Map<?, ?>) field.get(null);
		synchronized (map) {
			return map.size();
		}
	}

	// 断言抛出非法参数异常
	private static void expectReject(Runnable action, String label) {
		try {
			action.run();
		} catch (IllegalArgumentException expected) {
			check(true, label);
			return;
		}
		throw new AssertionError("Expected rejection: " + label);
	}

	// 递增检查计数
	private static void check(boolean ok, String label) {
		if (!ok) {
			throw new AssertionError(label);
		}
		checks++;
	}

	// 生成独立测试资源id
	private static ResourceLocation id(String path) {
		return ResourceLocation.fromNamespaceAndPath("test", path);
	}

	// 测试实体替身提供位置朝向盾牌与归属服务端
	private static class DummyLiving extends LivingEntity {
		private Vec3 pos;
		private Vec3 look;
		@Getter
		private boolean blocking;

		DummyLiving() {
			super((EntityType<? extends LivingEntity>) null, (Level) null);
		}

		@Override
		public MinecraftServer getServer() {
			return server;
		}

		@Override
		public Vec3 position() {
			return pos;
		}

		@Override
		public Vec3 getLookAngle() {
			return look;
		}

		@Override
		public boolean isDamageSourceBlocked(DamageSource damage) {
			return blocking;
		}

		@Override
		public Iterable<ItemStack> getArmorSlots() {
			return List.of();
		}

		@Override
		public ItemStack getItemBySlot(EquipmentSlot slot) {
			return ItemStack.EMPTY;
		}

		@Override
		public void setItemSlot(EquipmentSlot slot, ItemStack stack) {
		}

		@Override
		public HumanoidArm getMainArm() {
			return HumanoidArm.RIGHT;
		}
	}

	// 服务端替身通过同线程校验并绕过真实构造器
	private static class DummyServer extends MinecraftServer {
		DummyServer() {
			super(null, null, null, null, null, null, null, null);
		}

		@Override
		public boolean isSameThread() {
			return true;
		}

		@Override
		protected boolean initServer() {
			return true;
		}

		@Override
		public int getOperatorUserPermissionLevel() {
			return 0;
		}

		@Override
		public int getFunctionCompilationLevel() {
			return 0;
		}

		@Override
		public boolean shouldRconBroadcast() {
			return false;
		}

		@Override
		public net.minecraft.SystemReport fillServerSystemReport(net.minecraft.SystemReport report) {
			return report;
		}

		@Override
		public boolean isDedicatedServer() {
			return true;
		}

		@Override
		public int getRateLimitPacketsPerSecond() {
			return 0;
		}

		@Override
		public boolean isEpollEnabled() {
			return false;
		}

		@Override
		public boolean isCommandBlockEnabled() {
			return false;
		}

		@Override
		public boolean isPublished() {
			return false;
		}

		@Override
		public boolean shouldInformAdmins() {
			return false;
		}

		@Override
		public boolean isSingleplayerOwner(com.mojang.authlib.GameProfile profile) {
			return false;
		}
	}

	// 测试监听器改写或取消原版反应事件
	public static class RewriteListener {
		private static int calls;
		private static ReactionOutcome forced;
		private static boolean cancel;
		private static boolean active;

		// 重置监听器预期行为
		public static void reset(ReactionOutcome outcome, boolean cancelled) {
			calls = 0;
			forced = outcome;
			cancel = cancelled;
			active = true;
		}

		// 停用监听器改写
		public static void disable() {
			active = false;
		}

		// 按配置改写或取消反应结果
		public static void react(ReactionEvent event) {
			if (!active) {
				return;
			}
			calls++;
			if (forced != null) {
				event.setOutcome(forced);
			}
			if (cancel) {
				event.setCanceled(true);
			}
		}
	}
}