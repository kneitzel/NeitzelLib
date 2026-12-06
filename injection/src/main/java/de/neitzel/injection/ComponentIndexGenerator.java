package de.neitzel.injection;

import jakarta.inject.Inject;
import java.io.IOException;
import java.lang.classfile.Attributes;
import java.lang.classfile.ClassFile;
import java.lang.classfile.ClassModel;
import java.lang.reflect.AccessFlag;
import java.lang.reflect.Executable;
import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Collectors;
import javax.lang.model.SourceVersion;

/** Generates the component index and Native Image registrations from one compiled module. */
public final class ComponentIndexGenerator {

    /** Descriptor used by the compiler for the Jakarta Singleton annotation. */
    private static final String SINGLETON = "Ljakarta/inject/Singleton;";

    /** Descriptor used by the compiler for the Jakarta Named annotation. */
    private static final String NAMED = "Ljakarta/inject/Named;";

    /** Prevents construction of this build entry point. */
    private ComponentIndexGenerator() {}

    /**
     * Generates the index after compilation. The calling JVM must include the compiled module
     * and its runtime dependencies on its classpath.
     *
     * @param args compiled output directory, component base package, Maven group ID and artifact ID
     * @throws IllegalArgumentException if the invocation or a component type is invalid
     * @throws IOException if a compiled input or generated resource cannot be accessed
     * @throws ClassNotFoundException if the compiled types are unavailable to the build JVM
     */
    public static void main(String[] args) throws IOException, ClassNotFoundException {
        if (args.length != 4 || !SourceVersion.isName(args[1])
                || !args[2].matches("[\\w.-]+") || args[2].equals(".") || args[2].equals("..")
                || !args[3].matches("[\\w.-]+")) {
            throw new IllegalArgumentException("Expected the output directory, component package, Maven group ID and artifact ID");
        }
        Path classes = Path.of(args[0]);
        List<Class<?>> candidates = candidates(classes, args[1], Thread.currentThread().getContextClassLoader());
        Path index = classes.resolve(ComponentIndex.RESOURCE);
        Path metadata = classes.resolve("META-INF/native-image").resolve(args[2])
                .resolve(args[3] + "-injection").resolve("reachability-metadata.json");
        String indexedNames = candidates.stream().map(Class::getName).collect(Collectors.joining("\n", "", "\n"));
        String registrations = metadata(candidates);
        try {
            Files.createDirectories(index.getParent());
            Files.createDirectories(metadata.getParent());
            Files.writeString(index, indexedNames);
            Files.writeString(metadata, registrations);
        } catch (IOException failure) {
            for (Path generated : List.of(index, metadata)) {
                try {
                    Files.deleteIfExists(generated);
                } catch (IOException cleanup) {
                    failure.addSuppressed(cleanup);
                }
            }
            throw failure;
        }
    }

    /** Inspects compiled classes without initializing them, including Lombok-generated members.
     * @param classes module's classpath root
     * @param basePackage package whose classes can contribute candidates
     * @param loader loader that can link the compiled types and their dependencies
     * @return concrete annotated components in binary name order
     * @throws IOException if the compiled package cannot be read
     * @throws ClassNotFoundException if one of its types cannot be loaded
     */
    private static List<Class<?>> candidates(Path classes, String basePackage, ClassLoader loader)
            throws IOException, ClassNotFoundException {
        Path root = classes.resolve(basePackage.replace('.', '/'));
        if (!Files.isDirectory(root)) return List.of();
        List<Path> classFiles;
        try (var files = Files.walk(root)) {
            classFiles = files.filter(Files::isRegularFile)
                    .filter(path -> path.toString().endsWith(".class"))
                    .filter(path -> !path.getFileName().toString().equals("package-info.class"))
                    .toList();
        }
        ClassFile parser = ClassFile.of();
        List<Class<?>> candidates = new ArrayList<>();
        for (Path classFile : classFiles) {
            ClassModel model = parser.parse(classFile);
            if (!isCandidate(model)) continue;
            candidates.add(Class.forName(model.thisClass().asInternalName().replace('/', '.'), false, loader));
        }
        candidates.sort(Comparator.comparing(Class::getName));
        return candidates;
    }

    /** Filters compiled classes before linkage so optional classes outside the DI graph stay unused.
     * @param model class file whose flags and annotations are inspected
     * @return whether the class is eligible for the component index
     */
    private static boolean isCandidate(ClassModel model) {
        if (model.flags().has(AccessFlag.ABSTRACT) || model.flags().has(AccessFlag.ENUM)) return false;
        return model.findAttribute(Attributes.runtimeVisibleAnnotations())
                .stream().flatMap(attribute -> attribute.annotations().stream())
                .map(annotation -> annotation.className())
                .anyMatch(name -> name.equalsString(SINGLETON) || name.equalsString(NAMED));
    }

    /** Encodes the index resource lookup and the container's reflective operations.
     * @param candidates indexed components whose members can be inspected
     * @return a GraalVM reachability document
     */
    private static String metadata(List<Class<?>> candidates) {
        String registrations = candidates.stream().map(ComponentIndexGenerator::registration)
                .collect(Collectors.joining(",\n"));
        return "{\n  \"reflection\": [\n" + registrations + "\n  ],\n  \"resources\": [\n    {\"glob\": "
                + quote(ComponentIndex.RESOURCE) + "}\n  ]\n}\n";
    }

    /**
     * Preserves all constructor choices so the runtime can select the same injection plan.
     * Every {@code @Inject} declaration stays visible to the scanner's validation.
     *
     * @param type candidate whose members the scanner will inspect
     * @return the candidate's JSON reflection entry
     */
    private static String registration(Class<?> type) {
        List<String> operations = new ArrayList<>();
        Arrays.stream(type.getDeclaredConstructors()).map(ComponentIndexGenerator::signature).forEach(operations::add);
        Arrays.stream(type.getDeclaredMethods()).filter(method -> method.isAnnotationPresent(Inject.class))
                .map(ComponentIndexGenerator::signature).forEach(operations::add);
        operations.sort(String::compareTo);
        String fields = Arrays.stream(type.getDeclaredFields()).filter(field -> field.isAnnotationPresent(Inject.class))
                .map(Field::getName).sorted().map(name -> "{\"name\": " + quote(name) + "}")
                .collect(Collectors.joining(", "));
        return "    {\"type\": " + quote(type.getName()) + ", \"methods\": [" + String.join(", ", operations)
                + "], \"fields\": [" + fields + "]}";
    }

    /** Serializes a constructor or method signature with erased parameter types.
     * @param executable the declaration recorded for the native binary
     * @return an invocation entry
     */
    private static String signature(Executable executable) {
        String name = executable instanceof java.lang.reflect.Constructor<?> ? "<init>" : executable.getName();
        String parameters = Arrays.stream(executable.getParameterTypes()).map(Class::getTypeName)
                .map(ComponentIndexGenerator::quote).collect(Collectors.joining(", "));
        return "{\"name\": " + quote(name) + ", \"parameterTypes\": [" + parameters + "]}";
    }

    /** Escapes a resource or compiled identifier as a JSON string.
     * @param value text to encode
     * @return the quoted JSON string
     */
    private static String quote(String value) {
        var result = new StringBuilder("\"");
        for (int i = 0; i < value.length(); i++) {
            char character = value.charAt(i);
            if (character < 0x20) result.append("\\u%04x".formatted((int) character));
            else if (character == '"' || character == '\\') result.append('\\').append(character);
            else result.append(character);
        }
        return result.append('"').toString();
    }
}
