package dev.celestiacraft.motion_value.api.resource;

import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

public class LoadoutView {
	private final ResourceSession session;
	private final ResourceSession.Slot slot;

	LoadoutView(ResourceSession session, ResourceSession.Slot slot) {
		this.session = Objects.requireNonNull(session, "session");
		this.slot = Objects.requireNonNull(slot, "slot");
	}

	private LoadoutDefinition definition() {
		LoadoutDefinition loadout = slot.definition.getLoadout();
		if (loadout == null) {
			throw new IllegalStateException("Resource has no loadout view: " + slot.resourceId);
		}
		return loadout;
	}

	public ResourceLocation getCategory() {
		session.requireActive();
		return definition().getCategory();
	}

	public List<ResourceLocation> getAvailableOptions() {
		session.requireActive();
		List<ResourceLocation> result = new ArrayList<>();
		for (LoadoutDefinition.Option option : slot.options) {
			result.add(option.getId());
		}
		return result;
	}

	public List<LoadoutDefinition.Option> getOptions() {
		session.requireActive();
		return List.copyOf(slot.options);
	}

	public @Nullable LoadoutDefinition.Option getOption(ResourceLocation optionId) {
		session.requireActive();
		definition();
		return slot.findOption(optionId);
	}

	public @Nullable ResourceLocation getSelected() {
		session.requireActive();
		definition();
		return slot.selected;
	}

	public int getLoaded() {
		session.requireActive();
		definition();
		return slot.loaded;
	}

	public int getCapacity() {
		session.requireActive();
		definition();
		return slot.selected == null ? 0 : slot.capacity(slot.selected);
	}

	public boolean canConsume(int amount) {
		if (amount < 0) {
			throw new IllegalArgumentException("Loadout consumption cannot be negative");
		}
		session.requireActive();
		definition();
		return slot.selected != null && slot.loaded >= amount;
	}

	public boolean select(ResourceLocation optionId) {
		return session.selectLoadout(slot, optionId);
	}

	public int load(int amount) {
		return session.loadLoadout(slot, amount);
	}

	public int reload() {
		return session.reloadLoadout(slot);
	}

	public int unload() {
		return session.unloadLoadout(slot);
	}

	public void setLoaded(int amount) {
		session.setLoaded(slot, amount);
	}

	public int consume(int amount) {
		return session.consumeLoadout(slot, amount);
	}

	public void reset() {
		session.resetLoadout(slot);
	}
}