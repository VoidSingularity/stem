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
import net.mcberry.stem.model.ArgumentDeserializer;
import net.mcberry.stem.model.AssetIndex;
import net.mcberry.stem.model.MinecraftVersionInfo;
import net.mcberry.stem.model.VersionManifest;
import net.mcberry.stem.util.DownloadUtil;
import net.mcberry.stem.util.JarUtil;
import net.mcberry.stem.util.MergeUtil;
import net.mcberry.stem.util.VersionUtil;
import org.gradle.api.DefaultTask;
import org.gradle.api.provider.Property;
import org.gradle.api.tasks.Input;
import org.gradle.api.tasks.Optional;
import org.gradle.api.tasks.TaskAction;
import org.gradle.work.DisableCachingByDefault;

import javax.inject.Inject;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

@DisableCachingByDefault(because = "Stem tasks are not cacheable")
public abstract class SetupTask extends DefaultTask {

    private static final String MANIFEST_URL = "https://piston-meta.mojang.com/mc/game/version_manifest_v2.json";
    private static final String MINIMUM_VERSION = "26.1-snapshot-1";
    private static final Gson GSON = new GsonBuilder()
            .registerTypeAdapter(MinecraftVersionInfo.Argument.class, new ArgumentDeserializer())
            .create();

    @Input
    public abstract Property<String> getMcVersion();

    @Input
    public abstract Property<String> getGradleUserHome();

    @Input
    public abstract Property<String> getProjectRootPath();

    @Optional
    @Input
    public abstract Property<String> getOnlyInReportFile();

    @Inject
    public SetupTask() {
        setGroup("stem");
        setDescription("Initializes Minecraft development environment");
    }

    @TaskAction
    public void setup() throws Exception {
        String mcVersion = getMcVersion().get();

        if (mcVersion.isEmpty()) {
            throw new IllegalStateException("minecraftVersion must be set in build.gradle");
        }

        if (VersionUtil.compareVersions(mcVersion, MINIMUM_VERSION) < 0) {
            throw new IllegalStateException("Minecraft version must be at least " + MINIMUM_VERSION + ", got " + mcVersion);
        }

        Path cacheDir = Path.of(getGradleUserHome().get(), "caches", "stem_mcdev", mcVersion);
        Files.createDirectories(cacheDir);

        Path assetsCacheDir = Path.of(getGradleUserHome().get(), "caches", "stem_mcdev", "assets");
        Files.createDirectories(assetsCacheDir);

        getLogger().lifecycle("[Stem] Setting up Minecraft {}", mcVersion);

        String versionUrl = resolveVersionUrl(mcVersion);
        Path clientJsonPath = cacheDir.resolve("client.json");
        downloadClientJson(versionUrl, clientJsonPath);

        MinecraftVersionInfo versionInfo = GSON.fromJson(Files.readString(clientJsonPath), MinecraftVersionInfo.class);

        Path clientJarPath = cacheDir.resolve("client.jar");
        Path serverJarPath = cacheDir.resolve("server.jar");
        downloadJars(versionInfo, clientJarPath, serverJarPath);

        Path extractedServerDir = cacheDir.resolve("server-extracted");
        extractServerJar(serverJarPath, extractedServerDir);

        Path mergedDir = cacheDir.resolve("merged");
        Path onlyInReport = null;
        String reportFile = getOnlyInReportFile().getOrElse("");
        if (!reportFile.isEmpty()) {
            onlyInReport = Path.of(getProjectRootPath().get()).resolve(reportFile);
        }
        mergeClientAndServer(clientJarPath, serverJarPath, mergedDir, onlyInReport);

        downloadAssets(versionInfo, assetsCacheDir);

        getLogger().lifecycle("[Stem] Setup complete for Minecraft {}", mcVersion);
    }

    private String resolveVersionUrl(String mcVersion) throws IOException, InterruptedException {
        String manifestJson = DownloadUtil.downloadString(MANIFEST_URL);
        VersionManifest manifest = GSON.fromJson(manifestJson, VersionManifest.class);

        for (VersionManifest.VersionEntry entry : manifest.versions) {
            if (entry.id.equals(mcVersion)) {
                return entry.url;
            }
        }
        throw new IllegalStateException("Minecraft version " + mcVersion + " not found in version manifest");
    }

    private void downloadClientJson(String versionUrl, Path dest) throws IOException, InterruptedException {
        if (Files.exists(dest)) {
            return;
        }
        DownloadUtil.downloadFile(versionUrl, dest);
        getLogger().lifecycle("[Stem] Downloaded client.json");
    }

    private void downloadJars(MinecraftVersionInfo info, Path clientJar, Path serverJar) throws IOException, InterruptedException {
        MinecraftVersionInfo.DownloadInfo clientDownload = info.downloads.get("client");
        if (clientDownload != null && (!Files.exists(clientJar) || !DownloadUtil.computeSha1(clientJar).equals(clientDownload.sha1))) {
            DownloadUtil.downloadFileWithSha1(clientDownload.url, clientJar, clientDownload.sha1);
            getLogger().lifecycle("[Stem] Downloaded client.jar");
        }

        MinecraftVersionInfo.DownloadInfo serverDownload = info.downloads.get("server");
        if (serverDownload != null && (!Files.exists(serverJar) || !DownloadUtil.computeSha1(serverJar).equals(serverDownload.sha1))) {
            DownloadUtil.downloadFileWithSha1(serverDownload.url, serverJar, serverDownload.sha1);
            getLogger().lifecycle("[Stem] Downloaded server.jar");
        }
    }

    private void extractServerJar(Path serverJar, Path destDir) throws IOException {
        if (Files.exists(destDir) && Files.isDirectory(destDir) && Files.list(destDir).findAny().isPresent()) {
            return;
        }
        JarUtil.extractServerJar(serverJar, destDir);
    }

    private void mergeClientAndServer(Path clientJar, Path serverJar, Path mergedDir, Path onlyInReport) throws IOException {
        Path mergedJar = mergedDir.resolve("merged.jar");
        boolean mergedExists = Files.exists(mergedJar);
        boolean reportNeeded = onlyInReport != null && !Files.exists(onlyInReport);

        if (mergedExists && !reportNeeded) {
            return;
        }

        if (mergedExists && reportNeeded) {
            // merged.jar exists but report is missing — only generate the report
            getLogger().lifecycle("[Stem] merged.jar exists, generating only-in report only");
            MergeUtil.generateOnlyInReport(clientJar, serverJar, onlyInReport);
        } else {
            MergeUtil.mergeClientAndServer(clientJar, serverJar, mergedDir, onlyInReport);
        }
    }

    private void downloadAssets(MinecraftVersionInfo info, Path assetsRootDir) throws IOException, InterruptedException {
        Path indexesDir = assetsRootDir.resolve("indexes");
        Path objectsDir = assetsRootDir.resolve("objects");

        String assetVersion = info.assets != null ? info.assets : info.assetIndex.id;
        Path assetIndexFile = indexesDir.resolve(assetVersion + ".json");

        if (!Files.exists(assetIndexFile)) {
            Files.createDirectories(indexesDir);
            DownloadUtil.downloadFileWithSha1(info.assetIndex.url, assetIndexFile, info.assetIndex.sha1);
        }

        AssetIndex assetIndex = GSON.fromJson(Files.readString(assetIndexFile), AssetIndex.class);

        List<Map.Entry<String, AssetIndex.AssetEntry>> entries = new ArrayList<>(assetIndex.objects.entrySet());
        Set<String> errors = ConcurrentHashMap.newKeySet();

        int threads = Math.min(16, Runtime.getRuntime().availableProcessors() * 2);
        var executor = Executors.newFixedThreadPool(threads);

        for (Map.Entry<String, AssetIndex.AssetEntry> entry : entries) {
            executor.submit(() -> {
                try {
                    String hash = entry.getValue().hash;
                    String subDir = hash.substring(0, 2);
                    Path assetFile = objectsDir.resolve(subDir).resolve(hash);

                    if (!Files.exists(assetFile) || !DownloadUtil.computeSha1(assetFile).equals(hash)) {
                        String assetUrl = "https://resources.download.minecraft.net/" + subDir + "/" + hash;
                        Files.createDirectories(assetFile.getParent());
                        downloadWithRetry(assetUrl, assetFile);
                        getLogger().lifecycle("[Stem] Downloaded asset {}", entry.getKey());
                    }
                } catch (Exception e) {
                    errors.add(entry.getKey() + ": " + e.getMessage());
                }
            });
        }

        executor.shutdown();
        boolean completed = executor.awaitTermination(30, TimeUnit.MINUTES);

        if (!completed) {
            getLogger().warn("[Stem] Asset download timed out after 30 minutes");
        }

        if (!errors.isEmpty()) {
            getLogger().warn("[Stem] {} assets failed to download", errors.size());
            for (String err : errors) {
                getLogger().warn("[Stem]   {}", err);
            }
        }
    }

    private void downloadWithRetry(String url, Path dest) throws IOException, InterruptedException {
        IOException lastException = null;
        for (int attempt = 0; attempt < 3; attempt++) {
            try {
                DownloadUtil.downloadFile(url, dest);
                return;
            } catch (IOException e) {
                lastException = e;
                if (attempt < 2) {
                    Thread.sleep(500L * (attempt + 1));
                }
            }
        }
        throw lastException;
    }
}