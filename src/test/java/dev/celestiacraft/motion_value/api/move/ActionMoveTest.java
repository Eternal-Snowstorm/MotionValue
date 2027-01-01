package dev.celestiacraft.motion_value.api.move;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.resources.ResourceLocation;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class ActionMoveTest {
	private static final ResourceLocation LEGACY = id("legacy");
	private static final ResourceLocation RANGED = id("ranged");
	private static final ResourceLocation MELEE = id("melee");
	private static final ResourceLocation BASE = id("base_move");
	private static final ResourceLocation RICH = id("rich");
	private static final ResourceLocation CHANNEL = id("channel");
	private static final ResourceLocation DEFAULT_BRANCH = id("default_branch");
	private static final List<String> INVALID_MOVES = List.of("both", "empty_charge", "order_charge", "zero_charge",
			"zero_interval", "negative_buffer", "bad_charge_field", "bad_branch_field", "blank_branch_input");
	private static int checks;

	public static void main(String[] args) {
		registerDefaults();
		Map<ResourceLocation, JsonElement> attackers = new HashMap<>();
		attackers.put(RANGED, json("""
				{"kind":"weapon","input_profile":"ranged","modes":["test_move:sword"],
				"default_mode":"test_move:unknown"}
				"""));
		attackers.put(LEGACY, json("{\"kind\":\"weapon\",\"input_profile\":\"magic\"}"));
		Map<ResourceLocation, JsonElement> moves = new HashMap<>();
		moves.put(RICH, json("""
				{"attacker":"test_move:ranged","type":"test_move:shot","action":{"duration":10,
				"input":{"buffer":3},"charge":{"levels":[2,5],"hold":false,"input":"motion_value:roll"},
				"branches":[{"move":"test_move:base_move","start":4,"end":8,
				"input":"motion_value:secondary","cancel":true,
				"when":{"type":"charge","op":"ge","value":2}}]}}
				"""));
		moves.put(CHANNEL, json("""
				{"attacker":"test_move:melee","type":"test_move:slash","action":{"duration":6,
				"channel":{"cost":{"test_move:energy":2.5},"interval":2,"input":"motion_value:attack"}}}
				"""));
		moves.put(DEFAULT_BRANCH, json("""
				{"attacker":"test_move:ranged","type":"test_move:shot","action":{"duration":4,
				"branches":[{"move":"test_move:base_move","start":0,"end":2}]}}
				"""));
		addInvalid(moves, "both", """
				{"action":{"duration":4,"charge":{"levels":[2]},"channel":{"cost":{},"interval":1}}}
				""");
		addInvalid(moves, "empty_charge", "{\"action\":{\"duration\":4,\"charge\":{\"levels\":[]}}}");
		addInvalid(moves, "order_charge", "{\"action\":{\"duration\":4,\"charge\":{\"levels\":[3,3]}}}");
		addInvalid(moves, "zero_charge", "{\"action\":{\"duration\":4,\"charge\":{\"levels\":[0]}}}");
		addInvalid(moves, "zero_interval", "{\"action\":{\"duration\":4,\"channel\":{\"interval\":0}}}");
		addInvalid(moves, "negative_buffer", "{\"action\":{\"duration\":4,\"input\":{\"buffer\":-1}}}");
		addInvalid(moves, "bad_charge_field", """
				{"action":{"duration":4,"charge":{"levels":[2],"extra":1}}}
				""");
		addInvalid(moves, "bad_branch_field", """
				{"action":{"duration":4,"branches":[{"move":"test_move:base_move","start":0,"end":1,"extra":1}]}}
				""");
		addInvalid(moves, "blank_branch_input", """
				{"action":{"duration":4,"branches":[{"move":"test_move:base_move","start":0,"end":1,"input":""}]}}
				""");
		List<String> errors = new ArrayList<>();
		MoveRegistry.INSTANCE.reload(attackers, moves, errors::add);
		MoveRegistry.Snapshot snapshot = MoveRegistry.INSTANCE.snapshot();
		AttackerDefinition legacy = snapshot.attacker(LEGACY).orElseThrow();
		AttackerDefinition ranged = snapshot.attacker(RANGED).orElseThrow();
		AttackerDefinition melee = snapshot.attacker(MELEE).orElseThrow();
		check(!legacy.isRanged(), "legacy weapon defaults melee");
		check(legacy.getDefaultMode() == null, "legacy default mode null");
		check(melee.isRanged() == false, "explicit melee profile");
		check(ranged.isRanged(), "explicit ranged profile fallback");
		check(id("sword").equals(ranged.getDefaultMode()), "fallback keeps valid default mode");
		check(hasError(errors, "attacker " + RANGED), "invalid default mode override rejected");
		check(hasError(errors, "attacker " + LEGACY), "invalid input profile override rejected");
		MoveDefinition rich = snapshot.move(RICH).orElseThrow();
		check(rich.getAction().getDuration() == 10, "rich move loaded");
		check(rich.getAction().getInput().getBuffer() == 3, "input buffer parsed");
		MoveAction.Charge charge = rich.getAction().getCharge();
		check(charge != null && charge.getLevels().equals(List.of(2, 5)), "charge levels parsed");
		check(charge != null && !charge.isHold() && mv("roll").equals(charge.getInput()),
				"charge hold and input parsed");
		MoveAction.Branch branch = rich.getAction().getBranches().get(0);
		check(BASE.equals(branch.getMove()) && branch.getWindow().getStart() == 4
				&& branch.getWindow().getEnd() == 8, "branch window parsed");
		check(branch.isCancel() && mv("secondary").equals(branch.getInput()), "branch input and cancel parsed");
		check(branch.getCondition() != null, "branch condition parsed");
		check(rich.getAction().getMotion().size() == 0, "motion defaults empty");
		MoveDefinition channel = snapshot.move(CHANNEL).orElseThrow();
		MoveAction.Channel config = channel.getAction().getChannel();
		check(config != null && config.getInterval() == 2 && config.getCost().get(id("energy")) == 2.5D,
				"channel cost and interval parsed");
		check(config != null && mv("attack").equals(config.getInput()), "channel input parsed");
		MoveAction.Branch fallbackBranch = snapshot.move(DEFAULT_BRANCH).orElseThrow()
				.getAction().getBranches().get(0);
		check(mv("attack").equals(fallbackBranch.getInput()) && !fallbackBranch.isCancel(),
				"branch default input and cancel");
		for (String name : INVALID_MOVES) {
			ResourceLocation moveId = id("bad_" + name);
			MoveDefinition fallback = snapshot.move(moveId).orElse(null);
			check(fallback != null && fallback.getAction().getDuration() == 2,
					"invalid " + name + " falls back to code default");
			check(hasError(errors, "move " + moveId), "invalid " + name + " reports error");
		}
		System.out.println("Action move checks passed: " + checks);
	}

	private static void registerDefaults() {
		MoveRegistry.INSTANCE.registerAttacker(LEGACY, json("{\"kind\":\"weapon\",\"attack\":10}"));
		MoveRegistry.INSTANCE.registerAttacker(RANGED, json("""
				{"kind":"weapon","attack":20,"input_profile":"ranged","modes":["test_move:sword"],
				"default_mode":"test_move:sword"}
				"""));
		MoveRegistry.INSTANCE.registerAttacker(MELEE, json("""
				{"kind":"weapon","attack":30,"input_profile":"melee"}
				"""));
		MoveRegistry.INSTANCE.registerMove(BASE, moveJson(RANGED, 2));
		for (String name : INVALID_MOVES) {
			MoveRegistry.INSTANCE.registerMove(id("bad_" + name), moveJson(RANGED, 2));
		}
	}

	private static void addInvalid(Map<ResourceLocation, JsonElement> moves, String name, String action) {
		moves.put(id("bad_" + name), json("{\"attacker\":\"test_move:ranged\","
				+ "\"type\":\"test_move:shot\"," + action.substring(1)));
	}

	private static JsonObject moveJson(ResourceLocation attacker, int duration) {
		return json("{\"attacker\":\"" + attacker + "\",\"type\":\"test_move:test\","
				+ "\"action\":{\"duration\":" + duration + "}}");
	}

	private static boolean hasError(List<String> errors, String prefix) {
		for (String error : errors) {
			if (error.startsWith(prefix)) {
				return true;
			}
		}
		return false;
	}

	private static JsonObject json(String text) {
		return JsonParser.parseString(text).getAsJsonObject();
	}

	private static ResourceLocation id(String path) {
		return ResourceLocation.fromNamespaceAndPath("test_move", path);
	}

	private static ResourceLocation mv(String path) {
		return ResourceLocation.fromNamespaceAndPath("motion_value", path);
	}

	private static void check(boolean ok, String label) {
		if (!ok) {
			throw new AssertionError(label);
		}
		checks++;
	}
}