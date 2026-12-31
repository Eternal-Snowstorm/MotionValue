package dev.celestiacraft.motion_value.api.skill;

import dev.celestiacraft.motion_value.MotionValue;
import net.minecraft.resources.ResourceLocation;

import java.util.Objects;

public class SkillEquipmentSource {
	public enum Kind {
		ARMOR,
		CURIOS,
		EXTRA
	}

	private static final String[] ARMOR_SLOTS = {"feet", "legs", "chest", "head"};

	private final Kind kind;
	private final ResourceLocation id;
	private final int slot;

	// 记录装备来源类型、稳定标识与槽位序号
	public SkillEquipmentSource(Kind kind, ResourceLocation id, int slot) {
		this.kind = Objects.requireNonNull(kind, "kind");
		this.id = Objects.requireNonNull(id, "id");
		if (slot < 0) {
			throw new IllegalArgumentException("Slot index must be non-negative");
		}
		this.slot = slot;
	}

	// 按护甲栏序号生成护甲来源
	public static SkillEquipmentSource armor(int slot) {
		if (slot < 0 || slot >= ARMOR_SLOTS.length) {
			throw new IllegalArgumentException("Armor slot out of range: " + slot);
		}
		return new SkillEquipmentSource(Kind.ARMOR,
				ResourceLocation.fromNamespaceAndPath(MotionValue.MODID, "armor/" + ARMOR_SLOTS[slot]), slot);
	}

	// 把 Curios 槽位标识规范为资源位置来源
	public static SkillEquipmentSource curios(String identifier, int slot) {
		Objects.requireNonNull(identifier, "identifier");
		if (identifier.isBlank()) {
			throw new IllegalArgumentException("Curios identifier must not be blank");
		}
		ResourceLocation id;
		if (identifier.indexOf(':') >= 0) {
			id = ResourceLocation.parse(identifier);
		} else {
			id = ResourceLocation.fromNamespaceAndPath(MotionValue.MODID, identifier);
		}
		return new SkillEquipmentSource(Kind.CURIOS, id, slot);
	}

	// 生成使用方显式注册的附加来源
	public static SkillEquipmentSource extra(ResourceLocation id, int slot) {
		return new SkillEquipmentSource(Kind.EXTRA, id, slot);
	}

	public Kind getKind() {
		return kind;
	}

	public ResourceLocation getId() {
		return id;
	}

	public int getSlot() {
		return slot;
	}

	@Override
	public boolean equals(Object other) {
		if (this == other) {
			return true;
		}
		if (!(other instanceof SkillEquipmentSource source)) {
			return false;
		}
		return kind == source.kind && slot == source.slot && id.equals(source.id);
	}

	@Override
	public int hashCode() {
		return Objects.hash(kind, id, slot);
	}

	@Override
	public String toString() {
		return kind + "[" + id + "#" + slot + "]";
	}
}