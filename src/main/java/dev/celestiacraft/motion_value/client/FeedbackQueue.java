package dev.celestiacraft.motion_value.client;

import dev.celestiacraft.motion_value.api.feedback.HitFeedback;
import net.minecraft.resources.ResourceLocation;

import java.math.BigDecimal;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

class FeedbackQueue {
	static final int LIFETIME = 24;
	static final int LIMIT = 128;
	private static final int MERGE_TICKS = 4;
	private final ArrayDeque<Entry> entries = new ArrayDeque<>();
	private boolean connected;
	private long epoch;
	private long sequence;
	private long tick;

	// 即使关闭显示也消费序号，避免重发的旧数字再次出现
	boolean accept(HitFeedback hit, boolean enabled) {
		if (connected && (hit.getEpoch() < epoch || hit.getEpoch() == epoch && hit.getSequence() <= sequence)) {
			return false;
		}
		if (!connected || hit.getEpoch() != epoch) {
			entries.clear();
			epoch = hit.getEpoch();
			connected = true;
		}
		sequence = hit.getSequence();
		if (enabled) {
			if (entries.size() >= LIMIT) {
				entries.removeFirst();
			}
			entries.addLast(new Entry(hit, tick));
		}
		return true;
	}

	void tick() {
		tick++;
		while (!entries.isEmpty() && tick - entries.getFirst().started >= LIFETIME) {
			entries.removeFirst();
		}
	}

	void clear(boolean logout) {
		entries.clear();
		if (logout) {
			connected = false;
			tick = 0L;
		}
	}

	List<HitFeedback> snapshot() {
		List<HitFeedback> result = new ArrayList<>(entries.size());
		for (Entry entry : entries) {
			result.add(entry.hit);
		}
		return List.copyOf(result);
	}

	// 只合并本次绘制的视图，不替换原始反馈或重置其寿命
	List<Group> groups(boolean merge, boolean hideZero, float partialTick) {
		List<Group> result = new ArrayList<>();
		for (Entry entry : entries) {
			if (hideZero && entry.hit.getFinalDamage() == 0) {
				continue;
			}
			Group found = null;
			if (merge) {
				for (int index = result.size() - 1; index >= 0; index--) {
					Group candidate = result.get(index);
					if (entry.started - candidate.first.started > MERGE_TICKS) {
						break;
					}
					if (candidate.matches(entry.hit)) {
						found = candidate;
						break;
					}
				}
			}
			if (found == null) {
				found = new Group(entry, (tick - entry.started + partialTick) / LIFETIME);
				result.add(found);
			}
			found.add(entry.hit, hideZero);
		}
		return result;
	}

	private static class Entry {
		private final HitFeedback hit;
		private final long started;

		private Entry(HitFeedback hit, long started) {
			this.hit = hit;
			this.started = started;
		}
	}

	static class Group {
		private final Entry first;
		private final float progress;
		private final Map<ResourceLocation, Long> channels = new LinkedHashMap<>();
		private BigDecimal total = BigDecimal.ZERO;
		private int count;

		private Group(Entry first, float progress) {
			this.first = first;
			this.progress = Math.min(1.0F, Math.max(0.0F, progress));
		}

		private boolean matches(HitFeedback hit) {
			HitFeedback head = first.hit;
			return head.getTargetEntityId() == hit.getTargetEntityId() && head.getBoxIndex() == hit.getBoxIndex()
					&& Objects.equals(head.getPartId(), hit.getPartId()) && head.getFlags().equals(hit.getFlags())
					&& head.getCriticalKind().equals(hit.getCriticalKind()) && head.isWeakPoint() == hit.isWeakPoint()
					&& Objects.equals(head.getStyleId(), hit.getStyleId())
					&& head.getHitPosition().distanceToSqr(hit.getHitPosition()) <= 1.0D;
		}

		private void add(HitFeedback hit, boolean hideZero) {
			total = total.add(new BigDecimal(Float.toString(hit.getFinalDamage())));
			count++;
			for (HitFeedback.Channel channel : hit.getChannels()) {
				if (!hideZero || channel.getFinalDamage() != 0) {
					channels.merge(channel.getChannelId(), (long) channel.getFinalDamage(), Long::sum);
				}
			}
		}

		HitFeedback hit() {
			return first.hit;
		}

		Map<ResourceLocation, Long> channels() {
			return Collections.unmodifiableMap(channels);
		}

		float progress() {
			return progress;
		}

		BigDecimal total() {
			return total;
		}

		int count() {
			return count;
		}
	}
}