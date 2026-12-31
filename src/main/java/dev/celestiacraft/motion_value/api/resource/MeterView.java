package dev.celestiacraft.motion_value.api.resource;

import java.util.Objects;

public class MeterView {
	private final ResourceSession session;
	private final ResourceSession.Slot slot;

	MeterView(ResourceSession session, ResourceSession.Slot slot) {
		this.session = Objects.requireNonNull(session, "session");
		this.slot = Objects.requireNonNull(slot, "slot");
	}

	private MeterDefinition definition() {
		MeterDefinition meter = slot.definition.getMeter();
		if (meter == null) {
			throw new IllegalStateException("Resource has no meter view: " + slot.resourceId);
		}
		return meter;
	}

	public int get() {
		session.requireActive();
		return slot.meterValue;
	}

	public int getMin() {
		session.requireActive();
		return definition().getMin();
	}

	public int getMax() {
		session.requireActive();
		return definition().getMax();
	}

	public int getStage() {
		session.requireActive();
		return definition().getStage(slot.meterValue);
	}

	public int getStageCount() {
		session.requireActive();
		return definition().getStageCount();
	}

	public boolean canConsume(int amount) {
		if (amount < 0) {
			throw new IllegalArgumentException("Meter consumption cannot be negative");
		}
		session.requireActive();
		return (long) slot.meterValue - amount >= definition().getMin();
	}

	public void set(int value) {
		session.setMeter(slot, value);
	}

	public int add(int delta) {
		return session.addMeter(slot, delta);
	}

	public int consume(int amount) {
		return session.consumeMeter(slot, amount);
	}

	public void reset() {
		session.resetMeter(slot);
	}
}