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

package net.mcberry.stem.task;

import net.mcberry.stem.ArgsTransformer;
import org.gradle.api.DefaultTask;
import org.gradle.api.file.ConfigurableFileCollection;
import org.gradle.api.file.ProjectLayout;
import org.gradle.api.provider.Property;
import org.gradle.api.tasks.*;
import org.gradle.process.ExecOperations;
import org.gradle.work.DisableCachingByDefault;

import javax.inject.Inject;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

@DisableCachingByDefault(because = "Stem tasks are not cacheable")
public abstract class RunServerTask extends DefaultTask {

    @Input
    public abstract Property<String> getMcVersion();

    @Input
    public abstract Property<String> getProjectRootPath();

    @Input
    public abstract Property<String> getGradleUserHome();

    @Classpath
    public abstract ConfigurableFileCollection getStemLibraries();

    @InputFiles
    @PathSensitive(PathSensitivity.RELATIVE)
    public abstract ConfigurableFileCollection getExternalModJars();

    @Input
    public abstract Property<String> getProjectModsDirPath();

    @InputFiles
    @PathSensitive(PathSensitivity.RELATIVE)
    public abstract ConfigurableFileCollection getProjectModJar();

    @Internal
    public abstract Property<ArgsTransformer> getArgsTransformer();

    @Inject
    public RunServerTask() {
        setGroup("stem");
        setDescription("Runs the Minecraft server in an isolated environment");
    }

    @Inject
    protected abstract ExecOperations getExecOperations();

    @Inject
    protected abstract ProjectLayout getProjectLayout();

    @TaskAction
    public void runServer() throws Exception {
        String mcVersion = getMcVersion().get();
        Path projectRoot = Path.of(getProjectRootPath().get());

        Path cacheDir = Path.of(getGradleUserHome().get(), "caches", "stem_mcdev", mcVersion);

        Path runDir = projectRoot.resolve("run").resolve("server");

        Files.createDirectories(runDir);

        clearModsDirectory(runDir);
        copyExternalMods(runDir);
        copyProjectMods(runDir);
        copyProjectJar(runDir);

        List<String> jvmArgs = new ArrayList<>();
        List<String> programArgs = new ArrayList<>();
        String mainClass = "net.minecraft.bundler.Main";
        List<File> classpath = buildClasspath(cacheDir);

        ArgsTransformer transformer = getArgsTransformer().getOrNull();
        if (transformer != null) {
            mainClass = transformer.transform(jvmArgs, programArgs, classpath, mainClass, runDir.toFile());
        }

        getLogger().lifecycle("[Stem] Running Minecraft server {}", mcVersion);

        final String finalMainClass = mainClass;
        getExecOperations().javaexec(spec -> {
            spec.setWorkingDir(runDir.toFile());
            spec.getMainClass().set(finalMainClass);
            spec.jvmArgs(jvmArgs);
            spec.args(programArgs);
            spec.setClasspath(getProjectLayout().files(classpath.toArray()));
            spec.setStandardInput(System.in);
        });
    }

    private void clearModsDirectory(Path runDir) throws IOException {
        Path modsDir = runDir.resolve("mods");
        if (Files.exists(modsDir)) {
            try (var stream = Files.walk(modsDir)) {
                stream.sorted(Comparator.reverseOrder())
                        .forEach(path -> {
                            try {
                                Files.deleteIfExists(path);
                            } catch (IOException ignored) {
                            }
                        });
            }
        }
    }

    private void copyExternalMods(Path runDir) throws IOException {
        Path modsDir = runDir.resolve("mods");
        Files.createDirectories(modsDir);

        for (File file : getExternalModJars().getFiles()) {
            if (file.getName().endsWith(".jar")) {
                Path dest = modsDir.resolve(file.getName());
                Files.copy(file.toPath(), dest);
            }
        }
    }

    private void copyProjectMods(Path runDir) throws IOException {
        Path modsDir = runDir.resolve("mods");
        Files.createDirectories(modsDir);

        File modsDirFile = new File(getProjectModsDirPath().get());
        if (modsDirFile.exists() && modsDirFile.isDirectory()) {
            File[] jars = modsDirFile.listFiles(f -> f.getName().endsWith(".jar"));
            if (jars != null) {
                for (File jar : jars) {
                    Path dest = modsDir.resolve(jar.getName());
                    Files.copy(jar.toPath(), dest);
                }
            }
        }
    }

    private void copyProjectJar(Path runDir) throws IOException {
        Path modsDir = runDir.resolve("mods");
        Files.createDirectories(modsDir);

        for (File file : getProjectModJar().getFiles()) {
            if (file.exists() && file.getName().endsWith(".jar")) {
                Path dest = modsDir.resolve(file.getName());
                Files.copy(file.toPath(), dest);
            }
        }
    }

    private List<File> buildClasspath(Path cacheDir) {
        List<File> classpath = new ArrayList<>();

        // Only server.jar — bundler.Main handles MC libraries from the libraries directory
        Path serverJar = cacheDir.resolve("server.jar");
        if (Files.exists(serverJar)) {
            classpath.add(serverJar.toFile());
        }

        return classpath;
    }
}