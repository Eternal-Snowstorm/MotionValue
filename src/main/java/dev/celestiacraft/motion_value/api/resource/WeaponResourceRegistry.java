package dev.celestiacraft.motion_value.api.resource;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.registries.ForgeRegistries;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

public class WeaponResourceRegistry {
	private static final Map<ResourceLocation, WeaponResourceDefinition> DEFINITIONS = new ConcurrentHashMap<>();
	private static final Map<ResourceLocation, WeaponResourceProfile> PROFILES = new ConcurrentHashMap<>();
	private static final Map<ResourceLocation, MelodyEffect> EFFECTS = new ConcurrentHashMap<>();
	private static final Map<ResourceLocation, SequenceInsertRule> INSERT_RULES = new ConcurrentHashMap<>();

	private WeaponResourceRegistry() {
	}

	// 注册按 id 引用的旋律效果处理器
	public static synchronized void registerMelodyEffect(ResourceLocation id, MelodyEffect effect) {
		Objects.requireNonNull(id, "id");
		Objects.requireNonNull(effect, "effect");
		if (EFFECTS.putIfAbsent(id, effect) != null) {
			throw new IllegalArgumentException("Duplicate melody effect: " + id);
		}
	}

	// 注册按 id 引用的奏击插入规则
	public static synchronized void registerInsertRule(ResourceLocation id, SequenceInsertRule rule) {
		Objects.requireNonNull(id, "id");
		Objects.requireNonNull(rule, "rule");
		if (INSERT_RULES.putIfAbsent(id, rule) != null) {
			throw new IllegalArgumentException("Duplicate sequence insert rule: " + id);
		}
	}

	// 校验依赖与效果引用后注册资源定义
	public static synchronized void register(WeaponResourceDefinition definition) {
		Objects.requireNonNull(definition, "definition");
		ResourceLocation id = definition.getId();
		if (DEFINITIONS.containsKey(id)) {
			throw new IllegalArgumentException("Duplicate weapon resource: " + id);
		}
		for (ResourceLocation dependency : definition.getDependencies()) {
			if (!DEFINITIONS.containsKey(dependency)) {
				throw new IllegalArgumentException("Unknown resource dependency: " + dependency);
			}
		}
		validateSequenceReferences(definition.getSequence());
		DEFINITIONS.put(id, definition);
	}

	private static void validateSequenceReferences(@Nullable SequenceDefinition sequence) {
		if (sequence == null) {
			return;
		}
		for (MelodyDefinition melody : sequence.getMelodies()) {
			for (ResourceLocation effectId : melody.getEffectIds()) {
				if (!EFFECTS.containsKey(effectId)) {
					throw new IllegalArgumentException("Unknown melody effect: " + effectId);
				}
			}
		}
		for (ResourceLocation ruleId : sequence.getInsertRuleIds()) {
			if (!INSERT_RULES.containsKey(ruleId)) {
				throw new IllegalArgumentException("Unknown sequence insert rule: " + ruleId);
			}
		}
	}

	public static @Nullable WeaponResourceDefinition getDefinition(ResourceLocation id) {
		if (id == null) {
			return null;
		}
		return DEFINITIONS.get(id);
	}

	public static @Nullable WeaponResourceProfile getProfile(ResourceLocation weaponId) {
		if (weaponId == null) {
			return null;
		}
		return PROFILES.get(weaponId);
	}

	public static @Nullable WeaponResourceProfile getProfile(Item item) {
		if (item == null) {
			return null;
		}
		ResourceLocation id = ForgeRegistries.ITEMS.getKey(item);
		if (id == null) {
			return null;
		}
		return getProfile(id);
	}

	public static @Nullable WeaponResourceProfile getProfile(ItemStack stack) {
		if (stack == null || stack.isEmpty()) {
			return null;
		}
		return getProfile(stack.getItem());
	}

	// 一个物品只绑定一份不可变资源档案
	public static synchronized void bind(ResourceLocation weaponId, WeaponResourceProfile profile) {
		Objects.requireNonNull(weaponId, "weaponId");
		Objects.requireNonNull(profile, "profile");
		if (!weaponId.equals(profile.getWeaponId())) {
			throw new IllegalArgumentException("Profile weapon does not match binding: " + weaponId);
		}
		if (PROFILES.putIfAbsent(weaponId, profile) != null) {
			throw new IllegalArgumentException("Duplicate weapon resource profile: " + weaponId);
		}
	}

	public static void bind(Item item, WeaponResourceProfile profile) {
		bind(itemId(item), profile);
	}

	static ResourceLocation itemId(Item item) {
		Objects.requireNonNull(item, "item");
		ResourceLocation id = ForgeRegistries.ITEMS.getKey(item);
		if (id == null) {
			throw new IllegalArgumentException("Unregistered weapon item");
		}
		return id;
	}

	static MelodyEffect getMelodyEffect(ResourceLocation id) {
		MelodyEffect effect = EFFECTS.get(id);
		if (effect == null) {
			throw new IllegalStateException("Missing melody effect: " + id);
		}
		return effect;
	}

	static SequenceInsertRule getInsertRule(ResourceLocation id) {
		SequenceInsertRule rule = INSERT_RULES.get(id);
		if (rule == null) {
			throw new IllegalStateException("Missing sequence insert rule: " + id);
		}
		return rule;
	}

	// 校验依赖与配置, 按依赖顺序建立档案绑定
	static synchronized WeaponResourceProfile createProfile(ResourceLocation weaponId,
			Map<ResourceLocation, WeaponResourceProfile.BindingBuilder> raw) {
		Objects.requireNonNull(weaponId, "weaponId");
		for (ResourceLocation resourceId : raw.keySet()) {
			WeaponResourceDefinition definition = DEFINITIONS.get(resourceId);
			if (definition == null) {
				throw new IllegalArgumentException("Unknown weapon resource: " + resourceId);
			}
			for (ResourceLocation dependency : definition.getDependencies()) {
				if (!raw.containsKey(dependency)) {
					throw new IllegalArgumentException("Profile " + weaponId + " is missing dependency "
							+ dependency + " for " + resourceId);
				}
			}
		}
		List<ResourceLocation> ordered = topoOrder(raw);
		Map<ResourceLocation, WeaponResourceProfile.Binding> resolved = new LinkedHashMap<>();
		for (ResourceLocation resourceId : ordered) {
			WeaponResourceDefinition definition = DEFINITIONS.get(resourceId);
			WeaponResourceProfile.BindingBuilder builder = raw.get(resourceId);
			validateBinding(definition, builder);
			resolved.put(resourceId, builder.build());
		}
		return new WeaponResourceProfile(weaponId, resolved);
	}

	private static List<ResourceLocation> topoOrder(Map<ResourceLocation, WeaponResourceProfile.BindingBuilder> raw) {
		List<ResourceLocation> ordered = new ArrayList<>();
		Set<ResourceLocation> visiting = new HashSet<>();
		Set<ResourceLocation> visited = new HashSet<>();
		for (ResourceLocation id : raw.keySet()) {
			visit(id, raw, ordered, visiting, visited);
		}
		return ordered;
	}

	private static void visit(ResourceLocation id, Map<ResourceLocation, WeaponResourceProfile.BindingBuilder> raw,
			List<ResourceLocation> ordered, Set<ResourceLocation> visiting, Set<ResourceLocation> visited) {
		if (visited.contains(id)) {
			return;
		}
		if (!visiting.add(id)) {
			throw new IllegalArgumentException("Cyclic weapon resource dependency: " + id);
		}
		WeaponResourceDefinition definition = DEFINITIONS.get(id);
		for (ResourceLocation dependency : definition.getDependencies()) {
			if (raw.containsKey(dependency)) {
				visit(dependency, raw, ordered, visiting, visited);
			}
		}
		visiting.remove(id);
		visited.add(id);
		ordered.add(id);
	}

	private static void validateBinding(WeaponResourceDefinition definition,
			WeaponResourceProfile.BindingBuilder binding) {
		if (binding.meterInitial != null) {
			if (definition.getMeter() == null) {
				throw new IllegalArgumentException("Resource " + definition.getId() + " has no meter view");
			}
			MeterDefinition meter = definition.getMeter();
			if (binding.meterInitial < meter.getMin() || binding.meterInitial > meter.getMax()) {
				throw new IllegalArgumentException("Meter initial out of range for " + definition.getId());
			}
		}
		if (binding.loadout != null) {
			if (definition.getLoadout() == null) {
				throw new IllegalArgumentException("Resource " + definition.getId() + " has no loadout view");
			}
			validateLoadout(definition, binding.loadout);
		}
		if (definition.getSequence() != null) {
			WeaponResourceProfile.SequenceProfile profile = binding.sequence == null
					? SequenceProfileDefaults.DEFAULT : binding.sequence;
			validateSequence(definition, profile);
		} else if (binding.sequence != null) {
			throw new IllegalArgumentException("Resource " + definition.getId() + " has no sequence view");
		}
	}

	private static void validateLoadout(WeaponResourceDefinition definition,
			WeaponResourceProfile.LoadoutProfile profile) {
		LoadoutDefinition loadout = definition.getLoadout();
		for (Map.Entry<ResourceLocation, Integer> entry : profile.getCapacities().entrySet()) {
			if (loadout.getOption(entry.getKey()) == null) {
				throw new IllegalArgumentException("Unknown loadout option " + entry.getKey()
						+ " for " + definition.getId());
			}
			if (entry.getValue() <= 0) {
				throw new IllegalArgumentException("Loadout capacity must be positive");
			}
		}
		ResourceLocation initial = profile.getInitialOption();
		if (initial != null) {
			if (loadout.getOption(initial) == null || !profile.getCapacities().containsKey(initial)) {
				throw new IllegalArgumentException("Initial loadout option is not available: " + initial);
			}
			if (profile.getInitialLoaded() > profile.getCapacities().get(initial)) {
				throw new IllegalArgumentException("Initial loadout amount exceeds capacity");
			}
		}
	}

	private static void validateSequence(WeaponResourceDefinition definition,
			WeaponResourceProfile.SequenceProfile profile) {
		SequenceDefinition sequence = definition.getSequence();
		List<ResourceLocation> notes = profile.getNotes() == null ? sequence.getNoteIds() : profile.getNotes();
		List<ResourceLocation> melodies = profile.getMelodies() == null
				? sequence.getMelodyIds() : profile.getMelodies();
		for (ResourceLocation noteId : notes) {
			if (sequence.getNote(noteId) == null) {
				throw new IllegalArgumentException("Unknown note " + noteId + " for " + definition.getId());
			}
		}
		for (ResourceLocation melodyId : melodies) {
			MelodyDefinition melody = sequence.getMelody(melodyId);
			if (melody == null) {
				throw new IllegalArgumentException("Unknown melody " + melodyId + " for " + definition.getId());
			}
			for (ResourceLocation noteId : melody.getPattern()) {
				if (!notes.contains(noteId)) {
					throw new IllegalArgumentException("Melody " + melodyId + " needs unavailable note " + noteId);
				}
			}
			if (melody.getNotes().size() > profile.getQueueLimit()) {
				throw new IllegalArgumentException("Melody " + melodyId + " exceeds sequence queue limit");
			}
		}
	}

	static class SequenceProfileDefaults {
		static final WeaponResourceProfile.SequenceProfile DEFAULT = WeaponResourceProfile.SequenceProfile.builder().build();
	}
}