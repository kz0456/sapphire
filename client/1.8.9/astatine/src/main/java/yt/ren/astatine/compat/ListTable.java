package yt.ren.astatine.compat;

import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Stores the display lists by id.
 *
 * <p>Ids come from a counter, so the usual ones index an array directly, as a map would box the id on every glCallList.
 * Ids past the array's limit use a map.
 */
final class ListTable {
	private static final int ARRAY_LIMIT = 1 << 16;

	private List<long[]>[] byId = newArray(256);
	private final Map<Integer, List<long[]>> large = new HashMap<>();

	@SuppressWarnings("unchecked")
	private static List<long[]>[] newArray(int size) {
		return (List<long[]>[]) new List[size];
	}

	List<long[]> get(int id) {
		if (id >= 0 && id < ARRAY_LIMIT) {
			return id < byId.length ? byId[id] : null;
		}
		return large.get(id);
	}

	void put(int id, List<long[]> draws) {
		if (id >= 0 && id < ARRAY_LIMIT) {
			if (id >= byId.length) {
				byId = Arrays.copyOf(byId, Math.min(ARRAY_LIMIT, Math.max(id + 1, byId.length * 2)));
			}
			byId[id] = draws;
		} else {
			large.put(id, draws);
		}
	}

	List<long[]> remove(int id) {
		if (id >= 0 && id < ARRAY_LIMIT) {
			if (id >= byId.length) return null;
			List<long[]> draws = byId[id];
			byId[id] = null;
			return draws;
		}
		return large.remove(id);
	}
}
