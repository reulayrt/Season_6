package net.season6.dragons.pet;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;

/**
 * The skill trees. Every dragon has four branches: Body (health, armor, healing), Fang and Wing (bite, speed, the tail
 * sweep and the sky dive), its element (moves of what it is: fire for drakes, Vorgrath's own fire, Glacius' frost,
 * Mythrax's lightning, the young Ender Dragon's void) and Breath (the strafing run, breath upgrades and the element's sky siege; it opens once the
 * element's breath is learned). A branch is a chain: each node needs the one above it learned once and the dragon at
 * that row's level. A dragon gets one skill point a level ({@link DragonPet#MAX_LEVEL} in all); learning everything would take
 * {@link #fullCost} points, so a dragon is built one way or another. Resetting gives every point back for a Nether Star.
 * Active moves ({@link Node#active}) are used by the dragon itself in a fight; the rest are passive.
 */
public final class PetSkills {
	public static final int BODY = 0, FANG = 1, ELEMENT = 2, BREATH = 3, BRANCHES = 4, ROWS = 5;
	/** Level a dragon needs for each row of the tree. */
	public static final int[] ROW_LEVEL = { 0, 3, 6, 10, 15 };

	/** {@code id} is also the lang key {@code dragons.skill.<id>} (+ {@code .desc}). */
	public record Node(String id, int branch, int row, int maxRank, int cost, boolean active, Item icon) {
		public int minLevel() {
			return ROW_LEVEL[row];
		}
	}

	private static final List<Node> BODY_NODES = List.of(
			new Node("health", BODY, 0, 5, 1, false, Items.GOLDEN_APPLE),
			new Node("armor", BODY, 1, 3, 1, false, Items.IRON_CHESTPLATE),
			new Node("regen", BODY, 2, 2, 1, false, Items.GLISTERING_MELON_SLICE),
			new Node("toughness", BODY, 3, 2, 1, false, Items.SHIELD),
			new Node("second_wind", BODY, 4, 1, 2, false, Items.TOTEM_OF_UNDYING));
	private static final List<Node> FANG_NODES = List.of(
			new Node("fangs", FANG, 0, 5, 1, false, Items.IRON_SWORD),
			new Node("swift", FANG, 1, 3, 1, false, Items.FEATHER),
			new Node("tail_sweep", FANG, 2, 3, 1, true, Items.BREEZE_ROD),
			new Node("lifesteal", FANG, 3, 2, 1, false, Items.NETHER_WART),
			new Node("dive", FANG, 4, 1, 2, true, Items.PHANTOM_MEMBRANE));
	private static final List<Node> FIRE_NODES = List.of(
			new Node("ember_bite", ELEMENT, 0, 3, 1, false, Items.FLINT_AND_STEEL),
			new Node("fire_breath", ELEMENT, 1, 3, 1, true, Items.BLAZE_POWDER),
			new Node("fireball", ELEMENT, 2, 3, 1, true, Items.FIRE_CHARGE),
			new Node("scorching_scales", ELEMENT, 3, 2, 1, false, Items.MAGMA_CREAM),
			new Node("inferno", ELEMENT, 4, 1, 3, true, Items.BLAZE_ROD));
	private static final List<Node> VORGRATH_NODES = List.of(
			new Node("ember_bite", ELEMENT, 0, 3, 1, false, Items.FLINT_AND_STEEL),
			new Node("fire_breath", ELEMENT, 1, 3, 1, true, Items.BLAZE_POWDER),
			new Node("magma_bomb", ELEMENT, 2, 3, 1, true, Items.MAGMA_BLOCK),
			new Node("scorching_scales", ELEMENT, 3, 2, 1, false, Items.MAGMA_CREAM),
			new Node("eruption", ELEMENT, 4, 1, 3, true, Items.LAVA_BUCKET));
	private static final List<Node> FROST_NODES = List.of(
			new Node("frost_bite", ELEMENT, 0, 3, 1, false, Items.SNOWBALL),
			new Node("frost_breath", ELEMENT, 1, 3, 1, true, Items.PACKED_ICE),
			new Node("ice_shards", ELEMENT, 2, 3, 1, true, Items.PRISMARINE_SHARD),
			new Node("frost_armor", ELEMENT, 3, 2, 1, false, Items.BLUE_ICE),
			new Node("frost_nova", ELEMENT, 4, 1, 3, true, Items.POWDER_SNOW_BUCKET));
	private static final List<Node> STORM_NODES = List.of(
			new Node("static_bite", ELEMENT, 0, 3, 1, false, Items.COPPER_INGOT),
			new Node("lightning_breath", ELEMENT, 1, 3, 1, true, Items.GLOWSTONE_DUST),
			new Node("thunder_step", ELEMENT, 2, 3, 1, true, Items.WIND_CHARGE),
			new Node("storm_charge", ELEMENT, 3, 2, 1, false, Items.ECHO_SHARD),
			new Node("storm_call", ELEMENT, 4, 1, 3, true, Items.TRIDENT));

	private static final List<Node> VOID_NODES = List.of(
			new Node("void_bite", ELEMENT, 0, 3, 1, false, Items.ENDER_PEARL),
			new Node("void_breath", ELEMENT, 1, 3, 1, true, Items.ENDER_EYE),
			new Node("rift_step", ELEMENT, 2, 3, 1, true, Items.CHORUS_FRUIT),
			new Node("void_shroud", ELEMENT, 3, 2, 1, false, Items.SHULKER_SHELL),
			new Node("singularity", ELEMENT, 4, 1, 3, true, Items.NETHER_STAR));

	/** Breath: its first row needs the element's breath (row 2 of the element branch), see {@link #parent}. */
	private static List<Node> breathNodes(Item trail, String siege, Item siegeIcon) {
		return List.of(
				new Node("strafe", BREATH, 0, 3, 1, true, Items.ELYTRA),
				new Node("deep_breath", BREATH, 1, 3, 1, false, Items.DRAGON_BREATH),
				new Node("lingering_breath", BREATH, 2, 2, 1, false, trail),
				new Node("fierce_breath", BREATH, 3, 2, 1, false, Items.DRAGON_HEAD),
				new Node(siege, BREATH, 4, 1, 3, true, siegeIcon));
	}

	private static final List<Node> FIRE_BREATH = breathNodes(Items.CAMPFIRE, "sky_siege", Items.FIREWORK_ROCKET);
	private static final List<Node> FROST_BREATH = breathNodes(Items.SNOW_BLOCK, "frost_tempest", Items.ICE);
	private static final List<Node> STORM_BREATH = breathNodes(Items.LIGHTNING_ROD.asList().get(0), "skyrend", Items.HEART_OF_THE_SEA);
	private static final List<Node> VOID_BREATH = breathNodes(Items.CRYING_OBSIDIAN, "eclipse", Items.END_CRYSTAL);

	private static final Map<PetKind, List<Node>> TREES = new HashMap<>();

	static {
		for (PetKind k : PetKind.values()) {
			List<Node> all = new ArrayList<>(BODY_NODES);
			all.addAll(FANG_NODES);
			all.addAll(switch (k) {
				case VORGRATH -> VORGRATH_NODES;
				case GLACIUS -> FROST_NODES;
				case MYTHRAX -> STORM_NODES;
				case ENDER -> VOID_NODES;
				default -> FIRE_NODES;
			});
			all.addAll(switch (k.element) {
				case FROST -> FROST_BREATH;
				case STORM -> STORM_BREATH;
				case VOID -> VOID_BREATH;
				default -> FIRE_BREATH;
			});
			TREES.put(k, List.copyOf(all));
		}
	}

	private PetSkills() {}

	public static List<Node> tree(PetKind kind) {
		return TREES.get(kind);
	}

	public static Node node(PetKind kind, String id) {
		for (Node n : tree(kind)) if (n.id.equals(id)) return n;
		return null;
	}

	/** The node above this one in its branch; for Breath's first row the element's breath; else null for a first row. */
	public static Node parent(PetKind kind, Node n) {
		if (n.row == 0) return n.branch == BREATH ? breath(kind) : null;
		for (Node o : tree(kind)) if (o.branch == n.branch && o.row == n.row - 1) return o;
		return null;
	}

	/** The element's breath (fire, frost or lightning breath). */
	public static Node breath(PetKind kind) {
		for (Node o : tree(kind)) if (o.branch == ELEMENT && o.row == 1) return o;
		return null;
	}

	public static int fullCost(PetKind kind) {
		int c = 0;
		for (Node n : tree(kind)) c += n.cost * n.maxRank;
		return c;
	}

	/** Points spent on these ranks. */
	public static int spent(PetKind kind, Map<String, Integer> ranks) {
		int c = 0;
		for (Map.Entry<String, Integer> e : ranks.entrySet()) {
			Node n = node(kind, e.getKey());
			if (n != null) c += n.cost * Math.min(e.getValue(), n.maxRank);
		}
		return c;
	}

	/** Why this node can't be learned now (lang key), or null if it can. */
	public static String blocked(PetKind kind, Node n, Map<String, Integer> ranks, int level, int points) {
		int rank = ranks.getOrDefault(n.id, 0);
		if (rank >= n.maxRank) return "dragons.skill.maxed";
		if (level < n.minLevel()) return "dragons.skill.level";
		Node p = parent(kind, n);
		if (p != null && ranks.getOrDefault(p.id, 0) < 1) return "dragons.skill.locked";
		if (points < n.cost) return "dragons.skill.points";
		return null;
	}
}
