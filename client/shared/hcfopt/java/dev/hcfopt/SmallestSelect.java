package dev.hcfopt;

import java.util.Arrays;

/**
 * Finds the k-th smallest value without sorting everything.
 */
public final class SmallestSelect {
    private SmallestSelect() { }

    /**
     * Returns the value {@code a[k]} would have after {@code Arrays.sort(a, 0, n)}, found by quickselect.
     *
     * <p>Reorders {@code a[0, n)}. Sorts the remaining range if the partitions stay bad, so this never takes longer than n
     * log n.
     */
    public static long kth(long[] a, int n, int k) {
        if (k < 0 || k >= n) throw new IllegalArgumentException("k " + k + " outside 0.." + (n - 1));
        int lo = 0, hi = n - 1;
        int budget = 2 * (32 - Integer.numberOfLeadingZeros(n)) + 4;
        while (lo < hi) {
            if (budget-- == 0) {
                Arrays.sort(a, lo, hi + 1);
                return a[k];
            }
            long p = median(a[lo], a[(lo + hi) >>> 1], a[hi]);
            int i = lo, j = hi;
            while (i <= j) {
                while (a[i] < p) i++;
                while (a[j] > p) j--;
                if (i <= j) {
                    long t = a[i];
                    a[i++] = a[j];
                    a[j--] = t;
                }
            }
            // a[lo..j] <= p, a[i..hi] >= p, and everything in between equals p
            if (k <= j) hi = j;
            else if (k >= i) lo = i;
            else return a[k];
        }
        return a[k];
    }

    private static long median(long a, long b, long c) {
        if (a > b) { long t = a; a = b; b = t; }
        if (b > c) b = c;
        return Math.max(a, b);
    }
}
