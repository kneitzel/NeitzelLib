package de.neitzel.fx.docking;

import de.neitzel.fx.i18n.Messages;
import java.text.MessageFormat;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.ResourceBundle;

/** Captures application wording and keeps presentation separate from diagnostic failures. */
final class DockMessages {
    /** Settings to use when no explicit override is present. */
    private final ResourceBundle defaults = ResourceBundle.getBundle("de.neitzel.fx.docking.Docking", Locale.ROOT);
    /** Application-supplied docking message replacements. */
    private final Map<String, String> overrides;
    /** Language and region used for message lookup. */
    private final Locale locale;
    /** Tracks live localized docking messages. */
    private final Messages live;

    /**
     * Creates the dock messages with resources supplied to or owned by the operation.
     *
     * @param resources resources supplied to or owned by the operation
     */
    DockMessages(ResourceBundle resources) {
        Map<String, String> captured = new HashMap<>();
        live = resources instanceof Messages messages ? messages : null;
        if (resources != null && live == null) {
            for (String key : resources.keySet()) {
                if (resources.getObject(key) instanceof String text) captured.put(key, text);
            }
        }
        overrides = Map.copyOf(captured);
        locale = resources == null || resources.getLocale() == null ? Locale.ROOT : resources.getLocale();
    }

    /**
     * Looks up replacement text in the live catalog or local overrides.
     *
     * @param key message key in the applicable localization catalog
     * @return overridden text, or null if the key has no override
     */
    private String override(String key) {
        return live != null && live.defines(key) ? live.text(key) : overrides.get(key);
    }

    /**
     * Resolves docking feedback from its message key and formatting arguments.
     *
     * @param key message key in the applicable localization catalog
     * @return docking feedback from its message key and formatting arguments
     */
    String text(String key) {
        String wording = override(key);
        if (wording != null) return wording;
        return defaults.containsKey(key) ? defaults.getString(key) : defaults.getString("dock.failure.generic");
    }

    /**
     * Resolves docking feedback from its message key and formatting arguments.
     *
     * @param key message key in the applicable localization catalog
     * @param values values retained for the current comparison or presentation
     * @return docking feedback from its message key and formatting arguments
     */
    String format(String key, Object... values) {
        return new MessageFormat(text(key), live == null ? locale : live.getLocale()).format(values);
    }

    /**
     * Resolves user-facing feedback for a docking failure.
     *
     * @param failure exception explaining the unsuccessful operation
     * @return user-facing feedback for a docking failure
     */
    String failure(DockFailure failure) {
        Objects.requireNonNull(failure, "failure");
        String codeKey = "dock.failure." + failure.code().name();
        String applicationKey = failure.messageKey();
        if (applicationKey != null && !applicationKey.isBlank()) {
            return Objects.requireNonNullElseGet(override(applicationKey), () -> text(codeKey));
        }
        String wording = override(codeKey);
        if (wording != null) return wording;
        // Keep the existing direct-message API useful when no localization key was supplied.
        return failure.message() == null || failure.message().isBlank() ? text(codeKey) : failure.message();
    }
}
