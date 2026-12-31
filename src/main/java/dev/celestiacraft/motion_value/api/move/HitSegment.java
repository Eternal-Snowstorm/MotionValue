package dev.celestiacraft.motion_value.api.move;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import dev.celestiacraft.motion_value.api.rule.Rule;
import dev.celestiacraft.motion_value.api.rule.TriggerRegistry;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import top.matcha.somatics.api.damage.ImpactLevel;
import top.matcha.somatics.api.damage.ImpactSpec;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

public class HitSegment {
	private final String group;
	private final Set<ResourceLocation> dedupeTags;
	private final List<MoveAction.Window> windows;
	private final List<JsonObject> volumes;
	private final MoveDamage damage;
	private final @Nullable ImpactLevel impactLevel;
	private final Map<ImpactLevel, ImpactSpec> impacts;
	private final int hitStop;
	private final TriggerRegistry triggers;

	HitSegment(JsonObject data, int duration, MoveRules parser, List<Rule> moveRules) {
		MoveJson.fields(data, "group", "dedupe_tags", "windows", "volumes", "damage", "impact", "hit_stop", "rules");
		group = MoveJson.string(data.get("group"), "group");
		dedupeTags = MoveJson.ids(data, "dedupe_tags");
		windows = MoveAction.windows(data, duration);
		List<JsonObject> shapes = new ArrayList<>();
		for (JsonElement value : MoveJson.array(data, "volumes")) {
			JsonObject volume = MoveJson.object(value, "volume");
			validateVolume(volume, duration);
			shapes.add(volume.deepCopy());
		}
		if (windows.isEmpty() || shapes.isEmpty()) {
			throw new IllegalArgumentException("Hit segment requires windows and volumes: " + group);
		}
		volumes = List.copyOf(shapes);
		damage = new MoveDamage(MoveJson.object(data.get("damage"), "damage"));
		if (data.has("impact")) {
			JsonObject impact = MoveJson.object(data.get("impact"), "impact");
			MoveJson.fields(impact, "level", "levels");
			impactLevel = ImpactLevel.valueOf(MoveJson.string(impact.get("level"), "level").toUpperCase(Locale.ROOT));
			impacts = impacts(MoveJson.object(impact.get("levels"), "levels"));
		} else {
			impactLevel = null;
			impacts = Map.of();
		}
		hitStop = MoveJson.ticks(data, "hit_stop", 0);
		List<Rule> combined = new ArrayList<>(moveRules);
		combined.addAll(parser.read(data));
		triggers = new TriggerRegistry(combined);
	}

	private static void validateVolume(JsonObject data, int duration) {
		String shape = MoveJson.string(data.get("shape"), "shape");
		switch (shape) {
			case "box":
				Vec3 size = MoveJson.vector(data, "size");
				if (size.x <= 0.0D || size.y <= 0.0D || size.z <= 0.0D) {
					throw new IllegalArgumentException("Invalid box size");
				}
				break;
			case "sphere":
			case "capsule":
				if (MoveJson.amount(data, "radius", 0.0F) <= 0.0F) {
					throw new IllegalArgumentException("Invalid radius");
				}
				if (shape.equals("capsule")) {
					MoveJson.vector(data, "end");
				}
				break;
			default:
				throw new IllegalArgumentException("Unknown hit shape: " + shape);
		}
		if (data.has("offset")) {
			MoveJson.vector(data, "offset");
		}
		int previous = -1;
		for (JsonElement value : MoveJson.array(data, "keyframes")) {
			JsonObject frame = MoveJson.object(value, "keyframe");
			int tick = MoveJson.integer(frame, "tick");
			if (tick <= previous || tick > duration) {
				throw new IllegalArgumentException("Invalid keyframe tick: " + tick);
			}
			MoveJson.vector(frame, "offset");
			previous = tick;
		}
	}

	// 保留五级冲击表，判定确定等级后只取本次对应的一项
	private static Map<ImpactLevel, ImpactSpec> impacts(JsonObject levels) {
		Map<ImpactLevel, ImpactSpec> result = new EnumMap<>(ImpactLevel.class);
		for (String name : levels.keySet()) {
			ImpactLevel level = ImpactLevel.valueOf(name.toUpperCase(Locale.ROOT));
			if (result.put(level, impact(level, MoveJson.object(levels.get(name), name))) != null) {
				throw new IllegalArgumentException("Duplicate impact level: " + level);
			}
		}
		if (result.size() != ImpactLevel.values().length) {
			throw new IllegalArgumentException("Incomplete impact table");
		}
		return Map.copyOf(result);
	}

	private static ImpactSpec impact(ImpactLevel level, JsonObject data) {
		MoveJson.fields(data, "time", "knockback", "kind");
		int time = MoveJson.integer(data, "time");
		Vec3 knockback = MoveJson.vector(data, "knockback");
		if (data.has("kind")) {
			return new ImpactSpec(level, time, knockback, MoveJson.id(data, "kind"));
		}
		return new ImpactSpec(level, time, knockback);
	}

	public String getGroup() {
		return group;
	}

	public Set<ResourceLocation> getDedupeTags() {
		return dedupeTags;
	}

	public List<MoveAction.Window> getWindows() {
		return windows;
	}

	public List<JsonObject> getVolumes() {
		return volumes.stream().map(JsonObject::deepCopy).toList();
	}

	public MoveDamage getDamage() {
		return damage;
	}

	@Nullable
	public ImpactSpec getImpact() {
		return impactLevel == null ? null : impacts.get(impactLevel);
	}

	public Map<ImpactLevel, ImpactSpec> getImpacts() {
		return impacts;
	}

	public int getHitStop() {
		return hitStop;
	}

	public TriggerRegistry getTriggers() {
		return triggers;
	}
}