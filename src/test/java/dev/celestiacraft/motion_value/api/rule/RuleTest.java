package dev.celestiacraft.motion_value.api.rule;

import com.google.gson.JsonObject;
import dev.celestiacraft.motion_value.api.attack.AttackSegmentHandle;
import dev.celestiacraft.motion_value.api.attack.AttackSegmentRuntime;
import dev.celestiacraft.motion_value.api.event.CombatStage;
import dev.celestiacraft.motion_value.api.event.RuleEvent;
import dev.celestiacraft.motion_value.api.modifier.ModifierEntry;
import dev.celestiacraft.motion_value.api.modifier.ModifierStage;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.eventbus.api.BusBuilder;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.IEventBus;
import top.matcha.somatics.api.damage.DamageCalculationInput;
import top.matcha.somatics.api.damage.DamageChannelEntry;
import top.matcha.somatics.api.damage.DamageChannelRegistry;
import top.matcha.somatics.api.damage.DamagePacket;
import top.matcha.somatics.api.damage.DamagePipelineRequest;
import top.matcha.somatics.api.damage.DamageResolver;
import top.matcha.somatics.api.damage.HitReceipt;
import top.matcha.somatics.api.damage.ResolutionOutcome;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;

public class RuleTest {
	private static final ResourceLocation KEY = id("energy");
	private static final RuleContext CONTEXT = new RuleContext(null, null, null, null, 2, RuleValues.EMPTY);
	private static int checks;

	public static void main(String[] args) {
		testConditions();
		testDispatch();
		testSkillExecution();
		testRecursion();
		testHitSequence();
		testCancellation();
		testSpecialSuccess();
		testBlockRecording();
		testGuardSettlement();
		testPendingGuard();
		testRuleCancellation();
		testForgeCancellation();
		System.out.println("Rule checks passed: " + checks);
	}

	private static void testConditions() {
		Map<ResourceLocation, Double> resources = new HashMap<>();
		resources.put(KEY, 12.5D);
		RuleValues values = new RuleValues(KEY, 3, resources, Map.of(KEY, 2), Map.of(KEY, 0));
		resources.clear();
		RuleContext context = new RuleContext(null, null, null, null, 2, values);
		Condition tree = Condition.all(List.of(
				Condition.resource(KEY, Condition.Comparison.GT, 12.0D),
				Condition.enhancement(KEY, Condition.Comparison.GE, 2),
				Condition.cooldown(KEY, Condition.Comparison.EQ, 0),
				Condition.charge(Condition.Comparison.LT, 3).not(),
				Condition.any(List.of(Condition.mode(id("other")), Condition.mode(KEY)))));
		check(tree.matches(context), "composed snapshot");
		check(!tree.matches(CONTEXT), "absent value");
		check(!Condition.cooldown(KEY, Condition.Comparison.EQ, 0).matches(CONTEXT), "missing cooldown");
		check(!Condition.chance(0.0D).matches(context) && Condition.chance(1.0D).matches(context), "probability boundaries");
		expect(IllegalArgumentException.class, () -> {
			Condition.chance(Double.NaN);
		});
		ConditionRegistry.register(KEY, (input) -> {
			throw new AssertionError("Short circuit failed");
		});
		Condition fail = ConditionRegistry.bind(KEY);
		check(Condition.any(List.of(Condition.ALWAYS, fail)).matches(context), "short circuit OR");
		check(!Condition.all(List.of(Condition.ALWAYS.not(), fail)).matches(context), "short circuit AND");
		ConditionRegistry.registerFactory(id("minimum"), (params) -> {
			return (input) -> {
				return input.getSkillLevel() >= params.get("min").getAsInt();
			};
		});
		JsonObject data = new JsonObject();
		data.addProperty("min", 2);
		Condition saved = ConditionRegistry.bind(id("minimum"), data);
		data.addProperty("min", 3);
		check(saved.matches(context), "isolated condition parameters");
		expect(IllegalArgumentException.class, () -> {
			ConditionRegistry.bind(id("missing"));
		});
	}

	private static void testDispatch() {
		TriggerRegistry.register(KEY);
		List<Integer> order = new ArrayList<>();
		EffectRegistry.registerFactory(KEY, (params) -> {
			return (event) -> {
				order.add(params.get("index").getAsInt());
			};
		});
		List<Rule> input = new ArrayList<>();
		JsonObject params = new JsonObject();
		for (int i = 0; i < 4; i++) {
			params.addProperty("index", i);
			Condition condition = i == 3 ? Condition.ALWAYS.not() : Condition.ALWAYS;
			input.add(new Rule(KEY, i == 0 ? -1 : 5, condition, List.of(EffectRegistry.bind(KEY, params))));
		}
		TriggerRegistry registry = new TriggerRegistry(input, (event) -> {
			order.add(99);
		});
		input.clear();
		registry.dispatch(new RuleEvent(KEY, CONTEXT));
		check(order.equals(List.of(1, 2, 0, 99)), "stable priority and condition filtering");
		expect(IllegalArgumentException.class, () -> {
			TriggerRegistry.register(KEY);
		});
		expect(IllegalArgumentException.class, () -> {
			EffectRegistry.bind(id("missing"));
		});
		expect(IllegalArgumentException.class, () -> {
			new TriggerRegistry(List.of(new Rule(id("missing"), 0, Condition.ALWAYS, List.of(EffectRegistry.bind(KEY, params)))));
		});
	}

	// 技能共享事件写入，等级只在当前调用内可见
	private static void testSkillExecution() {
		ResourceLocation effectId = id("skill_pre");
		EffectRegistry.register(effectId, (event) -> {
			check(event.getContext().getSkillLevel() == 4, "skill level visible in effect");
			RuleEvent.Pre pre = (RuleEvent.Pre) event;
			pre.addModifier(new ModifierEntry("power", ModifierStage.FLAT, 2.0D, 0));
			pre.setCanceled(true);
		});
		JsonObject args = new JsonObject();
		args.addProperty("min", 4);
		Rule rule = new Rule(CombatStage.HIT_PRE.getId(), 0, ConditionRegistry.bind(id("minimum"), args),
				List.of(EffectRegistry.bind(effectId)));
		RuleEvent.Pre pre = new RuleEvent.Pre(CombatStage.HIT_PRE, CONTEXT, List.of());
		check(!rule.execute(new RuleEvent(KEY, CONTEXT), 4), "ignore unrelated skill trigger");
		check(!rule.execute(pre, 3) && pre.getContext() == CONTEXT, "unmet skill condition");
		check(rule.execute(pre, 4), "matched skill rule");
		check(pre.getContext() == CONTEXT && pre.getModifiers().size() == 1, "shared skill modifier");
		check(pre.isCanceled() && !rule.execute(pre, 4), "skill cancellation stops later effects");
		expect(IllegalStateException.class, () -> {
			pre.withSkillLevel(6, () -> {
				throw new IllegalStateException("effect failed");
			});
		});
		check(pre.getContext() == CONTEXT, "level restored after exception");
	}

	private static void testRecursion() {
		ResourceLocation second = id("other");
		TriggerRegistry.register(second);
		AtomicInteger calls = new AtomicInteger();
		Consumer<RuleEvent> observer = (event) -> {
			calls.incrementAndGet();
		};
		TriggerRegistry nested = new TriggerRegistry(List.of(), (event) -> {
			check(!new TriggerRegistry(List.of(), observer).dispatch(new RuleEvent(KEY, CONTEXT)), "recursive A-B-A");
		});
		EffectRegistry.register(second, (event) -> {
			nested.dispatch(new RuleEvent(second, CONTEXT));
		});
		Rule rule = new Rule(KEY, 0, Condition.ALWAYS, List.of(EffectRegistry.bind(second)));
		TriggerRegistry outer = new TriggerRegistry(List.of(rule), observer);
		outer.dispatch(new RuleEvent(KEY, CONTEXT));
		outer.dispatch(new RuleEvent(KEY, CONTEXT));
		check(calls.get() == 2, "independent triggers");
		expect(IllegalStateException.class, () -> {
			new TriggerRegistry(List.of(), (event) -> {
				throw new IllegalStateException("handler");
			}).dispatch(new RuleEvent(KEY, CONTEXT));
		});
		check(outer.dispatch(new RuleEvent(KEY, CONTEXT)), "cleanup after exception");
	}

	private static void testHitSequence() {
		List<String> order = new ArrayList<>();
		ResourceLocation channel = DamageChannelRegistry.SLASH;
		DamageChannelEntry entry = new DamageChannelEntry(channel, 4.5F, channel, null, Set.of());
		DamagePacket packet = DamagePacket.of(null, null, List.of(entry), new Object());
		HitReceipt receipt = receipt(ResolutionOutcome.SETTLED, false);
		TriggerRegistry triggers = new TriggerRegistry(List.of(), (event) -> {
			order.add(event.getTrigger().getPath());
			if (event instanceof RuleEvent.Pre pre) {
				pre.addModifier(new ModifierEntry("power", ModifierStage.FLAT, 1.0D, 0));
				expect(UnsupportedOperationException.class, () -> {
					pre.getModifiers().clear();
				});
			} else {
				check(!event.isCancelable(), "read-only event");
			}
			if (event.getTrigger().equals(CombatStage.DAMAGE_POST.getId())) {
				check(event.getPacket() == packet && event.getReceipt() == null, "original packet");
			}
			if (event.getTrigger().equals(CombatStage.HIT_POST.getId())) {
				check(event.getPacket() == packet && event.getReceipt() == receipt, "original receipt");
				expect(UnsupportedOperationException.class, () -> {
					event.setCanceled(true);
				});
			}
		});
		Optional<HitReceipt> result = triggers.runHit(CONTEXT, List.of(), () -> {
			return TriggerRegistry.Reaction.FAILURE;
		}, (modifiers) -> {
			order.add("calculate");
			check(modifiers.evaluate("power", 10.0D) == 12.0D, "pre modifiers");
			return packet;
		}, (damage) -> {
			order.add("resolve");
			check(damage == packet, "unchanged settlement input");
			return receipt;
		});
		check(result.orElseThrow() == receipt, "returned receipt");
		check(order.equals(List.of("hit_pre", "special_failure", "damage_pre", "calculate",
				"damage_post", "resolve", "hit_post")), "stage order");
		for (ResolutionOutcome outcome : ResolutionOutcome.values()) {
			order.clear();
			HitReceipt rejected = receipt(outcome, outcome == ResolutionOutcome.SETTLED);
			Optional<HitReceipt> rejectedResult = triggers.runHit(CONTEXT, List.of(), () -> {
				return TriggerRegistry.Reaction.NONE;
			}, (modifiers) -> {
				return packet;
			}, (damage) -> {
				return rejected;
			});
			check(rejectedResult.orElseThrow() == rejected && !order.contains("hit_post"), "skip " + outcome);
		}
	}

	private static HitReceipt receipt(ResolutionOutcome outcome, boolean invalidated) {
		return new HitReceipt(outcome, 0.0F, 0.0F, invalidated, null, -1, Set.of(),
				-1, -1, false, false, false, null, Map.of(), null, null, false, false, null, false,
				0.0D, 0.0D, 0.0D, false, Map.of(), Set.of(), Set.of());
	}

	private static void testCancellation() {
		for (CombatStage stage : List.of(CombatStage.HIT_PRE, CombatStage.DAMAGE_PRE, CombatStage.SPECIAL_SUCCESS)) {
			List<ResourceLocation> events = new ArrayList<>();
			TriggerRegistry triggers = new TriggerRegistry(List.of(), (event) -> {
				events.add(event.getTrigger());
				if (event.getTrigger().equals(stage.getId()) && event instanceof RuleEvent.Pre) {
					event.setCanceled(true);
				}
			});
			Optional<HitReceipt> result = triggers.runHit(CONTEXT, List.of(), () -> {
				return stage == CombatStage.SPECIAL_SUCCESS ? TriggerRegistry.Reaction.CONSUMED : TriggerRegistry.Reaction.NONE;
			}, (modifiers) -> {
				throw new AssertionError("unexpected damage");
			}, (packet) -> {
				throw new AssertionError("unexpected settlement");
			}, () -> {
				if (stage != CombatStage.SPECIAL_SUCCESS) {
					throw new AssertionError("canceled stage recorded as a guard");
				}
			});
			check(result.isEmpty() && events.get(events.size() - 1).equals(stage.getId()), "stop at " + stage);
		}
	}

	private static void testSpecialSuccess() {
		for (boolean cancel : List.of(true, false)) {
			TriggerRegistry triggers = new TriggerRegistry(List.of(), (event) -> {
				if (event instanceof RuleEvent.SpecialSuccess success) {
					check(!success.isConsumed(), "successful reaction initially passes through");
					if (cancel) {
						success.setCanceled(true);
					} else {
						success.setConsumed(true);
					}
				}
			});
			Optional<HitReceipt> result = triggers.runHit(CONTEXT, List.of(), () -> {
				return TriggerRegistry.Reaction.SUCCESS;
			}, (modifiers) -> {
				throw new AssertionError("unexpected calculation after reaction");
			}, (packet) -> {
				throw new AssertionError("unexpected resolution after reaction");
			}, () -> {
				check(!cancel, "canceled reaction cannot block");
			});
			check(result.isEmpty(), "cancelled or consumed special reaction");
		}
	}

	// 取消或打断不会消费成功窗口，也不能写入已结束的攻击段
	private static void testPendingGuard() {
		ResourceLocation type = id("perfect");
		for (String mode : List.of("cancel", "interrupt", "accept")) {
			List<String> calls = new ArrayList<>();
			TriggerRegistry.ReactionSource guard = new TriggerRegistry.ReactionSource() {
				@Override
				public boolean isActive() {
					return !calls.contains("interrupt");
				}

				@Override
				public ResourceLocation getType() {
					return type;
				}

				@Override
				public TriggerRegistry.Reaction get() {
					return TriggerRegistry.Reaction.CONSUMED;
				}

				@Override
				public void accepted() {
					calls.add("consume");
				}
			};
			TriggerRegistry registry = new TriggerRegistry(List.of(), (event) -> {
				if (event instanceof RuleEvent.SpecialSuccess success) {
					check(type.equals(success.getReactionType()), "forward reaction type");
					calls.add(mode);
					if (mode.equals("cancel")) {
						success.setCanceled(true);
					}
				}
			});
			Optional<HitReceipt> receipt = registry.runHit(CONTEXT, List.of(), guard, (snapshot) -> {
				throw new AssertionError("unexpected damage calculation");
			}, (damage) -> {
				throw new AssertionError("unexpected settlement");
			}, () -> {
				calls.add("block");
			});
			check(receipt.isEmpty(), "guard has no receipt");
			check(calls.equals(mode.equals("accept") ? List.of(mode, "consume", "block") : List.of(mode)),
					"guard commit order " + mode);
		}
	}

	private static void testBlockRecording() {
		ResourceLocation slash = DamageChannelRegistry.SLASH;
		DamagePacket packet = DamagePacket.of(null, null, List.of(
				new DamageChannelEntry(slash, 1.0F, slash, null, Set.of())), null);
		for (TriggerRegistry.Reaction reaction : TriggerRegistry.Reaction.values()) {
			List<String> calls = new ArrayList<>();
			TriggerRegistry registry = new TriggerRegistry(List.of(), (event) -> {
				if (event instanceof RuleEvent.SpecialSuccess success && reaction == TriggerRegistry.Reaction.SUCCESS) {
					success.setConsumed(true);
				}
			});
			registry.runHit(CONTEXT, List.of(), () -> {
				return reaction;
			}, (snapshot) -> {
				return packet;
			}, (damage) -> {
				calls.add("resolve");
				return receipt(ResolutionOutcome.SETTLED, false);
			}, () -> {
				calls.add("blocked");
			});
			switch (reaction) {
				case BLOCKED:
					check(calls.equals(List.of("blocked", "resolve")), "chip guard");
					break;
				case SUCCESS:
				case CONSUMED:
					check(calls.equals(List.of("blocked")), "final consumption");
					break;
				case EVADED:
					check(calls.isEmpty(), "evade does not block");
					break;
				default:
					check(calls.equals(List.of("resolve")), "unblocked");
			}
		}
	}

	// 削血与完全承接改写均以最终结果决定段记录
	private static void testGuardSettlement() {
		UUID target = UUID.randomUUID();
		AttackSegmentRuntime runtime = new AttackSegmentRuntime(UUID.randomUUID(), KEY);
		ResourceLocation slash = DamageChannelRegistry.SLASH;
		AtomicInteger settlements = new AtomicInteger();
		AtomicInteger posts = new AtomicInteger();
		TriggerRegistry registry = new TriggerRegistry(List.of(), (event) -> {
			if (event instanceof RuleEvent.SpecialSuccess success && success.isConsumed()) {
				success.setConsumed(false);
			}
			if (event.getTrigger().equals(CombatStage.HIT_POST.getId())) {
				posts.incrementAndGet();
			}
		});
		for (int index = 0; index < 2; index++) {
			AttackSegmentHandle handle = runtime.beginNextSegment(index);
			boolean chip = index == 0;
			check(!runtime.isTargetBlocked(handle, target), "new segment resets block");
			Optional<HitReceipt> result = registry.runHit(CONTEXT, List.of(), () -> {
				return chip ? TriggerRegistry.Reaction.BLOCKED : TriggerRegistry.Reaction.CONSUMED;
			}, (snapshot) -> {
				return DamagePacket.of(null, null, List.of(new DamageChannelEntry(slash, 0.0F, slash, null, Set.of())),
						handle.getSegmentToken());
			}, (packet) -> {
				check(TriggerRegistry.isResolvingHit(), "guard active during SC submission");
				settlements.incrementAndGet();
				return DamageResolver.resolve(DamagePipelineRequest.body(packet, target, DamageCalculationInput.baseline(100.0D, 0.0D)));
			}, () -> {
				runtime.markTargetBlocked(handle, target);
			});
			check(!TriggerRegistry.isResolvingHit(), "guard released after settlement");
			check(result.orElseThrow().outcome() == ResolutionOutcome.SETTLED, "zero damage settled");
			check(runtime.isTargetBlocked(handle, target) == chip, "guard after rewrite");
			check(runtime.markTargetResolved(handle, target) != chip, "mutually exclusive segment records");
		}
		check(settlements.get() == 2 && posts.get() == 2, "one SC submission and post per segment");
	}

	private static void testRuleCancellation() {
		ResourceLocation cancel = id("cancel");
		ResourceLocation fail = id("fail");
		EffectRegistry.register(cancel, (event) -> {
			event.setCanceled(true);
		});
		EffectRegistry.register(fail, (event) -> {
			throw new AssertionError("effect ran after cancellation");
		});
		ResourceLocation trigger = CombatStage.HIT_PRE.getId();
		Rule first = new Rule(trigger, 2, Condition.ALWAYS, List.of(EffectRegistry.bind(cancel), EffectRegistry.bind(fail)));
		Rule last = new Rule(trigger, 1, Condition.ALWAYS, List.of(EffectRegistry.bind(fail)));
		TriggerRegistry registry = new TriggerRegistry(List.of(last, first), (event) -> {
			throw new AssertionError("event was already cancelled");
		});
		check(!registry.dispatch(new RuleEvent.Pre(CombatStage.HIT_PRE, CONTEXT, List.of())), "cancel pending rules");
	}

	private static void testForgeCancellation() {
		IEventBus bus = BusBuilder.builder().build();
		// 独立 JVM 无 ModLauncher 转换，先用实例初始化监听表
		new RuleEvent(KEY, CONTEXT).getListenerList();
		RuleEvent.Pre pre = new RuleEvent.Pre(CombatStage.HIT_PRE, CONTEXT, List.of());
		pre.getListenerList();
		AtomicInteger observed = new AtomicInteger();
		bus.addListener(EventPriority.NORMAL, false, RuleEvent.Pre.class, (event) -> {
			observed.incrementAndGet();
			event.setCanceled(true);
		});
		TriggerRegistry registry = new TriggerRegistry(List.of(), bus::post);
		check(!registry.dispatch(pre) && observed.get() == 1, "Forge cancellation");
		expect(IllegalStateException.class, () -> {
			registry.fire(KEY, CONTEXT);
		});
		expect(IllegalStateException.class, () -> {
			Condition.ALWAYS.test(CONTEXT);
		});
	}

	private static ResourceLocation id(String path) {
		return ResourceLocation.fromNamespaceAndPath("test", path);
	}

	private static void expect(Class<? extends RuntimeException> type, Runnable test) {
		try {
			test.run();
		} catch (RuntimeException exception) {
			check(type.isInstance(exception), type.getName());
			return;
		}
		throw new AssertionError("Expected " + type.getName());
	}

	private static void check(boolean value, String description) {
		if (!value) {
			throw new AssertionError(description);
		}
		checks++;
	}
}