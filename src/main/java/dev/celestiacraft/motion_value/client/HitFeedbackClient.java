package dev.celestiacraft.motion_value.client;

import dev.celestiacraft.motion_value.api.feedback.HitFeedback;

import java.util.List;

public class HitFeedbackClient {
	static final FeedbackQueue QUEUE = new FeedbackQueue();

	private HitFeedbackClient() {
	}

	// 网络入口只在客户端主线程交付正式反馈
	public static void accept(HitFeedback feedback) {
		QUEUE.accept(feedback, FeedbackConfig.ENABLED.get());
	}

	// 查询未合并的原始记录
	public static List<HitFeedback> snapshot() {
		return QUEUE.snapshot();
	}
}