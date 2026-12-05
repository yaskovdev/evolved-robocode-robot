package evolved.simulator.host;

import java.util.Arrays;

/**
 * A faster {@code StringBuffer.lastIndexOf(String, int)} for pattern matching robots whose history buffers are only
 * appended to, e.g. arthord.NanoSatan: the class loader of robots redirects the calls of the classes in
 * {@link #APPEND_ONLY} here. These robots look for the last occurrence of the latest few characters of the history in
 * the history, trying shorter and shorter suffixes until one occurs, and every failed try scans the whole history.
 * Here, one scan, over the occurrences of the last character only, finds the last occurrences of all the suffixes up to
 * {@link #MAX_SUFFIX} characters, and the following calls for the same buffer length and start index use these. The
 * result is always the one of {@code StringBuffer.lastIndexOf}, provided that the buffer is only appended to.
 */
public final class RobotStrings {

	/** The classes whose calls are redirected: they never change the characters already in their buffers. */
	static final String[] APPEND_ONLY = { "arthord/NanoSatan" };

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

		private StringBuffer buffer;
		char[] chars = new char[1024];
		private int length;
		/** The previous position of the same character as at each position, or -1. */
		private int[] previous = new int[1024];
		/** The last position of each character, or -1. */
		private final int[] latest = new int[Character.MAX_VALUE + 1];
		private int fromIndex;
		private boolean found;
		/** The index of the last occurrence at or before {@link #fromIndex} of the suffix of each length, or -1. */
		final int[] last = new int[MAX_SUFFIX + 1];

		void load(StringBuffer buffer, int length, int fromIndex) {
			if (buffer != this.buffer || length < this.length) {
				this.buffer = buffer;
				this.length = 0;
				Arrays.fill(latest, -1);
			}
			if (length != this.length) {
				append(length);
				found = false;
			}
			if (!found || fromIndex != this.fromIndex) {
				this.fromIndex = fromIndex;
				findSuffixes();
				found = true;
			}
		}

		private void append(int length) {
			if (chars.length < length) {
				int capacity = Math.max(length, chars.length * 2);
				chars = Arrays.copyOf(chars, capacity);
				previous = Arrays.copyOf(previous, capacity);
			}
			buffer.getChars(this.length, length, chars, this.length);
			for (int i = this.length; i < length; i++) {
				previous[i] = latest[chars[i]];
				latest[chars[i]] = i;
			}
			this.length = length;
		}

		/**
		 * For each end {@code e} of an occurrence, from the right, finds the length {@code k} of the longest common
		 * suffix of the history up to {@code e} and the whole history: all the suffixes up to {@code k} characters
		 * occur at {@code e - d}. Only the ends after an occurrence of the last character have {@code k > 0}.
		 */
		private void findSuffixes() {
			int suffixes = Math.min(MAX_SUFFIX, length);
			Arrays.fill(last, -1);
			int missing = suffixes;
			int maxEnd = (int) Math.min(length, (long) fromIndex + suffixes);
			int p = latest[chars[length - 1]];
			while (p >= 0 && p >= maxEnd) {
				p = previous[p];
			}
			for (; p >= 0 && missing > 0; p = previous[p]) {
				int e = p + 1;
				int limit = Math.min(suffixes, e);
				int k = 1;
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
