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

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import net.mcberry.stem.ArgsTransformer;
import net.mcberry.stem.model.ArgumentDeserializer;
import net.mcberry.stem.model.MinecraftVersionInfo;
import org.gradle.api.DefaultTask;
import org.gradle.api.file.ConfigurableFileCollection;
import org.gradle.api.file.ProjectLayout;
import org.gradle.api.provider.Property;
import org.gradle.api.tasks.*;
import org.gradle.process.ExecOperations;
import org.gradle.work.DisableCachingByDefault;

import javax.inject.Inject;

import net.mcberry.stem.util.ArgumentResolver;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

@DisableCachingByDefault(because = "Stem tasks are not cacheable")
public abstract class RunClientTask extends DefaultTask {

    private static final Gson GSON = new GsonBuilder()
            .registerTypeAdapter(MinecraftVersionInfo.Argument.class, new ArgumentDeserializer())
            .create();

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

    @org.gradle.api.tasks.Optional
    @Input
    public abstract Property<String> getPlayerName();

    @org.gradle.api.tasks.Optional
    @Input
    public abstract Property<String> getPlayerUuid();

    @Internal
    public abstract Property<ArgsTransformer> getArgsTransformer();

    @Inject
    public RunClientTask() {
        setGroup("stem");
        setDescription("Runs the Minecraft client in an isolated environment");
    }

    @Inject
    protected abstract ExecOperations getExecOperations();

    @Inject
    protected abstract ProjectLayout getProjectLayout();

    @TaskAction
    public void runClient() throws Exception {
        String mcVersion = getMcVersion().get();
        Path projectRoot = Path.of(getProjectRootPath().get());

        Path cacheDir = Path.of(getGradleUserHome().get(), "caches", "stem_mcdev", mcVersion);

        MinecraftVersionInfo versionInfo = GSON.fromJson(
                Files.readString(cacheDir.resolve("client.json")), MinecraftVersionInfo.class);

        Path runDir = projectRoot.resolve("run").resolve("client");

        Files.createDirectories(runDir);

        setupNatives(runDir);

        clearModsDirectory(runDir);
        copyExternalMods(runDir);
        copyProjectMods(runDir);
        copyProjectJar(runDir);

        List<String> jvmArgs = buildJvmArgs(versionInfo, runDir);
        List<String> programArgs = buildProgramArgs(versionInfo, projectRoot);
        String mainClass = versionInfo.mainClass;
        List<File> classpath = buildClasspath(cacheDir);

        ArgsTransformer transformer = getArgsTransformer().getOrNull();
        if (transformer != null) {
            mainClass = transformer.transform(jvmArgs, programArgs, classpath, mainClass, runDir.toFile());
        }

        getLogger().lifecycle("[Stem] Running Minecraft client {}", mcVersion);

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

    private void setupNatives(Path runDir) throws IOException {
        Path nativesDir = runDir.resolve("natives");
        Files.createDirectories(nativesDir);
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

    private List<String> buildJvmArgs(MinecraftVersionInfo info, Path runDir) {
        List<String> args = new ArrayList<>();

        // Resolve JVM args from version.json, filtering by OS rules and substituting variables
        if (info.arguments != null && info.arguments.containsKey("jvm")) {
            Map<String, String> vars = new HashMap<>();
            vars.put("natives_directory", runDir.resolve("natives").toString());
            vars.put("launcher_name", "stem");
            vars.put("launcher_version", "1.0");
            vars.put("classpath", ""); // handled by javaexec.setClasspath, not here

            List<String> jsonArgs = ArgumentResolver.resolveJvmArgs(info.arguments.get("jvm"), vars);
            boolean skipNext = false;
            for (String arg : jsonArgs) {
                if (skipNext) {
                    skipNext = false;
                    continue;
                }
                if ("-cp".equals(arg) || "-classpath".equals(arg)) {
                    skipNext = true;
                    continue;
                }
                args.add(arg);
            }
        }

        return args;
    }

    private List<String> buildProgramArgs(MinecraftVersionInfo info, Path projectRoot) {
        Path runDir = projectRoot.resolve("run").resolve("client");
        Path assetsDir = Path.of(getGradleUserHome().get(), "caches", "stem_mcdev", "assets");
        String assetIndex = info.assets != null ? info.assets : info.assetIndex.id;

        String playerName = getPlayerName().getOrElse("Player");
        String playerUuid = getPlayerUuid().getOrElse("8667ba71-b85a-4000-8000-000000000001");

        Path configFile = projectRoot.resolve("config.json");
        if (Files.exists(configFile)) {
            try {
                JsonObject config = GSON.fromJson(Files.readString(configFile), JsonObject.class);
                if (config.has("playerName")) {
                    playerName = config.get("playerName").getAsString();
                }
                if (config.has("playerUuid")) {
                    playerUuid = config.get("playerUuid").getAsString();
                }
            } catch (IOException ignored) {
            }
        }

        Map<String, String> vars = new HashMap<>();
        vars.put("auth_player_name", playerName);
        vars.put("auth_uuid", playerUuid);
        vars.put("version_name", info.id);
        vars.put("game_directory", runDir.toString());
        vars.put("assets_root", assetsDir.toString());
        vars.put("assets_index_name", assetIndex);
        vars.put("auth_access_token", "0");
        vars.put("clientid", "stem");
        vars.put("auth_xuid", "stem");
        vars.put("user_type", "msa");
        vars.put("version_type", "stem");

        List<String> args = new ArrayList<>();
        if (info.arguments != null && info.arguments.containsKey("game")) {
            args.addAll(ArgumentResolver.resolveGameArgs(info.arguments.get("game"), vars));
        }

        return args;
    }

    private List<File> buildClasspath(Path cacheDir) {
        List<File> classpath = new ArrayList<>();

        classpath.addAll(getStemLibraries().getFiles());

        Path clientJar = cacheDir.resolve("client.jar");
        if (Files.exists(clientJar)) {
            classpath.add(clientJar.toFile());
        }

        return classpath;
    }
}