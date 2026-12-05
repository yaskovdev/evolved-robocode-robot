package evolved.simulator.host;

import java.util.Arrays;

/**
 * A faster {@code StringBuffer.lastIndexOf(String, int)}, to which the class loader of robots redirects their calls.
 * Pattern matching robots, e.g. arthord.NanoSatan, look for the last occurrence of the latest few characters of the
 * history in the history, trying shorter and shorter suffixes until one occurs, and every failed try scans the whole
 * history. Here, one scan finds the last occurrences of all the suffixes up to {@link #MAX_SUFFIX} characters, and the
 * following calls with the same buffer contents and start index use these. The result is always the one of
 * {@code StringBuffer.lastIndexOf}.
 */
public final class RobotStrings {

	static final int MAX_SUFFIX = 64;

	private static final ThreadLocal<Cache> CACHE = ThreadLocal.withInitial(Cache::new);

	private RobotStrings() {
	}

	/** Replaces {@code StringBuffer.lastIndexOf(String, int)}. */
	public static int lastIndexOf(StringBuffer buffer, String str, int fromIndex) {
		int length = buffer.length();
		int suffix = str.length();
		if (suffix == 0 || suffix > MAX_SUFFIX || suffix > length) {
			return buffer.lastIndexOf(str, fromIndex);
		}
		Cache cache = CACHE.get();
		cache.load(buffer, length, fromIndex);
		char[] chars = cache.chars;
		for (int i = 0; i < suffix; i++) {
			if (chars[length - suffix + i] != str.charAt(i)) {
				return buffer.lastIndexOf(str, fromIndex);
			}
		}
		return cache.last[suffix];
	}

	private static final class Cache {

		char[] chars = new char[0];
		private char[] scratch = new char[0];
		private int length = -1;
		private int fromIndex;
		/** The index of the last occurrence at or before {@link #fromIndex} of the suffix of each length, or -1. */
		final int[] last = new int[MAX_SUFFIX + 1];

		void load(StringBuffer buffer, int length, int fromIndex) {
			if (scratch.length < length) {
				scratch = new char[Math.max(length, scratch.length * 2)];
			}
			buffer.getChars(0, length, scratch, 0);
			if (length == this.length && fromIndex == this.fromIndex
					&& Arrays.equals(scratch, 0, length, chars, 0, length)) {
				return;
			}
			char[] swap = chars;
			chars = scratch;
			scratch = swap;
			this.length = length;
			this.fromIndex = fromIndex;
			findSuffixes();
		}

		/**
		 * For each end {@code e} of an occurrence, from the right, finds the length {@code k} of the longest common
		 * suffix of the history up to {@code e} and the whole history: all the suffixes up to {@code k} characters
		 * occur at {@code e - d}.
		 */
		private void findSuffixes() {
			int suffixes = Math.min(MAX_SUFFIX, length);
			Arrays.fill(last, -1);
			int missing = suffixes;
			for (int e = (int) Math.min(length, (long) fromIndex + suffixes); e > 0 && missing > 0; e--) {
				int limit = Math.min(suffixes, e);
				int k = 0;
				while (k < limit && chars[e - 1 - k] == chars[length - 1 - k]) {
					k++;
				}
				for (int d = 1; d <= k; d++) {
					if (last[d] < 0 && e - d <= fromIndex) {
						last[d] = e - d;
						missing--;
					}
				}
			}
		}
	}
}
