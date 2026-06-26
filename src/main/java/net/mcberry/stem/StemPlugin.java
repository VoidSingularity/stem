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

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.mcberry.stem.model.ArgumentDeserializer;
import net.mcberry.stem.model.MinecraftVersionInfo;
import net.mcberry.stem.model.VersionManifest;
import net.mcberry.stem.task.ResetEnvironmentTask;
import net.mcberry.stem.task.RunClientTask;
import net.mcberry.stem.task.RunServerTask;
import net.mcberry.stem.task.SetupTask;
import net.mcberry.stem.util.DownloadUtil;
import org.gradle.api.Plugin;
import org.gradle.api.Project;
import org.gradle.api.artifacts.Configuration;
import org.gradle.api.plugins.JavaPlugin;
import org.gradle.api.tasks.TaskProvider;

import java.io.File;
import java.io.IOException;
import java.net.URL;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.CodeSource;
import java.util.LinkedHashSet;
import java.util.Set;

public class StemPlugin implements Plugin<Project> {

    private static final Gson GSON = new GsonBuilder()
            .registerTypeAdapter(MinecraftVersionInfo.Argument.class, new ArgumentDeserializer())
            .create();

    private static final String MANIFEST_URL = "https://piston-meta.mojang.com/mc/game/version_manifest_v2.json";

    @Override
    public void apply(Project project) {
        project.getPlugins().apply(JavaPlugin.class);

        project.getRepositories().mavenCentral();

        Configuration libConfig = project.getConfigurations().create("stemLibraries");
        libConfig.setDescription("Minecraft libraries resolved by Stem plugin");
        libConfig.setVisible(false);
        libConfig.setCanBeConsumed(false);
        libConfig.setCanBeResolved(true);

        project.getConfigurations().getByName("compileOnly").extendsFrom(libConfig);

        addStemApiToProject(project);

        StemExtension extension = project.getExtensions().create("stem", StemExtension.class);

        TaskProvider<SetupTask> setupTask = project.getTasks().register("setup", SetupTask.class);

        TaskProvider<RunClientTask> runClientTask = project.getTasks().register("runClient", RunClientTask.class, task -> {
            task.dependsOn(setupTask);
        });

        TaskProvider<RunServerTask> runServerTask = project.getTasks().register("runServer", RunServerTask.class, task -> {
            task.dependsOn(setupTask);
        });

        project.getTasks().register("resetEnvironment", ResetEnvironmentTask.class);

        project.afterEvaluate(p -> {
            configureRunTaskDependencies(p, extension, runClientTask, runServerTask);
            resolveLibraries(p, extension);
            excludeRunFromJar(p);
            setupIdeaConfig(p, extension);
            configureTaskProperties(p, extension, setupTask, runClientTask, runServerTask);
            configureResetTask(p);
            // Ensure merged.jar exists before compilation
            project.getTasks().named("compileJava").configure(t -> t.dependsOn(setupTask));
        });
    }

    private void addStemApiToProject(Project project) {
        try {
            CodeSource codeSource = StemPlugin.class.getProtectionDomain().getCodeSource();
            if (codeSource != null) {
                URL location = codeSource.getLocation();
                String path = location.getPath();
                if (path.endsWith(".jar") || path.endsWith("/") || path.contains("classes")) {
                    project.getDependencies().add("implementation", project.files(path));
                }
            }
        } catch (Exception ignored) {
        }
    }

    private void configureResetTask(Project project) {
        project.getTasks().named("resetEnvironment", ResetEnvironmentTask.class, task -> {
            task.getProjectRootPath().set(project.getRootDir().getAbsolutePath());
        });
    }

    private void configureTaskProperties(Project project, StemExtension ext,
                                         TaskProvider<SetupTask> setup,
                                         TaskProvider<RunClientTask> runClient,
                                         TaskProvider<RunServerTask> runServer) {
        String gradleUserHome = project.getGradle().getGradleUserHomeDir().getAbsolutePath();
        String rootDir = project.getRootDir().getAbsolutePath();
        Configuration stemLibs = project.getConfigurations().getByName("stemLibraries");

        Set<File> externalModFiles = resolveExternalMods(project, ext);

        StemExtension.ProjectMod projectMod = ext.getProjectMod();
        File modsDir = new File(rootDir, ext.getModsDir().getOrElse("mods"));

        setup.configure(task -> {
            task.getMcVersion().set(ext.getMinecraftVersion());
            task.getGradleUserHome().set(gradleUserHome);
            task.getProjectRootPath().set(rootDir);
            task.getOnlyInReportFile().set(ext.getOnlyInReportFile());
        });

        runClient.configure(task -> {
            configureRunTask(task, ext, rootDir, gradleUserHome, stemLibs, externalModFiles, modsDir, projectMod, project);
            task.getPlayerName().set(ext.getPlayerName());
            task.getPlayerUuid().set(ext.getPlayerUuid());
        });

        runServer.configure(task -> {
            configureRunTask(task, ext, rootDir, gradleUserHome, stemLibs, externalModFiles, modsDir, projectMod, project);
        });
    }

    private void configureRunTask(Object task, StemExtension ext, String rootDir,
                                  String gradleUserHome, Configuration stemLibs,
                                  Set<File> externalModFiles, File modsDir,
                                  StemExtension.ProjectMod projectMod, Project project) {
        if (task instanceof RunClientTask clientTask) {
            clientTask.notCompatibleWithConfigurationCache("ArgsTransformer may capture non-serializable references");
            clientTask.getMcVersion().set(ext.getMinecraftVersion());
            clientTask.getProjectRootPath().set(rootDir);
            clientTask.getGradleUserHome().set(gradleUserHome);
            clientTask.getStemLibraries().from(stemLibs);
            for (File f : externalModFiles) {
                clientTask.getExternalModJars().from(f);
            }
            clientTask.getProjectModsDirPath().set(modsDir.getAbsolutePath());
            if (projectMod != null) {
                String archiveTaskName = projectMod.getArchiveTask();
                if (archiveTaskName != null && !archiveTaskName.isEmpty()) {
                    clientTask.getProjectModJar().from(
                            project.getTasks().named(archiveTaskName));
                }
            }
            if (ext.getArgsTransformer() != null) {
                clientTask.getArgsTransformer().set(ext.getArgsTransformer());
            }
        } else if (task instanceof RunServerTask serverTask) {
            serverTask.notCompatibleWithConfigurationCache("ArgsTransformer may capture non-serializable references");
            serverTask.getMcVersion().set(ext.getMinecraftVersion());
            serverTask.getProjectRootPath().set(rootDir);
            serverTask.getGradleUserHome().set(gradleUserHome);
            serverTask.getStemLibraries().from(stemLibs);
            for (File f : externalModFiles) {
                serverTask.getExternalModJars().from(f);
            }
            serverTask.getProjectModsDirPath().set(modsDir.getAbsolutePath());
            if (projectMod != null) {
                String archiveTaskName = projectMod.getArchiveTask();
                if (archiveTaskName != null && !archiveTaskName.isEmpty()) {
                    serverTask.getProjectModJar().from(
                            project.getTasks().named(archiveTaskName));
                }
            }
            if (ext.getArgsTransformer() != null) {
                serverTask.getArgsTransformer().set(ext.getArgsTransformer());
            }
        }
    }

    private Set<File> resolveExternalMods(Project project, StemExtension ext) {
        Set<File> modFiles = new LinkedHashSet<>();
        for (StemExtension.ExternalMod mod : ext.getExternalMods()) {
            try {
                Configuration detached = project.getConfigurations()
                        .detachedConfiguration(project.getDependencies().create(mod.getDependency()));
                modFiles.addAll(detached.resolve());
            } catch (Exception e) {
                project.getLogger().warn("[Stem] Failed to resolve external mod dependency: {}", e.getMessage());
            }
        }
        return modFiles;
    }

    private void resolveLibraries(Project project, StemExtension ext) {
        String mcVersion = ext.getMinecraftVersion().getOrElse("");
        if (mcVersion.isEmpty()) return;

        Path cacheDir = project.getGradle().getGradleUserHomeDir().toPath()
                .resolve("caches").resolve("stem_mcdev").resolve(mcVersion);
        Path clientJsonPath = cacheDir.resolve("client.json");
        Path globalLibsDir = project.getGradle().getGradleUserHomeDir().toPath()
                .resolve("caches").resolve("stem_mcdev").resolve("libraries");

        if (!Files.exists(clientJsonPath)) {
            try {
                Files.createDirectories(cacheDir);
                String manifestJson = DownloadUtil.downloadString(MANIFEST_URL);
                VersionManifest manifest = GSON.fromJson(manifestJson, VersionManifest.class);
                for (VersionManifest.VersionEntry entry : manifest.versions) {
                    if (entry.id.equals(mcVersion)) {
                        DownloadUtil.downloadFile(entry.url, clientJsonPath);
                        break;
                    }
                }
            } catch (Exception e) {
                project.getLogger().warn("[Stem] Failed to download client.json during configuration: {}", e.getMessage());
                return;
            }
        }

        try {
            MinecraftVersionInfo versionInfo = GSON.fromJson(
                    Files.readString(clientJsonPath), MinecraftVersionInfo.class);

            String osName = getOsName();
            String osArch = System.getProperty("os.arch").contains("64") ? "64" : "32";

            for (MinecraftVersionInfo.Library lib : versionInfo.libraries) {
                if (!isLibraryAllowed(lib, osName, osArch)) continue;

                if (lib.downloads != null && lib.downloads.containsKey("artifact")) {
                    MinecraftVersionInfo.Artifact artifact = lib.downloads.get("artifact");
                    if (artifact.url != null && artifact.path != null) {
                        Path jarFile = globalLibsDir.resolve(artifact.path);
                        boolean needsDownload = true;
                        if (Files.exists(jarFile)) {
                            if (artifact.sha1 != null && !artifact.sha1.isEmpty()) {
                                try {
                                    String actualSha1 = DownloadUtil.computeSha1(jarFile);
                                    if (artifact.sha1.equalsIgnoreCase(actualSha1)) {
                                        needsDownload = false;
                                    } else {
                                        Files.delete(jarFile);
                                    }
                                } catch (Exception e) {
                                    Files.deleteIfExists(jarFile);
                                }
                            } else {
                                needsDownload = false;
                            }
                        }
                        if (needsDownload) {
                            try {
                                DownloadUtil.downloadFileWithSha1(artifact.url, jarFile, artifact.sha1);
                            } catch (Exception e) {
                                project.getLogger().warn("[Stem] Failed to download library {}: {}", lib.name, e.getMessage());
                                continue;
                            }
                        }
                        project.getDependencies().add("stemLibraries", project.files(jarFile.toFile()));
                    }
                }
            }

            Path mergedJar = cacheDir.resolve("merged").resolve("merged.jar");
            project.getDependencies().add("compileOnly", project.files(mergedJar.toFile()));
        } catch (Exception e) {
            project.getLogger().warn("[Stem] Failed to resolve libraries: {}", e.getMessage());
        }
    }

    private boolean isLibraryAllowed(MinecraftVersionInfo.Library lib, String osName, String osArch) {
        if (lib.rules == null || lib.rules.isEmpty()) return true;

        boolean allowed = true;
        for (MinecraftVersionInfo.Rule rule : lib.rules) {
            boolean ruleApplies = true;
            if (rule.os != null) {
                ruleApplies = matchesOs(rule.os, osName, osArch);
            }
            if (rule.features != null) {
                ruleApplies = false;
            }
            if (ruleApplies) {
                allowed = "allow".equals(rule.action);
            }
        }
        return allowed;
    }

    private boolean matchesOs(MinecraftVersionInfo.OSCondition os, String osName, String osArch) {
        if (os.name != null && !os.name.equals(osName)) return false;
        if (os.arch != null && !os.arch.equals(osArch)) return false;
        return true;
    }

    private String getOsName() {
        String os = System.getProperty("os.name").toLowerCase();
        if (os.contains("win")) return "windows";
        if (os.contains("mac")) return "osx";
        return "linux";
    }

    private void configureRunTaskDependencies(Project project, StemExtension ext,
                                              TaskProvider<RunClientTask> runClient,
                                              TaskProvider<RunServerTask> runServer) {
        StemExtension.ProjectMod projectMod = ext.getProjectMod();
        if (projectMod != null) {
            String archiveTask = projectMod.getArchiveTask();
            if (archiveTask != null && !archiveTask.isEmpty()) {
                runClient.configure(task -> task.dependsOn(archiveTask));
                runServer.configure(task -> task.dependsOn(archiveTask));
            }
        }
    }

    private void excludeRunFromJar(Project project) {
        project.getTasks().withType(org.gradle.api.tasks.bundling.Jar.class).configureEach(jar -> {
            jar.exclude("run/**");
        });
    }

    private void setupIdeaConfig(Project project, StemExtension ext) {
        Path ideaDir = project.getRootDir().toPath().resolve(".idea");
        try {
            Files.createDirectories(ideaDir);
        } catch (IOException e) {
            return;
        }

        Path miscXml = ideaDir.resolve("misc.xml");
        if (!Files.exists(miscXml)) {
            try {
                String content = "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n"
                        + "<project version=\"4\">\n"
                        + "  <component name=\"ProjectRootManager\" version=\"2\" "
                        + "languageLevel=\"JDK_25\" default=\"true\" "
                        + "project-jdk-name=\"25\" project-jdk-type=\"JavaSDK\" />\n"
                        + "</project>\n";
                Files.writeString(miscXml, content);
            } catch (IOException ignored) {
            }
        }

        Path gradleXml = ideaDir.resolve("gradle.xml");
        if (!Files.exists(gradleXml)) {
            try {
                String content = "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n"
                        + "<project version=\"4\">\n"
                        + "  <component name=\"GradleSettings\">\n"
                        + "    <option name=\"linkedExternalProjectsSettings\">\n"
                        + "      <GradleProjectSettings>\n"
                        + "        <option name=\"externalProjectPath\" value=\"$PROJECT_DIR$\" />\n"
                        + "        <option name=\"gradleJvm\" value=\"25\" />\n"
                        + "        <option name=\"modules\">\n"
                        + "          <set>\n"
                        + "            <option value=\"$PROJECT_DIR$\" />\n"
                        + "          </set>\n"
                        + "        </option>\n"
                        + "      </GradleProjectSettings>\n"
                        + "    </option>\n"
                        + "  </component>\n"
                        + "</project>\n";
                Files.writeString(gradleXml, content);
            } catch (IOException ignored) {
            }
        }
    }
}