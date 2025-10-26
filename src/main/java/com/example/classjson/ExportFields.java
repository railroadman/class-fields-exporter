package com.example.classjson;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.github.javaparser.ParserConfiguration;
import com.github.javaparser.StaticJavaParser;
import com.github.javaparser.ast.CompilationUnit;
import com.github.javaparser.ast.body.*;
import com.github.javaparser.ast.expr.AnnotationExpr;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.*;
import java.util.*;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * CLI: пройтись по дереву исходников Java и экспортировать классы и поля в JSON.
 * Без внешних CLI-зависимостей; парсим аргументы вручную.
 */
public class ExportFields {

    public record FieldJson(String name, String type, List<String> modifiers, List<String> annotations) {}
    public record ClassJson(String qualifiedName, String kind, List<FieldJson> fields) {}

    public static void main(String[] args) throws Exception {
        // Настраиваем JavaParser для поддержки Java 17 (Records, Text Blocks и т.д.)
        ParserConfiguration parserConfig = new ParserConfiguration();
        parserConfig.setLanguageLevel(ParserConfiguration.LanguageLevel.JAVA_17);
        StaticJavaParser.setConfiguration(parserConfig);

        Config cfg = Config.fromArgs(args);

        List<ClassJson> result = new ArrayList<>();
        Path root = cfg.srcDir();

        if (!Files.isDirectory(root)) {
            System.err.println("Source dir not found: " + root.toAbsolutePath());
            System.exit(2);
        }

        try (Stream<Path> files = Files.walk(root)) {
            files.filter(p -> p.toString().endsWith(".java"))
                    .filter(p -> !isInExcludedDir(root, p, cfg.excludeDirs()))
                    .forEach(p -> parseFile(p, result, cfg));
        }

        ObjectMapper om = new ObjectMapper().enable(SerializationFeature.INDENT_OUTPUT);
        if (cfg.outFile() == null) {
            om.writeValue(System.out, result);
        } else {
            Path out = cfg.outFile();
            if (out.getParent() != null) Files.createDirectories(out.getParent());
            try (OutputStream os = Files.newOutputStream(out, StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING)) {
                om.writeValue(os, result);
            }
            System.out.println("Wrote JSON: " + out.toAbsolutePath());
        }
    }

    private static boolean isInExcludedDir(Path root, Path file, Set<String> excluded) {
        Path rel = root.relativize(file.toAbsolutePath()).normalize();
        for (Path part : rel) {
            if (excluded.contains(part.toString())) {
                return true;
            }
        }
        return false;
    }

    private static void parseFile(Path p, List<ClassJson> out, Config cfg) {
        try {
            CompilationUnit cu = StaticJavaParser.parse(p);

            cu.findAll(TypeDeclaration.class).forEach(td -> {
                boolean isInterface = td.isClassOrInterfaceDeclaration() && td.asClassOrInterfaceDeclaration().isInterface();
                if (isInterface && !cfg.includeInterfaces()) return;

                if (hasGeneratedAnnotation(td)) return; // пропускаем @Generated
                String name = td.getNameAsString();
                String pkg = cu.getPackageDeclaration().map(pd -> pd.getNameAsString()).orElse("");
                String qn = pkg.isEmpty() ? name : pkg + "." + name;

                if (!cfg.pkgPrefix().isBlank() && !qn.startsWith(cfg.pkgPrefix())) return;

                List<FieldJson> fields = new ArrayList<>();
                if (td.isClassOrInterfaceDeclaration()) {
                    ClassOrInterfaceDeclaration cls = td.asClassOrInterfaceDeclaration();
                    for (FieldDeclaration fd : cls.getFields()) {
                        for (VariableDeclarator v : fd.getVariables()) {
                            String fname = v.getNameAsString();
                            String ftype = v.getType().toString();

                            List<String> mods = cfg.withModifiers()
                                    ? fd.getModifiers().stream().map(m -> m.getKeyword().asString()).collect(Collectors.toList())
                                    : Collections.emptyList();

                            List<String> ann = cfg.withAnnotations()
                                    ? fd.getAnnotations().stream().map(AnnotationExpr::getNameAsString).collect(Collectors.toList())
                                    : Collections.emptyList();

                            fields.add(new FieldJson(fname, ftype, mods, ann));
                        }
                    }
                } else if (td.isEnumDeclaration()) {
                    EnumDeclaration en = td.asEnumDeclaration();
                    for (FieldDeclaration fd : en.getFields()) {
                        for (VariableDeclarator v : fd.getVariables()) {
                            String fname = v.getNameAsString();
                            String ftype = v.getType().toString();
                            List<String> mods = cfg.withModifiers()
                                    ? fd.getModifiers().stream().map(m -> m.getKeyword().asString()).collect(Collectors.toList())
                                    : Collections.emptyList();
                            List<String> ann = cfg.withAnnotations()
                                    ? fd.getAnnotations().stream().map(AnnotationExpr::getNameAsString).collect(Collectors.toList())
                                    : Collections.emptyList();
                            fields.add(new FieldJson(fname, ftype, mods, ann));
                        }
                    }
                }

                if (!fields.isEmpty()) {
                    String kind = td.isEnumDeclaration() ? "enum" : (isInterface ? "interface" : "class");
                    out.add(new ClassJson(qn, kind, fields));
                }
            });

        } catch (IOException e) {
            System.err.println("Skip " + p + ": " + e.getMessage());
        } catch (Exception e) {
            System.err.println("Parse error at " + p + ": " + e.getMessage());
        }
    }

    private static boolean hasGeneratedAnnotation(TypeDeclaration<?> td) {
        // Любая аннотация заканчивающаяся на Generated
        return td.getAnnotations().stream()
                .map(a -> a.getNameAsString())
                .anyMatch(n -> n.endsWith("Generated"));
    }

    /* ----------------- аргументы ----------------- */
    static class Config {
        private Path srcDir = Paths.get("src/main/java");
        private String pkgPrefix = "";
        private Path outFile = null;
        private Set<String> excludeDirs = new HashSet<>(Arrays.asList("target", "build", "generated", ".git", ".idea", "out"));
        private boolean includeInterfaces = false;
        private boolean withAnnotations = true;
        private boolean withModifiers = true;

        public static Config fromArgs(String[] args) {
            Config c = new Config();
            for (int i = 0; i < args.length; i++) {
                String a = args[i];
                switch (a) {
                    case "--src" -> c.srcDir = Paths.get(requireNext(args, ++i, "--src"));
                    case "--pkg" -> c.pkgPrefix = requireNext(args, ++i, "--pkg");
                    case "--out" -> c.outFile = Paths.get(requireNext(args, ++i, "--out"));
                    case "--exclude-dirs" -> {
                        String s = requireNext(args, ++i, "--exclude-dirs");
                        c.excludeDirs = Arrays.stream(s.split(",")).map(String::trim).filter(v -> !v.isEmpty())
                                .collect(Collectors.toCollection(LinkedHashSet::new));
                    }
                    case "--include-interfaces" -> c.includeInterfaces = true;
                    case "--with-annotations" -> c.withAnnotations = true;
                    case "--no-annotations" -> c.withAnnotations = false;
                    case "--with-modifiers" -> c.withModifiers = true;
                    case "--no-modifiers" -> c.withModifiers = false;
                    case "--help", "-h" -> {
                        printHelp();
                        System.exit(0);
                    }
                    default -> {
                        System.err.println("Unknown arg: " + a);
                        printHelp();
                        System.exit(2);
                    }
                }
            }
            return c;
        }

        private static String requireNext(String[] args, int idx, String flag) {
            if (idx >= args.length) {
                System.err.println("Flag " + flag + " expects a value");
                printHelp();
                System.exit(2);
            }
            return args[idx];
        }

        static void printHelp() {
            System.out.println("""
                Usage: java -jar class-fields-exporter.jar [options]
                  --src <dir>            Root folder with .java files (default: src/main/java)
                  --pkg <prefix>         Only classes whose FQN starts with prefix (optional)
                  --out <file>           Output JSON file (default: STDOUT)
                  --exclude-dirs <list>  Comma-separated subdirs to skip (default: target,build,generated,.git,.idea,out)
                  --include-interfaces   Include interfaces (default: false)
                  --with-annotations     Include field annotations (default: true)
                  --no-annotations       Exclude field annotations
                  --with-modifiers       Include field modifiers (default: true)
                  --no-modifiers         Exclude field modifiers
                  -h, --help             Show this help
                """);
        }

        public Path srcDir() { return srcDir; }
        public String pkgPrefix() { return pkgPrefix == null ? "" : pkgPrefix; }
        public Path outFile() { return outFile; }
        public Set<String> excludeDirs() { return excludeDirs; }
        public boolean includeInterfaces() { return includeInterfaces; }
        public boolean withAnnotations() { return withAnnotations; }
        public boolean withModifiers() { return withModifiers; }
    }
}
