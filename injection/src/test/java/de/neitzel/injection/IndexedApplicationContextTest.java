package de.neitzel.injection;

import de.neitzel.injection.testcomponents.injection.success.ConstructorInjectedService;
import de.neitzel.injection.testcomponents.injection.success.FieldInjectedService;
import de.neitzel.injection.testcomponents.injection.success.MixedInjectionService;
import de.neitzel.injection.testcomponents.injection.success.RootDependency;
import de.neitzel.injection.testcomponents.injection.success.SetterInjectedService;
import de.neitzel.injection.testcomponents.test1ok.TestComponent1_1;
import de.neitzel.injection.testcomponents.test1ok.TestInterface1_1;
import de.neitzel.injection.testcomponents.test1ok.TestInterface1_2;
import de.neitzel.injection.testcomponents.test1ok.sub.TestComponent1_2;
import de.neitzel.injection.testcomponents.test2fail.TestComponent2_1;
import java.io.IOException;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import javax.tools.ToolProvider;
import java.util.Arrays;
import java.util.jar.JarEntry;
import java.util.jar.JarOutputStream;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Exercises package-independent injection through a set of indexed classpath modules. */
class IndexedApplicationContextTest {

    /** Isolates the generated classpath contributions for each test. */
    @TempDir
    Path modules;

    /** Creates the indexed-context test fixture. */
    IndexedApplicationContextTest() {}

    /** Combines module indices before resolving dependencies and keeps shared services on fresh views.
     * @throws IOException if the module resources cannot be created or opened
     */
    @Test
    void combinesContributionsBeforeResolvingTheDependencyGraph() throws IOException {
        URL consumers = contribution("consumers", MixedInjectionService.class, ConstructorInjectedService.class,
                FieldInjectedService.class, SetterInjectedService.class);
        URL services = contribution("services", RootDependency.class, FieldInjectedService.class);
        try (var loader = new URLClassLoader(new URL[] {consumers, services}, getClass().getClassLoader())) {
            var context = ApplicationContext.fromIndex(loader);
            RootDependency root = context.getComponent(RootDependency.class);
            MixedInjectionService shared = context.getComponent(MixedInjectionService.class);
            MixedInjectionService fresh = context.createComponent(MixedInjectionService.class);

            assertNotSame(shared, fresh);
            assertSame(shared, context.getComponent(MixedInjectionService.class));
            assertSame(root, fresh.getConstructorInjectedService().getRootDependency());
            assertSame(root, fresh.getFieldInjectedService().getRootDependency());
            assertSame(root, fresh.getSetterInjectedService().getRootDependency());
        }
    }

    /** Keeps unique aliases and rejects ambiguous aliases or unresolved components across contributions.
     * @throws IOException if a module cannot be created or opened
     */
    @Test
    void preservesUniqueAndAmbiguousTypeResolution() throws IOException {
        URL first = contribution("first", TestComponent1_1.class, TestComponent2_1.class);
        URL second = contribution("second", TestComponent1_2.class);
        try (var loader = new URLClassLoader(new URL[] {first, second}, getClass().getClassLoader())) {
            var context = ApplicationContext.fromIndex(loader);
            assertSame(context.getComponent(TestComponent1_2.class), context.getComponent(TestInterface1_1.class));
            assertThrows(MissingComponentException.class, () -> context.getComponent(TestInterface1_2.class));
            assertThrows(MissingComponentException.class, () -> context.getComponent(TestComponent2_1.class));
        }
    }

    /** Explains a missing resource or an invalid contributed type before resolving the graph.
     * @throws IOException if a module cannot be created or opened
     */
    @Tag("INJECT-02")
    @Test
    void reportsMissingOrInvalidIndex() throws IOException {
        try (var loader = new URLClassLoader(new URL[0], getClass().getClassLoader())) {
            var failure = assertThrows(IllegalStateException.class, () -> ApplicationContext.fromIndex(loader));
            assertTrue(failure.getMessage().contains("META-INF/neitzel-injection/components"));
        }
        URL invalid = contribution("invalid", String.class);
        try (var loader = new URLClassLoader(new URL[] {invalid}, getClass().getClassLoader())) {
            var failure = assertThrows(IllegalArgumentException.class, () -> ApplicationContext.fromIndex(loader));
            assertTrue(failure.getMessage().contains("java.lang.String"));
            assertTrue(failure.getMessage().contains("invalid.jar"));
        }
    }

    /** Generates from compiled files and ignores unused unannotated classes and subclasses.
     * @throws Exception if the Java compiler, fixture or generated resource cannot be accessed
     */
    @Test
    void generatorDoesNotLinkUnmarkedTypesOrInheritComponentMarkers() throws Exception {
        Path classes = Files.createDirectory(modules.resolve("classes"));
        Path source = modules.resolve("Indexed.java");
        Files.writeString(source, """
                package external;
                @jakarta.inject.Singleton public class Indexed {}
                class UnmarkedChild extends Indexed {}
                class HiddenSupertype {}
                class Unused extends HiddenSupertype {}
                """);
        Path annotations = Path.of(jakarta.inject.Singleton.class.getProtectionDomain().getCodeSource().getLocation().toURI());
        assertEquals(0, ToolProvider.getSystemJavaCompiler().run(null, null, null,
                "-classpath", annotations.toString(), "-d", classes.toString(), source.toString()));
        Files.delete(classes.resolve("external/HiddenSupertype.class"));

        Thread thread = Thread.currentThread();
        ClassLoader previous = thread.getContextClassLoader();
        try (var loader = new URLClassLoader(new URL[] {classes.toUri().toURL()}, getClass().getClassLoader())) {
            assertThrows(NoClassDefFoundError.class, () -> Class.forName("external.Unused", false, loader));
            thread.setContextClassLoader(loader);
            ComponentIndexGenerator.main(new String[] {classes.toString(), "external", "example", "provider"});
            assertEquals("external.Indexed\n", Files.readString(classes.resolve("META-INF/neitzel-injection/components")));
            Path metadata = classes.resolve("META-INF/native-image/example/provider-injection/reachability-metadata.json");
            assertTrue(Files.readString(metadata).contains("\"type\": \"external.Indexed\""));
        } finally {
            thread.setContextClassLoader(previous);
        }
    }

    /**
     * Generates and reloads a component with an injected dependency in a separate package.
     *
     * @throws Exception if the Java compiler, generator or fixture fails
     */
    @Test
    void loadsGeneratedIndexAcrossPackages() throws Exception {
        var classes = Files.createDirectory(modules.resolve("multi-package-classes"));
        var service = Files.writeString(modules.resolve("Consumer.java"), """
                package fixture.consumer;
                @jakarta.inject.Singleton public class Consumer {
                    public final fixture.provider.Provided dependency;
                    @jakarta.inject.Inject public Consumer(fixture.provider.Provided dependency) {
                        this.dependency = dependency;
                    }
                }
                """);
        var provider = Files.writeString(modules.resolve("Provided.java"), """
                package fixture.provider;
                @jakarta.inject.Singleton public class Provided {}
                """);
        var annotations = Path.of(jakarta.inject.Singleton.class.getProtectionDomain().getCodeSource().getLocation().toURI());
        assertEquals(0, ToolProvider.getSystemJavaCompiler().run(null, null, null,
                "-classpath", annotations.toString(), "-d", classes.toString(), service.toString(), provider.toString()));

        assertThrows(IllegalArgumentException.class, () -> ComponentIndexGenerator.main(
                new String[] {classes.toString(), "fixture", "..", "integration"}));
        assertTrue(Files.notExists(classes.resolve(ComponentIndex.RESOURCE)));

        Thread thread = Thread.currentThread();
        ClassLoader previous = thread.getContextClassLoader();
        try (var loader = new URLClassLoader(new URL[] {classes.toUri().toURL()}, getClass().getClassLoader())) {
            thread.setContextClassLoader(loader);
            ComponentIndexGenerator.main(new String[] {classes.toString(), "fixture", "example", "integration"});
            var context = ApplicationContext.fromIndex(loader);
            var consumerType = loader.loadClass("fixture.consumer.Consumer");
            var providerType = loader.loadClass("fixture.provider.Provided");
            assertSame(context.getComponent(providerType),
                    consumerType.getField("dependency").get(context.getComponent(consumerType)));
        } finally {
            thread.setContextClassLoader(previous);
        }
    }

    /** Writes one module's component-index resource as a JAR entry.
     * @param module base name of the contributor JAR
     * @param candidates component types contributed by the module
     * @return the packaged contributor's classpath URL
     * @throws IOException if the resource cannot be created
     */
    private URL contribution(String module, Class<?>... candidates) throws IOException {
        Path jar = modules.resolve(module + ".jar");
        String names = Arrays.stream(candidates).map(Class::getName).collect(Collectors.joining("\n"));
        try (var output = new JarOutputStream(Files.newOutputStream(jar))) {
            output.putNextEntry(new JarEntry("META-INF/neitzel-injection/components"));
            output.write(names.getBytes(StandardCharsets.UTF_8));
        }
        return jar.toUri().toURL();
    }
}
