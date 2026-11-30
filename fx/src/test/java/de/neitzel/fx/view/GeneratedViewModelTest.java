package de.neitzel.fx.view;

import static org.junit.jupiter.api.Assertions.*;

import javafx.beans.property.*;

import org.junit.jupiter.api.Test;

/** Exercises generated view model through its observable behavior and failure cases. */
public class GeneratedViewModelTest {

    /** Creates the GeneratedViewModelTest fixture. */
    public GeneratedViewModelTest() {}

    /** Supplies the node fixture for {@code GeneratedViewModelTest}. */
    public static class Node {

        /** Creates the Node fixture. */
        public Node() {}

        /** Name used to resolve the requested entry. */
        private String name = "sample";
        /** Window inheriting theme settings from its owner. */
        private Node child;

        /**
         * Reads name used to resolve the requested entry.
         *
         * @return name used to resolve the requested entry
         */
        public String getName() {
            return name;
        }

        /**
         * Updates name used to resolve the requested entry.
         *
         * @param n character value used by the operation
         */
        public void setName(String n) {
            name = n;
        }

        /**
         * Reads window inheriting theme settings from its owner.
         *
         * @return window inheriting theme settings from its owner
         */
        public Node getChild() {
            return child;
        }

        /**
         * Updates window inheriting theme settings from its owner.
         *
         * @param n target node for the input gesture
         */
        public void setChild(Node n) {
            child = n;
        }
    }

    /** Supplies the special fixture for {@code GeneratedViewModelTest}. */
    public static class Special extends Node {

        /** Creates the Special fixture. */
        public Special() {}
    }

    /** Supplies the generated fixture for {@code GeneratedViewModelTest}. */
    public static class Generated extends ViewModel {
        /**
         * Initializes the generated fixture for {@code GeneratedViewModelTest}.
         *
         * @param n target node for the input gesture
         */
        public Generated(Node n) {
            super(n);
        }

        /**
         * Exposes name used to resolve the requested entry for JavaFX observation and binding.
         *
         * @return observable name used to resolve the requested entry
         */
        public StringProperty nameProperty() {
            return (StringProperty) storedProperty("name");
        }

        /**
         * Exposes window inheriting theme settings from its owner for JavaFX observation and binding.
         *
         * @return observable window inheriting theme settings from its owner
         */
        @SuppressWarnings("unchecked")
        public Property<Generated> childProperty() {
            return (Property<Generated>) (Property<?>) storedProperty("child");
        }

        /**
         * Exposes whether the condition matches absent column values for JavaFX observation and binding.
         *
         * @return observable whether the condition matches absent column values
         */
        public Property<?> missingProperty() {
            return storedProperty("missing");
        }
    }

    /** Supplies the custom fixture for {@code GeneratedViewModelTest}. */
    public static class Custom extends Generated {
        /**
         * Initializes the custom fixture for {@code GeneratedViewModelTest}.
         *
         * @param n target node for the input gesture
         */
        public Custom(Node n) {
            super(n);
        }
    }

    /** Supplies the other fixture for {@code GeneratedViewModelTest}. */
    public static class Other extends Generated {
        /**
         * Initializes the other fixture for {@code GeneratedViewModelTest}.
         *
         * @param n target node for the input gesture
         */
        public Other(Node n) {
            super(n);
        }
    }

    /** Supplies the specific fixture for {@code GeneratedViewModelTest}. */
    public static class Specific extends Generated {
        /**
         * Initializes the specific fixture for {@code GeneratedViewModelTest}.
         *
         * @param n specialized model whose generated view model is extended
         */
        public Specific(Special n) {
            super(n);
        }
    }

    /** Supplies the registry fixture for {@code GeneratedViewModelTest}. */
    @ViewModelRegistration(
            model = Node.class,
            generated = Generated.class,
            defaultType = Custom.class)
    @ViewModelRegistration(
            model = Special.class,
            generated = Specific.class,
            defaultType = Specific.class)
    public static class Registry implements ViewModelRegistry {
        /** Initializes the registry fixture for {@code GeneratedViewModelTest}. */
        public Registry() {
            throw new AssertionError("Provider executed");
        }
    }

    /** Checks that stored properties write back and share cycles and messages. */
    @Test
    void storedPropertiesWriteBackAndShareCyclesAndMessages() {
        Node n = new Node();
        n.setChild(n);
        var vm = (Custom) ViewModels.of(n);
        assertSame(vm.nameProperty(), vm.property("name"));
        vm.nameProperty().set("changed");
        assertEquals("changed", n.getName());
        assertSame(vm, vm.childProperty().getValue());
        assertSame(vm, ViewModels.of(n, Generated.class));
        vm.addMessage(new Message(Message.Severity.INFO, "notice", "name"));
        assertEquals("notice", vm.property("latestMessage").getValue());
        assertThrows(IllegalArgumentException.class, vm::missingProperty);
        assertThrows(IllegalArgumentException.class, () -> ViewModels.of(n, Other.class));
    }

    /** Checks that explicit and most specific defaults and null children. */
    @Test
    void explicitAndMostSpecificDefaultsAndNullChildren() {
        Node n = new Node();
        var custom = (Other) ViewModels.of(n, Other.class);
        assertNull(custom.childProperty().getValue());
        assertSame(custom, ViewModels.of(n));
        assertInstanceOf(Specific.class, ViewModels.of(new Special()));
        assertThrows(IllegalArgumentException.class, () -> ViewModels.of(new Node(), String.class));
    }

    /** Supplies the conflict fixture for {@code GeneratedViewModelTest}. */
    @ViewModelRegistration(
            model = Node.class,
            generated = Generated.class,
            defaultType = Other.class)
    public static class Conflict implements ViewModelRegistry {

        /** Creates the Conflict fixture. */
        public Conflict() {}
    }

    /** Supplies the failing fixture for {@code GeneratedViewModelTest}. */
    public static class Failing extends Generated {
        /**
         * Initializes the failing fixture for {@code GeneratedViewModelTest}.
         *
         * @param n target node for the input gesture
         */
        public Failing(Node n) {
            super(n);
            throw new IllegalStateException("failed constructor");
        }
    }

    /**
     * Checks that conflicting services identify both origins.
     *
     * @throws Exception if a fixture action fails or its result cannot be obtained
     */
    @Test
    void conflictingServicesIdentifyBothOrigins() throws Exception {
        var folder = java.nio.file.Files.createTempDirectory("viewmodel-services-");
        var service = folder.resolve("META-INF/services/de.neitzel.fx.view.ViewModelRegistry");
        java.nio.file.Files.createDirectories(service.getParent());
        java.nio.file.Files.writeString(service, Conflict.class.getName());
        try (var loader =
                new java.net.URLClassLoader(
                        new java.net.URL[] {folder.toUri().toURL()}, getClass().getClassLoader())) {
            var error =
                    assertThrows(
                            IllegalArgumentException.class,
                            () -> ViewModelDefaults.select(Node.class, null, loader));
            assertTrue(error.getMessage().contains(Registry.class.getName()));
            assertTrue(error.getMessage().contains(Conflict.class.getName()));
        } finally {
            try (var paths = java.nio.file.Files.walk(folder)) {
                for (var p : paths.sorted(java.util.Comparator.reverseOrder()).toList())
                    java.nio.file.Files.delete(p);
            }
        }
    }

    /** Checks that failed construction does not retain partial instance. */
    @Test
    void failedConstructionDoesNotRetainPartialInstance() {
        Node n = new Node();
        assertThrows(IllegalStateException.class, () -> ViewModels.of(n, Failing.class));
        assertInstanceOf(Custom.class, ViewModels.of(n));
    }
}
