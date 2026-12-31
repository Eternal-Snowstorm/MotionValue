package dev.celestiacraft.motion_value.api.move;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import net.minecraft.resources.ResourceLocation;
import top.matcha.somatics.api.damage.DamageChannelEntry;
import top.matcha.somatics.api.damage.DamageFlag;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

public class MoveDamage {
	private final float motionValue;
	private final float elementModifier;
	private final float statusModifier;
	private final Map<ResourceLocation, Double> accumulation;
	private final boolean critical;
	private final boolean sharpness;
	private final boolean mindsEye;
	private final List<DamageChannelEntry> channels;

	MoveDamage(JsonObject data) {
		MoveJson.fields(data, "motion_value", "element_modifier", "status_modifier", "accumulation",
				"critical", "sharpness", "minds_eye", "channels");
		motionValue = MoveJson.amount(data, "motion_value", 0.0F);
		elementModifier = MoveJson.amount(data, "element_modifier", 1.0F);
		statusModifier = MoveJson.amount(data, "status_modifier", 1.0F);
		accumulation = MoveJson.amounts(data, "accumulation");
		critical = MoveJson.flag(data, "critical", true);
		sharpness = MoveJson.flag(data, "sharpness", true);
		mindsEye = MoveJson.flag(data, "minds_eye", false);
		Set<ResourceLocation> seen = new HashSet<>();
		List<DamageChannelEntry> entries = new ArrayList<>();
		for (JsonElement value : MoveJson.array(data, "channels")) {
			DamageChannelEntry entry = channel(MoveJson.object(value, "channel"));
			if (!seen.add(entry.channelId())) {
				throw new IllegalArgumentException("Duplicate damage channel: " + entry.channelId());
			}
			entries.add(entry);
		}
		if (entries.isEmpty()) {
			throw new IllegalArgumentException("Missing damage channels");
		}
		channels = List.copyOf(entries);
	}

	// 复用 SC 的通道注册与互斥标志校验，普通通道留待计算
	private static DamageChannelEntry channel(JsonObject data) {
		MoveJson.fields(data, "id", "damage_type", "element", "flags", "amount");
		Set<DamageFlag> flags = EnumSet.noneOf(DamageFlag.class);
		for (JsonElement flag : MoveJson.array(data, "flags")) {
			flags.add(DamageFlag.valueOf(MoveJson.string(flag, "flag").toUpperCase(Locale.ROOT)));
		}
		boolean direct = flags.contains(DamageFlag.FIXED) || flags.contains(DamageFlag.PERCENT_MAX_HEALTH);
		if (direct != data.has("amount")) {
			throw new IllegalArgumentException("Only fixed or percent channels require amount");
		}
		return new DamageChannelEntry(MoveJson.id(data, "id"), MoveJson.amount(data, "amount", 0.0F),
				MoveJson.id(data, "damage_type"), MoveJson.optionalId(data, "element"), flags);
	}

	public float getMotionValue() {
		return motionValue;
	}

	public float getElementModifier() {
		return elementModifier;
	}

	public float getStatusModifier() {
		return statusModifier;
	}

	public Map<ResourceLocation, Double> getAccumulation() {
		return accumulation;
	}

	public boolean canCrit() {
		return critical;
	}

	public boolean usesSharpness() {
		return sharpness;
	}

	public boolean hasMindsEye() {
		return mindsEye;
	}

	public List<DamageChannelEntry> getChannelTemplates() {
		return channels;
	}
}