package dev.celestiacraft.motion_value.api.move;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.Item;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Consumer;

public class MoveRegistry {
	public static final MoveRegistry INSTANCE = new MoveRegistry();

	private final Map<ResourceLocation, JsonObject> attackers = new LinkedHashMap<>();
	private final Map<ResourceLocation, JsonObject> moves = new LinkedHashMap<>();
	private volatile Snapshot current = new Snapshot(Map.of(), Map.of());

	MoveRegistry() {
	}

	public synchronized void registerAttacker(ResourceLocation id, JsonObject definition) {
		register(attackers, id, definition);
	}

	public synchronized void registerMove(ResourceLocation id, JsonObject definition) {
		register(moves, id, definition);
	}

	private static void register(Map<ResourceLocation, JsonObject> entries, ResourceLocation id, JsonObject definition) {
		Objects.requireNonNull(id, "id");
		if (entries.putIfAbsent(id, definition.deepCopy()) != null) {
			throw new IllegalArgumentException("Duplicate code definition: " + id);
		}
	}

	public Snapshot snapshot() {
		return current;
	}

	// 两类定义一次发布，读者不会看到只更新了攻击者的中间状态
	public synchronized void reload(Map<ResourceLocation, JsonElement> packAttackers,
			Map<ResourceLocation, JsonElement> packMoves, Consumer<String> error) {
		Objects.requireNonNull(error, "error");
		Map<ResourceLocation, AttackerDefinition> owners = new LinkedHashMap<>();
		loadAttackers(attackers, owners, error);
		loadAttackers(packAttackers, owners, error);
		Map<ResourceLocation, MoveDefinition> defaults = new LinkedHashMap<>();
		loadMoves(moves, owners, defaults, error);
		Map<ResourceLocation, MoveDefinition> selected = new LinkedHashMap<>(defaults);
		loadMoves(packMoves, owners, selected, error);
		validateBranches(selected, defaults, error);
		current = new Snapshot(owners, selected);
	}

	private static void loadAttackers(Map<ResourceLocation, ? extends JsonElement> input,
			Map<ResourceLocation, AttackerDefinition> owners, Consumer<String> error) {
		for (ResourceLocation id : input.keySet()) {
			try {
				owners.put(id, new AttackerDefinition(id, MoveJson.object(input.get(id), "attacker")));
			} catch (RuntimeException exception) {
				error.accept("attacker " + id + ": " + exception.getMessage());
			}
		}
	}

	private static void loadMoves(Map<ResourceLocation, ? extends JsonElement> input,
			Map<ResourceLocation, AttackerDefinition> owners, Map<ResourceLocation, MoveDefinition> output, Consumer<String> error) {
		for (ResourceLocation id : input.keySet()) {
			try {
				JsonObject data = MoveJson.object(input.get(id), "move");
				ResourceLocation ownerId = MoveJson.id(data, "attacker");
				AttackerDefinition owner = owners.get(ownerId);
				if (owner == null) {
					throw new IllegalArgumentException("Unknown attacker: " + ownerId);
				}
				output.put(id, new MoveDefinition(id, owner, data));
			} catch (RuntimeException exception) {
				error.accept("move " + id + ": " + exception.getMessage());
			}
		}
	}

	// 先加载全部招式以允许循环派生，再逐轮剔除失效引用
	private static void validateBranches(Map<ResourceLocation, MoveDefinition> selected,
			Map<ResourceLocation, MoveDefinition> defaults, Consumer<String> error) {
		List<ResourceLocation> ids = selected.keySet().stream().sorted().toList();
		while (true) {
			Map<ResourceLocation, ResourceLocation> broken = new LinkedHashMap<>();
			Map<ResourceLocation, ResourceLocation> pending = new LinkedHashMap<>();
			for (ResourceLocation id : ids) {
				MoveDefinition move = selected.get(id);
				if (move == null) {
					continue;
				}
				for (ResourceLocation targetId : move.branchTargets()) {
					MoveDefinition target = selected.get(targetId);
					if (target != null && target.getAttacker() == move.getAttacker()) {
						continue;
					}
					// 目标覆盖仍可能回退，先处理没有兼容候选的错误
					MoveDefinition original = defaults.get(targetId);
					if (target != null && original != null && original.getAttacker() == move.getAttacker()) {
						pending.put(id, targetId);
						continue;
					}
					broken.put(id, targetId);
					break;
				}
			}
			if (broken.isEmpty()) {
				if (pending.isEmpty()) {
					return;
				}
				// 沿派生链先裁掉末端冲突，避免误删能随目标回退恢复的上游
				ResourceLocation conflict = pending.keySet().iterator().next();
				Set<ResourceLocation> visited = new HashSet<>();
				while (visited.add(conflict) && pending.containsKey(pending.get(conflict))) {
					conflict = pending.get(conflict);
				}
				broken.put(conflict, pending.get(conflict));
			}
			for (ResourceLocation id : broken.keySet()) {
				error.accept("move " + id + ": missing or foreign branch " + broken.get(id));
				MoveDefinition fallback = defaults.get(id);
				if (fallback != null && fallback != selected.get(id)) {
					selected.put(id, fallback);
				} else {
					selected.remove(id);
				}
			}
		}
	}

	public static class Snapshot {
		private final Map<ResourceLocation, AttackerDefinition> attackers;
		private final Map<ResourceLocation, MoveDefinition> moves;
		private final Map<ResourceLocation, List<MoveDefinition>> byAttacker;

		private Snapshot(Map<ResourceLocation, AttackerDefinition> attackers, Map<ResourceLocation, MoveDefinition> moves) {
			this.attackers = Map.copyOf(attackers);
			this.moves = Map.copyOf(moves);
			Map<ResourceLocation, List<MoveDefinition>> groups = new HashMap<>();
			for (MoveDefinition move : moves.values()) {
				groups.computeIfAbsent(move.getAttacker().getId(), (id) -> {
					return new ArrayList<>();
				}).add(move);
			}
			groups.replaceAll((id, group) -> {
				return List.copyOf(group);
			});
			byAttacker = Map.copyOf(groups);
		}

		public Optional<AttackerDefinition> attacker(ResourceLocation id) {
			return Optional.ofNullable(attackers.get(id));
		}

		public Optional<AttackerDefinition> weapon(Item item) {
			return attacker(ForgeRegistries.ITEMS.getKey(item)).filter((owner) -> {
				return owner.getKind() == AttackerDefinition.Kind.WEAPON;
			});
		}

		// 数据包只在服务端解析，客户端槽位校验仅需武器 id
		public Set<ResourceLocation> weaponIds() {
			Set<ResourceLocation> ids = new HashSet<>();
			for (AttackerDefinition owner : attackers.values()) {
				if (owner.getKind() == AttackerDefinition.Kind.WEAPON) {
					ids.add(owner.getId());
				}
			}
			return Set.copyOf(ids);
		}

		public Optional<AttackerDefinition> monster(EntityType<?> type) {
			return attacker(ForgeRegistries.ENTITY_TYPES.getKey(type)).filter((owner) -> {
				return owner.getKind() == AttackerDefinition.Kind.MONSTER;
			});
		}

		public Optional<MoveDefinition> move(ResourceLocation id) {
			return Optional.ofNullable(moves.get(id));
		}

		public List<MoveDefinition> movesFor(ResourceLocation attacker) {
			return byAttacker.getOrDefault(attacker, List.of());
		}
	}
}
