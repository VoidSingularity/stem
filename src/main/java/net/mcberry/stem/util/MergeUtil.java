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

import net.mcberry.stem.annotation.Dist;
import net.mcberry.stem.annotation.OnlyIn;
import org.objectweb.asm.*;
import org.objectweb.asm.tree.AnnotationNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldNode;
import org.objectweb.asm.tree.MethodNode;

import java.io.*;
import java.nio.file.*;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.*;

public final class MergeUtil {

    private MergeUtil() {
    }

    /**
     * Generate only the @OnlyIn report without producing merged.jar.
     * Used when merged.jar already exists but the report file is missing.
     */
    public static void generateOnlyInReport(
            Path clientJarPath,
            Path serverJarPath,
            Path onlyInReportFile) throws IOException {

        Path clientExtractDir = Files.createTempDirectory("stem-client-");
        Path serverExtractDir = Files.createTempDirectory("stem-server-");

        try {
            JarUtil.extractJar(clientJarPath, clientExtractDir);
            JarUtil.extractJar(serverJarPath, serverExtractDir);

            Set<String> clientClasses = collectClassNames(clientExtractDir);
            Set<String> serverClasses = collectClassNames(serverExtractDir);

            List<OnlyInRecord> onlyInRecords = new ArrayList<>();

            Set<String> allClasses = new LinkedHashSet<>();
            allClasses.addAll(clientClasses);
            allClasses.addAll(serverClasses);

            for (String className : allClasses) {
                boolean inClient = clientClasses.contains(className);
                boolean inServer = serverClasses.contains(className);

                Path clientClassFile = clientExtractDir.resolve(className);
                Path serverClassFile = serverExtractDir.resolve(className);

                if (inClient && inServer) {
                    collectMethodAndFieldRecords(clientClassFile, serverClassFile, onlyInRecords);
                } else if (inClient) {
                    collectClassOnlyInRecord(clientClassFile, Dist.CLIENT, onlyInRecords);
                } else {
                    collectClassOnlyInRecord(serverClassFile, Dist.SERVER, onlyInRecords);
                }
            }

            if (!onlyInRecords.isEmpty()) {
                writeOnlyInReport(onlyInReportFile, onlyInRecords);
            }

        } finally {
            deleteRecursively(clientExtractDir);
            deleteRecursively(serverExtractDir);
        }
    }

    public static void mergeClientAndServer(
            Path clientJarPath,
            Path serverJarPath,
            Path mergedOutputDir,
            Path onlyInReportFile) throws IOException {

        Path clientExtractDir = Files.createTempDirectory("stem-client-");
        Path serverExtractDir = Files.createTempDirectory("stem-server-");
        Path mergedClassesDir = Files.createTempDirectory("stem-merged-");

        try {
            JarUtil.extractJar(clientJarPath, clientExtractDir);
            JarUtil.extractJar(serverJarPath, serverExtractDir);

            Set<String> clientClasses = collectClassNames(clientExtractDir);
            Set<String> serverClasses = collectClassNames(serverExtractDir);

            List<OnlyInRecord> onlyInRecords = new ArrayList<>();

            Set<String> allClasses = new LinkedHashSet<>();
            allClasses.addAll(clientClasses);
            allClasses.addAll(serverClasses);

            for (String className : allClasses) {
                boolean inClient = clientClasses.contains(className);
                boolean inServer = serverClasses.contains(className);

                Path clientClassFile = clientExtractDir.resolve(className);
                Path serverClassFile = serverExtractDir.resolve(className);
                Path mergedClassFile = mergedClassesDir.resolve(className);

                Files.createDirectories(mergedClassFile.getParent());

                if (inClient && inServer) {
                    mergeClassFiles(clientClassFile, serverClassFile, mergedClassFile, onlyInRecords);
                } else if (inClient) {
                    addOnlyInAnnotation(clientClassFile, mergedClassFile, Dist.CLIENT, onlyInRecords);
                } else {
                    addOnlyInAnnotation(serverClassFile, mergedClassFile, Dist.SERVER, onlyInRecords);
                }
            }

            copyNonClassFiles(clientExtractDir, mergedClassesDir, serverExtractDir);

            if (onlyInReportFile != null && !onlyInRecords.isEmpty()) {
                writeOnlyInReport(onlyInReportFile, onlyInRecords);
            }

            Files.createDirectories(mergedOutputDir);
            Path mergedJar = mergedOutputDir.resolve("merged.jar");
            JarUtil.createJarFromDir(mergedClassesDir, mergedJar);

        } finally {
            deleteRecursively(clientExtractDir);
            deleteRecursively(serverExtractDir);
            deleteRecursively(mergedClassesDir);
        }
    }

    private static Set<String> collectClassNames(Path dir) throws IOException {
        Set<String> names = new LinkedHashSet<>();
        Files.walkFileTree(dir, new SimpleFileVisitor<>() {
            @Override
            public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) {
                String name = dir.relativize(file).toString().replace('\\', '/');
                if (name.endsWith(".class") && !name.equals("module-info.class")) {
                    names.add(name);
                }
                return FileVisitResult.CONTINUE;
            }
        });
        return names;
    }

    private static void mergeClassFiles(Path clientFile, Path serverFile, Path outputFile,
                                        List<OnlyInRecord> records) throws IOException {
        try (InputStream cIn = Files.newInputStream(clientFile);
             InputStream sIn = Files.newInputStream(serverFile)) {

            ClassNode clientNode = new ClassNode();
            ClassNode serverNode = new ClassNode();
            new ClassReader(cIn).accept(clientNode, ClassReader.EXPAND_FRAMES);
            new ClassReader(sIn).accept(serverNode, ClassReader.EXPAND_FRAMES);

            Map<String, MethodNode> clientMethods = new HashMap<>();
            for (MethodNode mn : clientNode.methods) {
                clientMethods.put(mn.name + mn.desc, mn);
            }

            Map<String, MethodNode> serverMethods = new HashMap<>();
            for (MethodNode mn : serverNode.methods) {
                serverMethods.put(mn.name + mn.desc, mn);
            }

            Map<String, FieldNode> clientFields = new HashMap<>();
            for (FieldNode fn : clientNode.fields) {
                clientFields.put(fn.name + fn.desc, fn);
            }

            Map<String, FieldNode> serverFields = new HashMap<>();
            for (FieldNode fn : serverNode.fields) {
                serverFields.put(fn.name + fn.desc, fn);
            }

            for (MethodNode mn : clientNode.methods) {
                if (!serverMethods.containsKey(mn.name + mn.desc)) {
                    addOnlyInAnnotationToMethod(mn, Dist.CLIENT);
                    records.add(new OnlyInRecord(clientNode.name, "METHOD", mn.name + mn.desc, "CLIENT"));
                }
            }

            for (MethodNode mn : serverNode.methods) {
                if (!clientMethods.containsKey(mn.name + mn.desc)) {
                    addOnlyInAnnotationToMethod(mn, Dist.SERVER);
                    records.add(new OnlyInRecord(serverNode.name, "METHOD", mn.name + mn.desc, "SERVER"));
                }
            }

            for (FieldNode fn : clientNode.fields) {
                if (!serverFields.containsKey(fn.name + fn.desc)) {
                    addOnlyInAnnotationToField(fn, Dist.CLIENT);
                    records.add(new OnlyInRecord(clientNode.name, "FIELD", fn.name + fn.desc, "CLIENT"));
                }
            }

            for (FieldNode fn : serverNode.fields) {
                if (!clientFields.containsKey(fn.name + fn.desc)) {
                    addOnlyInAnnotationToField(fn, Dist.SERVER);
                    records.add(new OnlyInRecord(serverNode.name, "FIELD", fn.name + fn.desc, "SERVER"));
                }
            }

            ClassWriter cw = new ClassWriter(ClassWriter.COMPUTE_MAXS);
            clientNode.accept(cw);
            Files.createDirectories(outputFile.getParent());
            Files.write(outputFile, cw.toByteArray());
        }
    }

    private static void addOnlyInAnnotation(Path sourceFile, Path outputFile, Dist dist,
                                            List<OnlyInRecord> records) throws IOException {
        try (InputStream in = Files.newInputStream(sourceFile)) {
            ClassNode node = new ClassNode();
            new ClassReader(in).accept(node, ClassReader.EXPAND_FRAMES);

            addOnlyInAnnotationToClass(node, dist);
            records.add(new OnlyInRecord(node.name, "CLASS", node.name, dist.name()));

            ClassWriter cw = new ClassWriter(ClassWriter.COMPUTE_MAXS);
            node.accept(cw);
            Files.createDirectories(outputFile.getParent());
            Files.write(outputFile, cw.toByteArray());
        }
    }

    private static void collectClassOnlyInRecord(Path sourceFile, Dist dist,
                                                 List<OnlyInRecord> records) throws IOException {
        try (InputStream in = Files.newInputStream(sourceFile)) {
            ClassNode node = new ClassNode();
            new ClassReader(in).accept(node, ClassReader.EXPAND_FRAMES);
            records.add(new OnlyInRecord(node.name, "CLASS", node.name, dist.name()));
        }
    }

    private static void collectMethodAndFieldRecords(Path clientFile, Path serverFile,
                                                     List<OnlyInRecord> records) throws IOException {
        try (InputStream cIn = Files.newInputStream(clientFile);
             InputStream sIn = Files.newInputStream(serverFile)) {

            ClassNode clientNode = new ClassNode();
            ClassNode serverNode = new ClassNode();
            new ClassReader(cIn).accept(clientNode, ClassReader.EXPAND_FRAMES);
            new ClassReader(sIn).accept(serverNode, ClassReader.EXPAND_FRAMES);

            Map<String, MethodNode> serverMethods = new HashMap<>();
            for (MethodNode mn : serverNode.methods) {
                serverMethods.put(mn.name + mn.desc, mn);
            }

            for (MethodNode mn : clientNode.methods) {
                if (!serverMethods.containsKey(mn.name + mn.desc)) {
                    records.add(new OnlyInRecord(clientNode.name, "METHOD", mn.name + mn.desc, "CLIENT"));
                }
            }

            Map<String, MethodNode> clientMethods = new HashMap<>();
            for (MethodNode mn : clientNode.methods) {
                clientMethods.put(mn.name + mn.desc, mn);
            }

            for (MethodNode mn : serverNode.methods) {
                if (!clientMethods.containsKey(mn.name + mn.desc)) {
                    records.add(new OnlyInRecord(serverNode.name, "METHOD", mn.name + mn.desc, "SERVER"));
                }
            }

            Map<String, FieldNode> serverFields = new HashMap<>();
            for (FieldNode fn : serverNode.fields) {
                serverFields.put(fn.name + fn.desc, fn);
            }

            for (FieldNode fn : clientNode.fields) {
                if (!serverFields.containsKey(fn.name + fn.desc)) {
                    records.add(new OnlyInRecord(clientNode.name, "FIELD", fn.name + fn.desc, "CLIENT"));
                }
            }

            Map<String, FieldNode> clientFields = new HashMap<>();
            for (FieldNode fn : clientNode.fields) {
                clientFields.put(fn.name + fn.desc, fn);
            }

            for (FieldNode fn : serverNode.fields) {
                if (!clientFields.containsKey(fn.name + fn.desc)) {
                    records.add(new OnlyInRecord(serverNode.name, "FIELD", fn.name + fn.desc, "SERVER"));
                }
            }
        }
    }

    private static void addOnlyInAnnotationToClass(ClassNode node, Dist dist) {
        boolean hasAnnotation = false;
        if (node.visibleAnnotations != null) {
            for (AnnotationNode ann : node.visibleAnnotations) {
                if (ann.desc.equals(Type.getDescriptor(OnlyIn.class))) {
                    hasAnnotation = true;
                    break;
                }
            }
        }
        if (!hasAnnotation) {
            if (node.visibleAnnotations == null) {
                node.visibleAnnotations = new ArrayList<>();
            }
            AnnotationNode ann = new AnnotationNode(Type.getDescriptor(OnlyIn.class));
            ann.values = new ArrayList<>();
            ann.values.add("value");
            ann.values.add(new String[]{Type.getDescriptor(Dist.class), dist.name()});
            node.visibleAnnotations.add(ann);
        }
    }

    private static void addOnlyInAnnotationToMethod(MethodNode method, Dist dist) {
        if (method.visibleAnnotations == null) {
            method.visibleAnnotations = new ArrayList<>();
        }
        AnnotationNode ann = new AnnotationNode(Type.getDescriptor(OnlyIn.class));
        ann.values = new ArrayList<>();
        ann.values.add("value");
        ann.values.add(new String[]{Type.getDescriptor(Dist.class), dist.name()});
        method.visibleAnnotations.add(ann);
    }

    private static void addOnlyInAnnotationToField(FieldNode field, Dist dist) {
        if (field.visibleAnnotations == null) {
            field.visibleAnnotations = new ArrayList<>();
        }
        AnnotationNode ann = new AnnotationNode(Type.getDescriptor(OnlyIn.class));
        ann.values = new ArrayList<>();
        ann.values.add("value");
        ann.values.add(new String[]{Type.getDescriptor(Dist.class), dist.name()});
        field.visibleAnnotations.add(ann);
    }

    private static void copyNonClassFiles(Path primaryDir, Path destDir, Path secondaryDir) throws IOException {
        Files.walkFileTree(primaryDir, new SimpleFileVisitor<>() {
            @Override
            public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) throws IOException {
                String name = primaryDir.relativize(file).toString().replace('\\', '/');
                if (!name.endsWith(".class") && !isSignatureFile(name)) {
                    Path dest = destDir.resolve(name);
                    Path existing = destDir.resolve(name);
                    if (!Files.exists(existing)) {
                        Files.createDirectories(dest.getParent());
                        Files.copy(file, dest);
                    }
                }
                return FileVisitResult.CONTINUE;
            }
        });

        if (Files.exists(secondaryDir)) {
            Files.walkFileTree(secondaryDir, new SimpleFileVisitor<>() {
                @Override
                public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) throws IOException {
                    String name = secondaryDir.relativize(file).toString().replace('\\', '/');
                    if (!name.endsWith(".class") && !isSignatureFile(name)) {
                        Path dest = destDir.resolve(name);
                        if (!Files.exists(dest)) {
                            Files.createDirectories(dest.getParent());
                            Files.copy(file, dest);
                        }
                    }
                    return FileVisitResult.CONTINUE;
                }
            });
        }
    }

    private static boolean isSignatureFile(String name) {
        if (!name.startsWith("META-INF/")) {
            return false;
        }
        String fileName = name.substring(name.lastIndexOf('/') + 1).toUpperCase();
        return fileName.endsWith(".SF") || fileName.endsWith(".DSA")
                || fileName.endsWith(".RSA") || fileName.endsWith(".EC");
    }

    private static void writeOnlyInReport(Path reportFile, List<OnlyInRecord> records) throws IOException {
        StringBuilder sb = new StringBuilder();
        sb.append("[\n");
        for (int i = 0; i < records.size(); i++) {
            OnlyInRecord rec = records.get(i);
            sb.append("  {\n");
            sb.append("    \"className\": \"").append(escapeJson(rec.className)).append("\",\n");
            sb.append("    \"elementType\": \"").append(rec.elementType).append("\",\n");
            sb.append("    \"elementName\": \"").append(escapeJson(rec.elementName)).append("\",\n");
            sb.append("    \"side\": \"").append(rec.side).append("\"\n");
            sb.append("  }");
            if (i < records.size() - 1) {
                sb.append(",");
            }
            sb.append("\n");
        }
        sb.append("]\n");
        Files.createDirectories(reportFile.getParent());
        Files.writeString(reportFile, sb.toString());
    }

    private static String escapeJson(String s) {
        return s.replace("\\", "\\\\").replace("\"", "\\\"");
    }

    private static void deleteRecursively(Path path) throws IOException {
        if (Files.exists(path)) {
            Files.walkFileTree(path, new SimpleFileVisitor<>() {
                @Override
                public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) throws IOException {
                    Files.delete(file);
                    return FileVisitResult.CONTINUE;
                }

                @Override
                public FileVisitResult postVisitDirectory(Path dir, IOException exc) throws IOException {
                    Files.delete(dir);
                    return FileVisitResult.CONTINUE;
                }
            });
        }
    }

    public static class OnlyInRecord {
        public final String className;
        public final String elementType;
        public final String elementName;
        public final String side;

        public OnlyInRecord(String className, String elementType, String elementName, String side) {
            this.className = className;
            this.elementType = elementType;
            this.elementName = elementName;
            this.side = side;
        }
    }
}