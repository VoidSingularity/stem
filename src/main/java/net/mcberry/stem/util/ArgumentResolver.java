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

import net.mcberry.stem.model.MinecraftVersionInfo;

import java.util.*;

/**
 * Resolves JVM and game arguments from Minecraft version JSON,
 * evaluating OS rules and substituting variables.
 */
public final class ArgumentResolver {

    private ArgumentResolver() {
    }

    private static final String OS_NAME = System.getProperty("os.name").toLowerCase();
    private static final String OS_ARCH = System.getProperty("os.arch").toLowerCase();

    /**
     * Resolve JVM arguments from version JSON, filtering by OS rules
     * and substituting variables.
     */
    public static List<String> resolveJvmArgs(
            List<MinecraftVersionInfo.Argument> arguments,
            Map<String, String> vars) {
        return resolveArgs(arguments, vars);
    }

    /**
     * Resolve game (program) arguments from version JSON, filtering by
     * OS rules and substituting variables.
     */
    public static List<String> resolveGameArgs(
            List<MinecraftVersionInfo.Argument> arguments,
            Map<String, String> vars) {
        return resolveArgs(arguments, vars);
    }

    private static List<String> resolveArgs(
            List<MinecraftVersionInfo.Argument> arguments,
            Map<String, String> vars) {
        List<String> result = new ArrayList<>();
        if (arguments == null) return result;

        for (MinecraftVersionInfo.Argument arg : arguments) {
            if (!evaluateRules(arg.rules)) {
                continue;
            }

            Object value = arg.value;
            if (value instanceof String) {
                result.add(substitute((String) value, vars));
            } else if (value instanceof List) {
                @SuppressWarnings("unchecked")
                List<String> list = (List<String>) value;
                for (String item : list) {
                    result.add(substitute(item, vars));
                }
            }
        }
        return result;
    }

    /**
     * Evaluate Minecraft version JSON rules against the current OS.
     * Default: allow if no rules. If rules exist, start excluded and
     * allow/disallow based on rule matches.
     */
    private static boolean evaluateRules(List<MinecraftVersionInfo.Rule> rules) {
        if (rules == null || rules.isEmpty()) {
            return true;
        }

        boolean allowed = false;
        for (MinecraftVersionInfo.Rule rule : rules) {
            if (ruleMatches(rule)) {
                if ("allow".equals(rule.action)) {
                    allowed = true;
                } else if ("disallow".equals(rule.action)) {
                    allowed = false;
                }
            }
        }
        return allowed;
    }

    private static boolean ruleMatches(MinecraftVersionInfo.Rule rule) {
        // Check OS condition
        if (rule.os != null) {
            if (rule.os.name != null && !matchesOsName(rule.os.name)) {
                return false;
            }
            if (rule.os.arch != null && !matchesOsArch(rule.os.arch)) {
                return false;
            }
            // version/versionRange: skip for simplicity, rarely used
        }

        // Check features: all features must be present
        if (rule.features != null && !rule.features.isEmpty()) {
            // We don't enable any special features by default
            for (Map.Entry<String, Boolean> entry : rule.features.entrySet()) {
                if (entry.getValue() && !hasFeature(entry.getKey())) {
                    return false;
                }
            }
        }

        return true;
    }

    private static boolean matchesOsName(String name) {
        return switch (name) {
            case "windows" -> OS_NAME.contains("windows");
            case "osx", "macos" -> OS_NAME.contains("mac") || OS_NAME.contains("osx");
            case "linux" -> OS_NAME.contains("linux");
            default -> false;
        };
    }

    private static boolean matchesOsArch(String arch) {
        return switch (arch) {
            case "x86" -> OS_ARCH.contains("amd64") || OS_ARCH.contains("x86_64") || OS_ARCH.contains("x86");
            case "arm64" -> OS_ARCH.contains("aarch64") || OS_ARCH.contains("arm64");
            default -> false;
        };
    }

    private static boolean hasFeature(String feature) {
        return false; // no special features enabled by default
    }

    /**
     * Substitute ${variable} placeholders in the string.
     */
    private static String substitute(String input, Map<String, String> vars) {
        if (input == null || !input.contains("${")) {
            return input;
        }

        StringBuilder result = new StringBuilder();
        int i = 0;
        while (i < input.length()) {
            int dollar = input.indexOf("${", i);
            if (dollar == -1) {
                result.append(input, i, input.length());
                break;
            }
            result.append(input, i, dollar);
            int end = input.indexOf('}', dollar + 2);
            if (end == -1) {
                result.append(input.substring(dollar));
                break;
            }
            String key = input.substring(dollar + 2, end);
            String value = vars.getOrDefault(key, "");
            result.append(value);
            i = end + 1;
        }
        return result.toString();
    }
}