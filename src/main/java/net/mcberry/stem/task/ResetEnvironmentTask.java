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

import org.gradle.api.DefaultTask;
import org.gradle.api.provider.Property;
import org.gradle.api.tasks.Input;
import org.gradle.api.tasks.TaskAction;
import org.gradle.work.DisableCachingByDefault;

import javax.inject.Inject;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;

@DisableCachingByDefault(because = "Stem tasks are not cacheable")
public abstract class ResetEnvironmentTask extends DefaultTask {

    @Input
    public abstract Property<String> getProjectRootPath();

    @Inject
    public ResetEnvironmentTask() {
        setGroup("stem");
        setDescription("Resets the client and server environments (warning: deletes save data)");
    }

    @TaskAction
    public void reset() throws Exception {
        Path runDir = Path.of(getProjectRootPath().get()).resolve("run");

        Path clientRunDir = runDir.resolve("client");
        cleanRunDir(clientRunDir);
        Files.createDirectories(clientRunDir);

        Path serverRunDir = runDir.resolve("server");
        cleanRunDir(serverRunDir);
        Files.createDirectories(serverRunDir);

        getLogger().lifecycle("[Stem] Environment reset complete");
    }

    private void cleanRunDir(Path runDir) throws IOException {
        if (Files.exists(runDir)) {
            try (var stream = Files.walk(runDir)) {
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
}