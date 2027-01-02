package dev.celestiacraft.motion_value.api.feedback;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import top.matcha.somatics.api.damage.AttackForm;
import top.matcha.somatics.api.damage.ChannelReceipt;
import top.matcha.somatics.api.damage.DamageChannelEntry;
import top.matcha.somatics.api.damage.DamageChannelRegistry;
import top.matcha.somatics.api.damage.DamageFlag;
import top.matcha.somatics.api.damage.DamagePacket;
import top.matcha.somatics.api.damage.DamageResultFlags;
import top.matcha.somatics.api.damage.HitContext;
import top.matcha.somatics.api.damage.HitReceipt;
import top.matcha.somatics.api.damage.ResolutionOutcome;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;

public class FeedbackTest {
	private static int checks;

	public static void main(String[] args) {
		try {
			testWeaknessRule();
			testRegistryAndBindings();
			testPublishFiltering();
			testPublishPayloadAndOrdering();
			testEpochLoginLogoutAndIsolation();
			testBindingResolutionInEngine();
			testImmutabilityAndExceptionSafety();
			testPublicSignatures();
			System.out.println("Feedback checks passed: " + checks);
		} finally {
			WeaknessRuleRegistry.clear();
		}
	}

	private static void testWeaknessRule() {
		WeaknessRuleRegistry.clear();
		WeaknessRule rule = WeaknessRuleRegistry.getDefaultRule();
		check(rule != null && WeaknessRuleRegistry.DEFAULT_ID.equals(rule.getId()), "default rule id");
		check(rule.getThresholdPercent() == 45, "default threshold 45");
		DamageChannelEntry slash = physical(DamageChannelRegistry.SLASH, 20.0F);
		DamageChannelEntry blunt = physical(DamageChannelRegistry.BLUNT, 30.0F);
		Map<ResourceLocation, ChannelReceipt> slash45 = channels(channel(DamageChannelRegistry.SLASH, 20.0F, 45, 12));
		HitReceipt receipt = receipt(ResolutionOutcome.SETTLED, false, 12.0F, null, -1, slash45, Set.of());
		check(rule.evaluate(packet(slash), receipt), "hitzone 45 is weak");
		check(!rule.evaluate(packet(slash), receipt(ResolutionOutcome.SETTLED, false, 12.0F, null, -1,
				channels(channel(DamageChannelRegistry.SLASH, 20.0F, 44, 12)), Set.of())), "hitzone 44 is not weak");
		check(rule.evaluate(packet(slash), receipt(ResolutionOutcome.SETTLED, false, 12.0F, null, -1,
				channels(channel(DamageChannelRegistry.SLASH, 20.0F, 100, 12)), Set.of())), "hitzone 100 is weak");
		DamageChannelEntry fire = new DamageChannelEntry(DamageChannelRegistry.FIRE, 50.0F,
				DamageChannelRegistry.FIRE, DamageChannelRegistry.FIRE, Set.of());
		check(!rule.evaluate(packet(fire), receipt(ResolutionOutcome.SETTLED, false, 12.0F, null, -1,
				channels(channel(DamageChannelRegistry.FIRE, 50.0F, 100, 12)), Set.of())), "elemental only is not weak");
		check(!rule.evaluate(packet(slash), receipt(ResolutionOutcome.SETTLED, false, 0.0F, null, -1,
				channels(channel(DamageChannelRegistry.SLASH, 20.0F, 80, 0, Set.of(DamageFlag.IGNORE_HITZONE))), Set.of())),
				"ignore hitzone receipt channel");
		DamageChannelEntry ignoredEntry = new DamageChannelEntry(DamageChannelRegistry.SLASH, 20.0F,
				DamageChannelRegistry.SLASH, null, Set.of(DamageFlag.IGNORE_HITZONE));
		check(!rule.evaluate(packet(ignoredEntry), receipt), "ignore hitzone packet channel");
		DamageChannelEntry ignoredHigher = new DamageChannelEntry(DamageChannelRegistry.BLUNT, 50.0F,
				DamageChannelRegistry.BLUNT, null, Set.of(DamageFlag.IGNORE_HITZONE));
		Map<ResourceLocation, ChannelReceipt> both = new LinkedHashMap<>();
		both.put(DamageChannelRegistry.SLASH, channel(DamageChannelRegistry.SLASH, 20.0F, 60, 6));
		both.put(DamageChannelRegistry.BLUNT, channel(DamageChannelRegistry.BLUNT, 50.0F, 100, 10));
		check(rule.evaluate(packet(ignoredHigher, slash), receipt(ResolutionOutcome.SETTLED, false, 16.0F,
				null, -1, both, Set.of())), "ignored higher channel does not become primary");
		Map<ResourceLocation, ChannelReceipt> mainFail = new LinkedHashMap<>();
		mainFail.put(DamageChannelRegistry.SLASH, channel(DamageChannelRegistry.SLASH, 20.0F, 100, 6));
		mainFail.put(DamageChannelRegistry.BLUNT, channel(DamageChannelRegistry.BLUNT, 30.0F, 20, 10));
		check(!rule.evaluate(packet(slash, blunt), receipt(ResolutionOutcome.SETTLED, false, 16.0F, null, -1,
				mainFail, Set.of())), "primary channel by highest raw damage fails");
		Map<ResourceLocation, ChannelReceipt> mainPass = new LinkedHashMap<>();
		mainPass.put(DamageChannelRegistry.SLASH, channel(DamageChannelRegistry.SLASH, 20.0F, 20, 6));
		mainPass.put(DamageChannelRegistry.BLUNT, channel(DamageChannelRegistry.BLUNT, 30.0F, 45, 10));
		check(rule.evaluate(packet(slash, blunt), receipt(ResolutionOutcome.SETTLED, false, 16.0F, null, -1,
				mainPass, Set.of())), "primary channel by highest raw damage passes");
		check(!rule.evaluate(packet(slash),
				receipt(ResolutionOutcome.SETTLED, false, 1.0F, null, -1, Map.of(), Set.of())), "missing channel result");
		check(!rule.evaluate(null, receipt), "null packet");
		check(!rule.evaluate(packet(slash), null), "null receipt");
		DamageChannelEntry generic = physical(DamageChannelRegistry.GENERIC_PHYSICAL, 10.0F);
		check(!rule.evaluate(packet(generic), receipt(ResolutionOutcome.SETTLED, false, 1.0F, null, -1,
				channels(channel(DamageChannelRegistry.GENERIC_PHYSICAL, 10.0F, 45, 1)), Set.of())), "generic physical requires explicit rule");
		check(rule.acceptsChannel(DamageChannelRegistry.PROJECTILE), "projectile is a default physical channel");
		WeaknessRule explicit = new WeaknessRule(id("generic"), DamageChannelRegistry.GENERIC_PHYSICAL::equals, 45);
		check(explicit.evaluate(packet(generic), receipt(ResolutionOutcome.SETTLED, false, 1.0F, null, -1,
				channels(channel(DamageChannelRegistry.GENERIC_PHYSICAL, 10.0F, 45, 1)), Set.of())), "custom physical");
		WeaknessRule custom = new WeaknessRule(id("blunt60"), new Predicate<ResourceLocation>() {
			@Override
			public boolean test(ResourceLocation channelId) {
				return DamageChannelRegistry.BLUNT.equals(channelId);
			}
		}, 60);
		Map<ResourceLocation, ChannelReceipt> bluntReceipt = channels(channel(DamageChannelRegistry.BLUNT, 30.0F, 60, 10));
		check(custom.acceptsChannel(DamageChannelRegistry.BLUNT), "custom accepts bluff");
		check(!custom.evaluate(packet(slash), receipt), "custom rejects other channel");
		check(custom.evaluate(packet(blunt), receipt(ResolutionOutcome.SETTLED, false, 10.0F, null, -1,
				bluntReceipt, Set.of())), "custom threshold 60 passes");
		check(!custom.evaluate(packet(blunt), receipt(ResolutionOutcome.SETTLED, false, 10.0F, null, -1,
				channels(channel(DamageChannelRegistry.BLUNT, 30.0F, 59, 10)), Set.of())), "custom threshold 60 fails");
		expectIllegalArgument(new Runnable() {
			@Override
			public void run() {
				new WeaknessRule(id("bad"), new Predicate<ResourceLocation>() {
					@Override
					public boolean test(ResourceLocation channelId) {
						return true;
					}
				}, 101);
			}
		}, "threshold above 100");
	}

	private static void testRegistryAndBindings() {
		WeaknessRuleRegistry.clear();
		WeaknessRule low = new WeaknessRule(id("low"), new Predicate<ResourceLocation>() {
			@Override
			public boolean test(ResourceLocation channelId) {
				return DamageChannelRegistry.SLASH.equals(channelId) || DamageChannelRegistry.BLUNT.equals(channelId);
			}
		}, 60);
		WeaknessRule high = new WeaknessRule(id("slash80"), new Predicate<ResourceLocation>() {
			@Override
			public boolean test(ResourceLocation channelId) {
				return DamageChannelRegistry.SLASH.equals(channelId);
			}
		}, 80);
		WeaknessRuleRegistry.register(low);
		WeaknessRuleRegistry.register(high);
		check(WeaknessRuleRegistry.get(id("low")) == low, "registered rule lookup");
		check(WeaknessRuleRegistry.get(id("missing")) == null, "unknown rule null");
		expectIllegalArgument(new Runnable() {
			@Override
			public void run() {
				WeaknessRuleRegistry.register(low);
			}
		}, "duplicate rule");
		final ResourceLocation weapon = id("weapon");
		final ResourceLocation move = id("move");
		final ResourceLocation skill1 = id("skill1");
		final ResourceLocation skill2 = id("skill2");
		final ResourceLocation styleWeapon = id("style_weapon");
		final ResourceLocation styleMove = id("style_move");
		final ResourceLocation styleSkill1 = id("style_skill1");
		final ResourceLocation styleSkill2 = id("style_skill2");
		WeaknessRuleRegistry.bindWeapon(weapon, low.getId(), styleWeapon);
		WeaknessRuleRegistry.bindMove(move, high.getId(), styleMove);
		WeaknessRuleRegistry.bindSkill(skill1, low.getId(), styleSkill1);
		WeaknessRuleRegistry.bindSkill(skill2, high.getId(), styleSkill2);
		check(WeaknessRuleRegistry.resolveRule(weapon, move, List.of(skill1)) == high, "move priority wins");
		check(styleMove.equals(WeaknessRuleRegistry.resolveStyle(weapon, move, List.of(skill1))), "move style wins");
		check(WeaknessRuleRegistry.resolveRule(weapon, null, List.of(skill1)) == low, "weapon priority wins");
		check(styleWeapon.equals(WeaknessRuleRegistry.resolveStyle(weapon, null, List.of(skill1))), "weapon style");
		check(WeaknessRuleRegistry.resolveRule(null, null, List.of(skill2, skill1)) == high, "skill order respected");
		check(styleSkill2.equals(WeaknessRuleRegistry.resolveStyle(null, null, List.of(skill2, skill1))), "skill style");
		check(WeaknessRuleRegistry.resolveRule(id("other"), null, List.of()) == WeaknessRuleRegistry.getDefaultRule(),
				"default fallback rule");
		check(WeaknessRuleRegistry.resolveStyle(id("other"), null, List.of()) == null, "default style null");
		final ResourceLocation weapon2 = id("weapon2");
		WeaknessRuleRegistry.bindWeaponStyle(weapon2, styleWeapon);
		check(WeaknessRuleRegistry.resolveRule(weapon2, null, List.of()) == WeaknessRuleRegistry.getDefaultRule(),
				"style only keeps default rule");
		WeaknessRuleRegistry.bindWeapon(weapon2, low.getId());
		check(WeaknessRuleRegistry.resolveRule(weapon2, null, List.of()) == low, "rule merge into style binding");
		check(styleWeapon.equals(WeaknessRuleRegistry.resolveStyle(weapon2, null, List.of())), "style retained");
		expectIllegalArgument(new Runnable() {
			@Override
			public void run() {
				WeaknessRuleRegistry.bindMove(move, low.getId());
			}
		}, "duplicate move rule binding");
		expectIllegalArgument(new Runnable() {
			@Override
			public void run() {
				WeaknessRuleRegistry.bindWeaponStyle(weapon, styleSkill1);
			}
		}, "duplicate weapon style binding");
		expectIllegalArgument(new Runnable() {
			@Override
			public void run() {
				WeaknessRuleRegistry.bindSkill(id("bad_skill"), id("missing_rule"));
			}
		}, "unknown rule bind");
		WeaknessRuleRegistry.unregisterMove(move);
		check(WeaknessRuleRegistry.resolveRule(weapon, move, List.of()) == low, "unregister move falls back weapon");
		WeaknessRuleRegistry.unregister(low.getId());
		check(WeaknessRuleRegistry.get(low.getId()) == null, "unregister rule removed");
		check(WeaknessRuleRegistry.resolveRule(weapon, null, List.of(skill1)) == WeaknessRuleRegistry.getDefaultRule(),
				"unregister removes rule bindings");
		check(styleWeapon.equals(WeaknessRuleRegistry.resolveStyle(weapon2, null, List.of())),
				"unregister rule keeps style binding");
		expectIllegalArgument(new Runnable() {
			@Override
			public void run() {
				WeaknessRuleRegistry.unregister(WeaknessRuleRegistry.DEFAULT_ID);
			}
		}, "cannot unregister default");
		WeaknessRuleRegistry.clear();
		check(WeaknessRuleRegistry.get(high.getId()) == null, "clear custom rules");
		check(WeaknessRuleRegistry.resolveStyle(weapon, move, List.of(skill1)) == null, "clear bindings");
		check(WeaknessRuleRegistry.get(WeaknessRuleRegistry.DEFAULT_ID) == WeaknessRuleRegistry.getDefaultRule(),
				"clear restores default");
	}

	private static void testPublishFiltering() {
		FakeHost host = new FakeHost();
		FeedbackEngine<FakeRecipient, FakeTarget> engine = new FeedbackEngine<>(host);
		FakeRecipient recipient = new FakeRecipient();
		engine.login(recipient);
		DamagePacket packet = packet(physical(DamageChannelRegistry.SLASH, 10.0F));
		Map<ResourceLocation, ChannelReceipt> results = channels(channel(DamageChannelRegistry.SLASH, 10.0F, 60, 10));
		for (ResolutionOutcome outcome : ResolutionOutcome.values()) {
			if (outcome == ResolutionOutcome.SETTLED) {
				continue;
			}
			HitReceipt rejected = receipt(outcome, false, 10.0F, null, -1, results, Set.of());
			engine.publish(recipient, id("weapon"), id("move"), host.target, packet, rejected,
					id("motion_value:normal"));
			check(host.sent.isEmpty(), "non-settled filtered: " + outcome);
		}
		HitReceipt invalidated = receipt(ResolutionOutcome.SETTLED, true, 10.0F, null, -1, results, Set.of());
		engine.publish(recipient, null, null, host.target, packet, invalidated, id("motion_value:normal"));
		check(host.sent.isEmpty(), "invalidated receipt filtered");
		engine.publish(null, null, null, host.target, packet, receipt(ResolutionOutcome.SETTLED, false, 10.0F, null,
				-1, results, Set.of()), id("motion_value:normal"));
		check(host.sent.isEmpty(), "null recipient filtered");
		engine.publish(recipient, null, null, null, packet, receipt(ResolutionOutcome.SETTLED, false, 10.0F, null,
				-1, results, Set.of()), id("motion_value:normal"));
		check(host.sent.isEmpty(), "null target filtered");
		engine.publish(recipient, null, null, host.target, packet, null, id("motion_value:normal"));
		check(host.sent.isEmpty(), "null receipt filtered");
		recipient.valid = false;
		engine.publish(recipient, null, null, host.target, packet, receipt(ResolutionOutcome.SETTLED, false, 10.0F,
				null, -1, results, Set.of()), id("motion_value:normal"));
		check(host.sent.isEmpty(), "invalid recipient filtered");
		recipient.valid = true;
		host.throwing = true;
		engine.publish(recipient, null, null, host.target, packet, receipt(ResolutionOutcome.SETTLED, false, 10.0F,
				null, -1, results, Set.of()), id("motion_value:normal"));
		check(host.sent.isEmpty(), "send failure swallowed");
		host.throwing = false;
		HitReceipt zero = receipt(ResolutionOutcome.SETTLED, false, 0.0F, null, -1,
				channels(channel(DamageChannelRegistry.SLASH, 10.0F, 60, 0)), Set.of(DamageResultFlags.ZERO_DAMAGE));
		engine.publish(recipient, null, null, host.target, packet, zero, id("motion_value:normal"));
		check(host.sent.size() == 1, "zero damage still sent");
		HitFeedback feedback = host.sent.get(0).feedback;
		check(feedback.getFinalDamage() == 0.0F, "zero final damage kept");
		check(feedback.getFlags().contains(DamageResultFlags.ZERO_DAMAGE), "zero damage flag kept");
		check(feedback.getSequence() == 2L, "failed attempt consumed first sequence");
	}

	private static void testPublishPayloadAndOrdering() {
		WeaknessRuleRegistry.clear();
		FakeHost host = new FakeHost();
		FeedbackEngine<FakeRecipient, FakeTarget> engine = new FeedbackEngine<>(host);
		FakeRecipient recipient = new FakeRecipient();
		engine.login(recipient);
		ResourceLocation style = id("style_custom");
		ResourceLocation weapon = id("weapon_x");
		WeaknessRuleRegistry.bindWeaponStyle(weapon, style);
		Vec3 hit = new Vec3(0.25D, 1.5D, -3.0D);
		DamageChannelEntry slash = physical(DamageChannelRegistry.SLASH, 20.0F);
		DamageChannelEntry blunt = physical(DamageChannelRegistry.BLUNT, 10.0F);
		HitContext context = new HitContext(hit, Vec3.ZERO, 2.0F, 0.0F);
		DamagePacket packet = new DamagePacket(null, null, List.of(slash, blunt), null, Map.of(), context, null,
				new Object(), AttackForm.MELEE, Set.of());
		Map<ResourceLocation, ChannelReceipt> results = new LinkedHashMap<>();
		results.put(id("b_channel"), channel(id("b_channel"), 5.0F, 10, 2));
		results.put(id("a_channel"), channel(id("a_channel"), 20.0F, 75, 5));
		results.put(DamageChannelRegistry.SLASH, channel(DamageChannelRegistry.SLASH, 20.0F, 75, 5));
		HitReceipt receipt = receipt(ResolutionOutcome.SETTLED, false, 7.5F, id("head"), 2, results,
				Set.of(DamageResultFlags.SHIELD_BYPASSED), true, true, true, false);
		engine.publish(recipient, weapon, null, host.target, packet, receipt, id("motion_value:boosted_critical"));
		check(host.sent.size() == 1, "valid feedback sent");
		HitFeedback feedback = host.sent.get(0).feedback;
		check(feedback.getEpoch() == 1L, "first epoch positive one");
		check(feedback.getSequence() == 1L, "first sequence one");
		check(feedback.getTargetEntityId() == host.target.entityId, "target entity id");
		check(id("head").equals(feedback.getPartId()), "part id kept");
		check(feedback.getBoxIndex() == 2, "box index kept");
		check(feedback.getHitPosition().equals(hit), "hit context position used");
		check(Float.floatToIntBits(feedback.getFinalDamage()) == Float.floatToIntBits(7.5F), "float damage exact");
		check(id("motion_value:boosted_critical").equals(feedback.getCriticalKind()), "critical kind kept");
		check(feedback.isWeakPoint(), "weak point from slash hitzone 75");
		check(style.equals(feedback.getStyleId()), "style binding resolved");
		check(feedback.getChannels().size() == 3, "channels copied");
		check(id("a_channel").equals(feedback.getChannels().get(0).getChannelId()), "channels sorted first");
		check(id("b_channel").equals(feedback.getChannels().get(1).getChannelId()), "channels sorted second");
		check(feedback.getChannels().get(0).getFinalDamage() == 5, "channel damage int kept");
		check(feedback.getChannels().get(1).getFinalDamage() == 2, "channel damage int second");
		check(feedback.getFlags().contains(DamageResultFlags.SHIELDED), "shielded flag");
		check(feedback.getFlags().contains(DamageResultFlags.SHIELD_BROKEN), "shield broken flag");
		check(feedback.getFlags().contains(DamageResultFlags.DEFLECTED), "deflected flag");
		check(feedback.getFlags().contains(DamageResultFlags.SHIELD_BYPASSED), "receipt flag kept");
		check(!feedback.getFlags().isEmpty(), "flags non-empty for special receipt");
		engine.publish(recipient, weapon, null, host.target, packet, receipt, id("motion_value:boosted_critical"));
		check(host.sent.get(1).feedback.getSequence() == 2L, "same tick second sequence");
		engine.publish(recipient, id("weapon_other"), null, host.target, packet(slash, blunt),
				receipt(ResolutionOutcome.SETTLED, false, 1.25F, null, -1,
						channels(channel(DamageChannelRegistry.SLASH, 20.0F, 75, 1)), Set.of()),
				id("motion_value:normal"));
		HitFeedback fractional = host.sent.get(2).feedback;
		check(Float.floatToIntBits(fractional.getFinalDamage()) == Float.floatToIntBits(1.25F), "1.25F exact");
		check(fractional.getHitPosition().equals(host.target.position), "fallback target position when packet lacks context");
		check(fractional.getPartId() == null, "nullable part id");
		check(fractional.getStyleId() == null, "nullable style id");
		check(fractional.getCriticalKind().equals(id("motion_value:normal")), "normal critical kind");
		check(fractional.isWeakPoint(), "weak point computed without context");
		check(host.sent.size() == 3, "no duplicate filtering");
	}

	private static void testEpochLoginLogoutAndIsolation() {
		FakeHost host = new FakeHost();
		FeedbackEngine<FakeRecipient, FakeTarget> engine = new FeedbackEngine<>(host);
		FakeRecipient first = new FakeRecipient();
		FakeRecipient second = new FakeRecipient();
		FakeTarget target = host.target;
		DamagePacket packet = packet(physical(DamageChannelRegistry.SLASH, 5.0F));
		HitReceipt receipt = receipt(ResolutionOutcome.SETTLED, false, 3.0F, null, -1,
				channels(channel(DamageChannelRegistry.SLASH, 5.0F, 50, 3)), Set.of());
		engine.publish(first, null, null, target, packet, receipt, id("motion_value:normal"));
		engine.publish(second, null, null, target, packet, receipt, id("motion_value:normal"));
		check(host.sent.get(0).feedback.getEpoch() == 1L, "auto first epoch one");
		check(host.sent.get(1).feedback.getEpoch() == 2L, "second player distinct epoch");
		check(host.sent.get(0).feedback.getSequence() == 1L, "first player seq one");
		check(host.sent.get(1).feedback.getSequence() == 1L, "second player seq one");
		engine.login(first);
		engine.publish(first, null, null, target, packet, receipt, id("motion_value:normal"));
		long reLoginEpoch = host.sent.get(2).feedback.getEpoch();
		check(reLoginEpoch == 3L, "login allocates next positive epoch");
		check(host.sent.get(2).feedback.getSequence() == 1L, "login resets sequence");
		engine.logout(first);
		engine.publish(first, null, null, target, packet, receipt, id("motion_value:normal"));
		check(host.sent.get(3).feedback.getEpoch() == 4L, "publish after logout new epoch");
		check(host.sent.get(3).feedback.getSequence() == 1L, "sequence reset after logout");
		engine.login(first);
		engine.publish(first, null, null, target, packet, receipt, id("motion_value:normal"));
		check(host.sent.get(4).feedback.getEpoch() == 5L, "relogin epoch strictly increases");
		engine.clearAll();
		engine.publish(first, null, null, target, packet, receipt, id("motion_value:normal"));
		check(host.sent.get(5).feedback.getEpoch() == 6L, "clearAll keeps monotonic epoch");
	}

	private static void testBindingResolutionInEngine() {
		WeaknessRuleRegistry.clear();
		FakeHost host = new FakeHost();
		FeedbackEngine<FakeRecipient, FakeTarget> engine = new FeedbackEngine<>(host);
		FakeRecipient recipient = new FakeRecipient();
		engine.login(recipient);
		ResourceLocation slash = DamageChannelRegistry.SLASH;
		DamagePacket packet = packet(physical(slash, 10.0F));
		HitReceipt receipt = receipt(ResolutionOutcome.SETTLED, false, 5.0F, null, -1,
				channels(channel(slash, 10.0F, 60, 5)), Set.of());
		WeaknessRule hard = new WeaknessRule(id("slash90"), new Predicate<ResourceLocation>() {
			@Override
			public boolean test(ResourceLocation channelId) {
				return DamageChannelRegistry.SLASH.equals(channelId);
			}
		}, 90);
		WeaknessRuleRegistry.register(hard);
		WeaknessRuleRegistry.bindMove(id("move_custom"), hard.getId(), id("move_style"));
		engine.publish(recipient, id("weapon"), id("move_custom"), host.target, packet, receipt,
				id("motion_value:normal"));
		HitFeedback moveFeedback = host.sent.get(0).feedback;
		check(!moveFeedback.isWeakPoint(), "bound move rule threshold 90 rejects hitzone 60");
		check(id("move_style").equals(moveFeedback.getStyleId()), "bound move style used");
		WeaknessRuleRegistry.bindSkill(id("skill_test"), hard.getId(), id("skill_style"));
		recipient.skills.add(id("skill_test"));
		engine.publish(recipient, id("weapon_other"), null, host.target, packet, receipt,
				id("motion_value:normal"));
		HitFeedback skillFeedback = host.sent.get(1).feedback;
		check(!skillFeedback.isWeakPoint(), "active skill rule used");
		check(id("skill_style").equals(skillFeedback.getStyleId()), "active skill style used");
		recipient.skills.clear();
		engine.publish(recipient, id("weapon_other"), null, host.target, packet, receipt,
				id("motion_value:normal"));
		HitFeedback defaultFeedback = host.sent.get(2).feedback;
		check(defaultFeedback.isWeakPoint(), "default rule used without active skill");
		check(defaultFeedback.getStyleId() == null, "no style without active skill");
		WeaknessRuleRegistry.clear();
	}

	private static void testImmutabilityAndExceptionSafety() {
		WeaknessRuleRegistry.clear();
		List<HitFeedback.Channel> channels = new ArrayList<>();
		channels.add(new HitFeedback.Channel(id("a"), 2));
		Set<ResourceLocation> flags = new LinkedHashSet<>();
		flags.add(DamageResultFlags.SHIELDED);
		HitFeedback feedback = new HitFeedback(1L, 2L, 3, id("part"), 4, new Vec3(1.0D, 2.0D, 3.0D), 1.25F,
				id("motion_value:normal"), true, id("style"), channels, flags);
		channels.add(new HitFeedback.Channel(id("b"), 3));
		flags.add(DamageResultFlags.DEFLECTED);
		check(feedback.getChannels().size() == 1, "channels defensive copy");
		check(feedback.getFlags().size() == 1, "flags defensive copy");
		boolean unmodifiable = false;
		try {
			feedback.getChannels().add(new HitFeedback.Channel(id("c"), 1));
		} catch (UnsupportedOperationException exception) {
			unmodifiable = true;
		}
		check(unmodifiable, "channels unmodifiable");
		unmodifiable = false;
		try {
			feedback.getFlags().add(DamageResultFlags.ZERO_DAMAGE);
		} catch (UnsupportedOperationException exception) {
			unmodifiable = true;
		}
		check(unmodifiable, "flags unmodifiable");
		expectIllegalArgument(new Runnable() {
			@Override
			public void run() {
				new HitFeedback(1L, 1L, 1, null, -1, Vec3.ZERO, -0.5F, id("motion_value:normal"), false, null,
						List.of(), Set.of());
			}
		}, "negative float damage rejected");
		expectIllegalArgument(new Runnable() {
			@Override
			public void run() {
				new HitFeedback(1L, 1L, 1, null, -1, Vec3.ZERO, Float.NaN, id("motion_value:normal"), false, null,
						List.of(), Set.of());
			}
		}, "NaN float damage rejected");
		FakeHost host = new FakeHost();
		FeedbackEngine<FakeRecipient, FakeTarget> engine = new FeedbackEngine<>(host);
		FakeRecipient recipient = new FakeRecipient();
		engine.login(recipient);
		WeaknessRule broken = new WeaknessRule(id("broken"), new Predicate<ResourceLocation>() {
			@Override
			public boolean test(ResourceLocation channelId) {
				throw new IllegalStateException("predicate boom");
			}
		}, 45);
		WeaknessRuleRegistry.register(broken);
		WeaknessRuleRegistry.bindWeapon(id("broken_weapon"), broken.getId());
		DamagePacket packet = packet(physical(DamageChannelRegistry.SLASH, 10.0F));
		HitReceipt receipt = receipt(ResolutionOutcome.SETTLED, false, 4.0F, null, -1,
				channels(channel(DamageChannelRegistry.SLASH, 10.0F, 60, 4)), Set.of());
		engine.publish(recipient, id("broken_weapon"), null, host.target, packet, receipt,
				id("motion_value:normal"));
		check(host.sent.size() == 1 && host.sent.get(0).feedback.isWeakPoint(),
				"broken custom rule falls back to default");
		engine.publish(recipient, id("broken_weapon"), null, host.target, packet, receipt, null);
		check(id("motion_value:normal").equals(host.sent.get(1).feedback.getCriticalKind()),
				"null critical kind falls back normal");
		WeaknessRuleRegistry.clear();
	}

	private static void testPublicSignatures() {
		try {
			Method publish = FeedbackService.class.getMethod("publish", net.minecraft.server.level.ServerPlayer.class,
					ResourceLocation.class, ResourceLocation.class, net.minecraft.world.entity.LivingEntity.class,
					DamagePacket.class, HitReceipt.class, ResourceLocation.class);
			check(Modifier.isStatic(publish.getModifiers()) && Modifier.isPublic(publish.getModifiers()),
					"publish signature static public");
			check(publish.getReturnType() == void.class, "publish returns void");
			check(FeedbackNetworkRegisterBridge.exists(), "FeedbackNetwork.register exists");
		} catch (NoSuchMethodException exception) {
			throw new AssertionError("Missing feedback API signature", exception);
		}
	}

	private static DamageChannelEntry physical(ResourceLocation channel, float raw) {
		return new DamageChannelEntry(channel, raw, channel, null, Set.of());
	}

	private static DamagePacket packet(DamageChannelEntry... entries) {
		return DamagePacket.of(null, null, List.of(entries), new Object());
	}

	private static ChannelReceipt channel(ResourceLocation id, float raw, int hitzone, int finalDamage) {
		return channel(id, raw, hitzone, finalDamage, Set.of());
	}

	private static ChannelReceipt channel(ResourceLocation id, float raw, int hitzone, int finalDamage,
			Set<DamageFlag> flags) {
		return new ChannelReceipt(id, raw, flags, hitzone, 0.0F, 0.0F, 0.0F, 0.0F, finalDamage);
	}

	private static Map<ResourceLocation, ChannelReceipt> channels(ChannelReceipt... entries) {
		Map<ResourceLocation, ChannelReceipt> map = new LinkedHashMap<>();
		for (ChannelReceipt entry : entries) {
			map.put(entry.channelId(), entry);
		}
		return map;
	}

	private static HitReceipt receipt(ResolutionOutcome outcome, boolean invalidated, float finalDamage,
			ResourceLocation partId, int boxIndex, Map<ResourceLocation, ChannelReceipt> channels,
			Set<ResourceLocation> flags, boolean shieldHit, boolean shieldBroken, boolean deflected,
			boolean projectileDeflected) {
		return new HitReceipt(outcome, finalDamage, 0.0F, invalidated, partId, boxIndex, Set.of(), -1, -1,
				false, false, deflected, null, channels, null, null, false, projectileDeflected, null,
				shieldHit, 0.0D, 0.0D, 0.0D, shieldBroken, Map.of(), Set.of(), flags);
	}

	private static HitReceipt receipt(ResolutionOutcome outcome, boolean invalidated, float finalDamage,
			ResourceLocation partId, int boxIndex, Map<ResourceLocation, ChannelReceipt> channels,
			Set<ResourceLocation> flags) {
		return receipt(outcome, invalidated, finalDamage, partId, boxIndex, channels, flags, false, false,
				false, false);
	}

	private static ResourceLocation id(String path) {
		ResourceLocation parsed = ResourceLocation.tryParse(path);
		if (parsed != null) {
			return parsed;
		}
		return ResourceLocation.fromNamespaceAndPath("test", path);
	}

	private static void expectIllegalArgument(Runnable action, String label) {
		try {
			action.run();
		} catch (IllegalArgumentException exception) {
			checks++;
			return;
		}
		throw new AssertionError("Expected IllegalArgumentException: " + label);
	}

	private static void check(boolean ok, String label) {
		if (!ok) {
			throw new AssertionError(label);
		}
		checks++;
	}

	private static class FakeRecipient {
		private final UUID uuid = UUID.randomUUID();
		private boolean valid = true;
		private final List<ResourceLocation> skills = new ArrayList<>();
	}

	private static class FakeTarget {
		private int entityId = 42;
		private Vec3 position = new Vec3(1.0D, 2.0D, 3.0D);
	}

	private static class Sent {
		private final FakeRecipient recipient;
		private final HitFeedback feedback;

		// 保存一次发送记录
		private Sent(FakeRecipient recipient, HitFeedback feedback) {
			this.recipient = recipient;
			this.feedback = feedback;
		}
	}

	private static class FakeHost implements FeedbackEngine.Host<FakeRecipient, FakeTarget> {
		private final List<Sent> sent = new ArrayList<>();
		private final FakeTarget target = new FakeTarget();
		private boolean throwing;

		@Override
		public UUID id(FakeRecipient recipient) {
			return recipient.uuid;
		}

		@Override
		public boolean recipientValid(FakeRecipient recipient) {
			return recipient.valid;
		}

		@Override
		public Collection<ResourceLocation> activeSkills(FakeRecipient recipient) {
			return recipient.skills;
		}

		@Override
		public int entityId(FakeTarget target) {
			return target.entityId;
		}

		@Override
		public Vec3 targetPosition(FakeTarget target) {
			return target.position;
		}

		@Override
		public void send(FakeRecipient recipient, HitFeedback feedback) {
			if (throwing) {
				throw new IllegalStateException("send boom");
			}
			sent.add(new Sent(recipient, feedback));
		}
	}

	private static class FeedbackNetworkRegisterBridge {
		// 反射检查网络注册入口存在
		private static boolean exists() {
			try {
				Method register = dev.celestiacraft.motion_value.common.network.FeedbackNetwork.class
						.getMethod("register");
				return Modifier.isStatic(register.getModifiers()) && Modifier.isPublic(register.getModifiers());
			} catch (NoSuchMethodException exception) {
				return false;
			}
		}
	}
}