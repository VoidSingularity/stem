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

package net.mcberry.stem.model;

import java.util.List;
import java.util.Map;

public class MinecraftVersionInfo {
    public AssetIndexInfo assetIndex;
    public String assets;
    public Map<String, DownloadInfo> downloads;
    public String id;
    public List<Library> libraries;
    public String mainClass;
    public String minecraftArguments;
    public int minimumLauncherVersion;
    public String releaseTime;
    public String time;
    public String type;
    public Map<String, List<Argument>> arguments;

    public static class AssetIndexInfo {
        public String id;
        public String sha1;
        public int size;
        public int totalSize;
        public String url;
    }

    public static class DownloadInfo {
        public String sha1;
        public int size;
        public String url;
    }

    public static class Library {
        public String name;
        public List<Rule> rules;
        public Map<String, Artifact> downloads;
        public Map<String, String> natives;
        public ExtractInfo extract;

        public boolean isNative() {
            return natives != null && !natives.isEmpty();
        }
    }

    public static class Rule {
        public String action;
        public OSCondition os;
        public Map<String, Boolean> features;
    }

    public static class OSCondition {
        public String name;
        public String version;
        public String arch;
    }

    public static class Artifact {
        public String path;
        public String sha1;
        public int size;
        public String url;
    }

    public static class ExtractInfo {
        public List<String> exclude;
    }

    public static class Argument {
        public Object value;
        public List<String> values;
        public List<Rule> rules;

        public boolean isSimpleString() {
            return value instanceof String && rules == null;
        }

        public String getStringValue() {
            if (value instanceof String) {
                return (String) value;
            }
            return null;
        }

        @SuppressWarnings("unchecked")
        public List<String> getListValue() {
            if (value instanceof List) {
                return (List<String>) value;
            }
            if (values != null) {
                return values;
            }
            return null;
        }
    }
}