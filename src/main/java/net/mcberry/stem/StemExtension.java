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

package net.mcberry.stem;

import org.gradle.api.Action;
import org.gradle.api.provider.Property;

import java.util.ArrayList;
import java.util.List;

public abstract class StemExtension {

    public abstract Property<String> getMinecraftVersion();

    public void minecraftVersion(String version) {
        getMinecraftVersion().set(version);
    }

    public abstract Property<String> getOnlyInReportFile();

    public abstract Property<String> getPlayerName();

    public void playerName(String name) {
        getPlayerName().set(name);
    }

    public abstract Property<String> getPlayerUuid();

    public abstract Property<String> getModsDir();

    private final List<ExternalMod> externalMods = new ArrayList<>();

    private ArgsTransformer argsTransformer;

    public void transformArgs(ArgsTransformer transformer) {
        this.argsTransformer = transformer;
    }

    public ArgsTransformer getArgsTransformer() {
        return argsTransformer;
    }

    public void externalMod(Action<ExternalMod> action) {
        ExternalMod mod = new ExternalMod();
        action.execute(mod);
        externalMods.add(mod);
    }

    public List<ExternalMod> getExternalMods() {
        return externalMods;
    }

    private ProjectMod projectMod;

    public void projectMod(Action<ProjectMod> action) {
        if (projectMod == null) {
            projectMod = new ProjectMod();
        }
        action.execute(projectMod);
    }

    public ProjectMod getProjectMod() {
        return projectMod;
    }

    public static class ExternalMod {
        private Object dependencyNotation;

        public void setDependency(Object dependencyNotation) {
            this.dependencyNotation = dependencyNotation;
        }

        public Object getDependency() {
            return dependencyNotation;
        }
    }

    public static class ProjectMod {
        private String archiveTaskName = "jar";

        public void setArchiveTask(String name) {
            this.archiveTaskName = name;
        }

        public String getArchiveTask() {
            return archiveTaskName;
        }
    }
}