package dev.celestiacraft.motion_value.api.rule;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;
import top.matcha.somatics.api.damage.DamageChannelEntry;
import top.matcha.somatics.api.damage.DamageChannelKind;
import top.matcha.somatics.api.damage.DamageChannelRegistry;
import top.matcha.somatics.api.damage.DamageFlag;

import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;

public class RiderDamageSpec {
	private static final ResourceLocation DEFAULT_CHANNEL = ResourceLocation.fromNamespaceAndPath("somatics_core", "generic_physical");
	private static final List<String> ALLOWED_FIELDS = List.of("amount", "channel", "damage_type", "element", "flags");
	private final float amount;
	private final ResourceLocation channel;
	private final @Nullable ResourceLocation damageType;
	private final @Nullable ResourceLocation element;
	private final Set<DamageFlag> flags;

	// 保存已校验的追加伤害参数
	private RiderDamageSpec(float amount, ResourceLocation channel, @Nullable ResourceLocation damageType,
			@Nullable ResourceLocation element, Set<DamageFlag> flags) {
		this.amount = amount;
		this.channel = channel;
		this.damageType = damageType;
		this.element = element;
		this.flags = Set.copyOf(flags);
	}

	// 从效果参数解析追加伤害, 未知字段与非法数值报错
	public static RiderDamageSpec fromJson(JsonObject arguments) {
		Objects.requireNonNull(arguments, "arguments");
		for (String key : arguments.keySet()) {
			if (!ALLOWED_FIELDS.contains(key)) {
				throw new IllegalArgumentException("Unknown rider damage field: " + key);
			}
		}
		if (!arguments.has("amount")) {
			throw new IllegalArgumentException("Missing rider damage amount");
		}
		JsonElement amountElement = arguments.get("amount");
		if (!amountElement.isJsonPrimitive() || !amountElement.getAsJsonPrimitive().isNumber()) {
			throw new IllegalArgumentException("Expected finite number: amount");
		}
		double rawAmount = amountElement.getAsDouble();
		if (!Double.isFinite(rawAmount) || rawAmount <= 0.0D || rawAmount > Float.MAX_VALUE) {
			throw new IllegalArgumentException("Invalid rider damage amount");
		}
		float amount = (float) rawAmount;
		if (!Float.isFinite(amount) || amount <= 0.0F) {
			throw new IllegalArgumentException("Invalid rider damage amount");
		}
		ResourceLocation channel = arguments.has("channel") ? parseId(arguments.get("channel"), "channel") : DEFAULT_CHANNEL;
		if (!DamageChannelRegistry.isRegistered(channel)) {
			throw new IllegalArgumentException("Unknown damage channel: " + channel);
		}
		ResourceLocation damageType = arguments.has("damage_type") ? parseId(arguments.get("damage_type"), "damage_type") : null;
		ResourceLocation element = arguments.has("element") ? parseId(arguments.get("element"), "element") : null;
		if (element != null && DamageChannelRegistry.get(channel).map((definition) -> {
			return definition.kind() == DamageChannelKind.PHYSICAL;
		}).orElse(false)) {
			throw new IllegalArgumentException("Physical damage channel must not carry an element");
		}
		Set<DamageFlag> flags = parseFlags(arguments);
		return new RiderDamageSpec(amount, channel, damageType, element, flags);
	}

	// 构造最终提交给 SC 的通道条目
	public DamageChannelEntry createEntry(@Nullable ResourceLocation fallbackDamageType) {
		ResourceLocation tag = damageType;
		if (tag == null) {
			tag = fallbackDamageType != null ? fallbackDamageType : channel;
		}
		return new DamageChannelEntry(channel, amount, tag, element, flags);
	}

	public float getAmount() {
		return amount;
	}

	public ResourceLocation getChannel() {
		return channel;
	}

	@Nullable
	public ResourceLocation getDamageType() {
		return damageType;
	}

	@Nullable
	public ResourceLocation getElement() {
		return element;
	}

	public Set<DamageFlag> getFlags() {
		return flags;
	}

	// 解析可选资源位置字段
	private static ResourceLocation parseId(JsonElement value, String name) {
		if (value == null || !value.isJsonPrimitive() || !value.getAsJsonPrimitive().isString() || value.getAsString().isBlank()) {
			throw new IllegalArgumentException("Expected non-empty string: " + name);
		}
		return ResourceLocation.parse(value.getAsString());
	}

	// 解析可选的伤害标志数组
	private static Set<DamageFlag> parseFlags(JsonObject arguments) {
		EnumSet<DamageFlag> flags = EnumSet.noneOf(DamageFlag.class);
		if (!arguments.has("flags")) {
			return flags;
		}
		JsonElement value = arguments.get("flags");
		if (!value.isJsonArray()) {
			throw new IllegalArgumentException("Expected array: flags");
		}
		JsonArray array = value.getAsJsonArray();
		for (JsonElement entry : array) {
			if (entry == null || !entry.isJsonPrimitive() || !entry.getAsJsonPrimitive().isString()) {
				throw new IllegalArgumentException("Expected flag name");
			}
			flags.add(DamageFlag.valueOf(entry.getAsString().toUpperCase(Locale.ROOT)));
		}
		return flags;
	}
}