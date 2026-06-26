/**
 * MIT License
 * <p>
 * Copyright (c) 2026 VoidSingularity
 * <p>
 * Permission is hereby granted, free of charge, to any person obtaining a copy
 * of this software and associated documentation files (the "Software"), to deal
 * in the Software without restriction, including without limitation the rights
 * to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
 * copies of the Software, and to permit persons to whom the Software is
 * furnished to do so, subject to the following conditions:
 * <p>
 * The above copyright notice and this permission notice shall be included in all
 * copies or substantial portions of the Software.
 * <p>
 * THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
 * IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
 * FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
 * AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
 * LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
 * OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
 * SOFTWARE.
 */

package net.mcberry.stem.util;

public final class VersionUtil {

    private VersionUtil() {
    }

    public static int compareVersions(String v1, String v2) {
        String[] parts1 = v1.split("-");
        String[] parts2 = v2.split("-");

        int numCompare = compareNumericParts(parts1[0], parts2[0]);
        if (numCompare != 0) {
            return numCompare;
        }

        String suffix1 = parts1.length > 1 ? parts1[1] : "";
        String suffix2 = parts2.length > 1 ? parts2[1] : "";

        if (suffix1.isEmpty() && suffix2.isEmpty()) {
            return 0;
        }
        if (suffix1.isEmpty()) {
            return 1;
        }
        if (suffix2.isEmpty()) {
            return -1;
        }

        return compareSuffix(suffix1, suffix2);
    }

    private static int compareNumericParts(String n1, String n2) {
        String[] segs1 = n1.split("\\.");
        String[] segs2 = n2.split("\\.");
        int maxLen = Math.max(segs1.length, segs2.length);
        for (int i = 0; i < maxLen; i++) {
            int a = i < segs1.length ? Integer.parseInt(segs1[i]) : 0;
            int b = i < segs2.length ? Integer.parseInt(segs2[i]) : 0;
            if (a != b) {
                return Integer.compare(a, b);
            }
        }
        return 0;
    }

    private static int compareSuffix(String s1, String s2) {
        String s1Type = extractSuffixType(s1);
        String s2Type = extractSuffixType(s2);
        int s1Num = extractSuffixNumber(s1);
        int s2Num = extractSuffixNumber(s2);

        int typeCompare = s1Type.compareTo(s2Type);
        if (typeCompare != 0) {
            return typeCompare;
        }
        return Integer.compare(s1Num, s2Num);
    }

    private static String extractSuffixType(String suffix) {
        StringBuilder sb = new StringBuilder();
        for (char c : suffix.toCharArray()) {
            if (Character.isDigit(c)) {
                break;
            }
            sb.append(c);
        }
        return sb.toString();
    }

    private static int extractSuffixNumber(String suffix) {
        StringBuilder sb = new StringBuilder();
        boolean foundDigit = false;
        for (char c : suffix.toCharArray()) {
            if (Character.isDigit(c)) {
                foundDigit = true;
                sb.append(c);
            } else if (foundDigit) {
                break;
            }
        }
        return sb.isEmpty() ? 0 : Integer.parseInt(sb.toString());
    }
}