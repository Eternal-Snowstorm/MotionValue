package dev.celestiacraft.motion_value.api.attack;

public enum SharpnessTier {
	RED(0, 0.5D, 0.25D),
	ORANGE(1, 0.75D, 0.5D),
	YELLOW(2, 1.0D, 0.75D),
	GREEN(3, 1.05D, 1.0D),
	BLUE(4, 1.2D, 1.0625D),
	WHITE(5, 1.32D, 1.15D),
	PURPLE(6, 1.39D, 1.25D),
	NONE(-1, 1.0D, 1.0D);

	private final int tier;
	private final double physical;
	private final double elemental;

	SharpnessTier(int tier, double physical, double elemental) {
		this.tier = tier;
		this.physical = physical;
		this.elemental = elemental;
	}

	public int getTier() {
		return tier;
	}

	public double getPhysical() {
		return physical;
	}

	public double getElemental() {
		return elemental;
	}
}