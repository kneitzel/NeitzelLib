package de.neitzel.net.jmap.stalwart.management;

import static de.neitzel.net.jmap.stalwart.management.RegistryWriteResult.Status.*;

import de.neitzel.net.jmap.*;
import de.neitzel.net.jmap.core.JmapSet;
import de.neitzel.net.jmap.stalwart.directory.DirectoryReference;
import de.neitzel.net.stalwart.http.*;

import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;

/**
 * Qualified Stalwart 1.2.1 registry writes under {@code urn:stalwart:jmap}.
 * Every operation verifies the effective permission and schema revision. Each
 * request targets exactly one object. Registry write responses may omit state;
 * callers must compare the existing fields before writing and reread afterwards.
 * See the <a href="https://github.com/stalwartlabs/stalwart/tree/v1.2.1/resources/schema">registry schema</a>.
 */
public final class RegistryWriter {
    /** Stalwart 1.2.1 registry types with explicitly qualified write contracts. */
    @RequiredArgsConstructor(access = AccessLevel.PRIVATE)
    public enum Kind {
        /** x:SystemSettings singleton, sysSystemSettingsUpdate. */
        SETTINGS("SystemSettings"),
        /** x:Domain, sysDomainCreate/Update/Destroy. */
        DOMAIN("Domain"),
        /** x:Account user, group or resource, sysAccountCreate/Update/Destroy. */
        ACCOUNT("Account"),
        /** x:MailingList, sysMailingListCreate/Update/Destroy. */
        MAILING_LIST("MailingList"),
        /** x:DkimSignature deletion only, sysDkimSignatureDestroy. */
        DKIM("DkimSignature");
        /** JMAP object type used when constructing method names. */
        private final String type;

        /**
         * Identifies the Stalwart 1.2.1 registry x:Type/set receiver.
         * @return wire object name including x: prefix
         */
        public String wire() {
            return "x:" + type;
        }
    }

    /** JMAP transport used for this account binding. */
    private final JmapClient client;
    /** Advertised endpoints, accounts and capabilities for the active binding. */
    private final JmapSession session;
    /** Selected account identifier in the discovered session. */
    private final String accountId;
    /** Known OAuth scopes for the current credential, when available. */
    private final Optional<Set<String>> scopes;
    /** Server-reported identity, edition and effective permissions. */
    private final StalwartAccountInfo info;
    /** Registry schema used to qualify the available operations. */
    private final StalwartSchema schema;

    /**
     * Binds calls to the Stalwart identity and authenticated schema loaded for one profile.
     * @param client JMAP transport for this profile
     * @param session discovered Session advertising urn:stalwart:jmap at the selected account
     * @param accountId wire administrative account ID
     * @param scopes known OAuth scopes, empty optional for API key or unknown grant
     * @param info effective rights from Stalwart GET /api/account
     * @param schema digest-verified schema from Stalwart GET /api/schema
     */
    public RegistryWriter(
            JmapClient client,
            JmapSession session,
            String accountId,
            Optional<Set<String>> scopes,
            StalwartAccountInfo info,
            StalwartSchema schema) {
        this.client = Objects.requireNonNull(client);
        this.session = Objects.requireNonNull(session);
        this.accountId = Objects.requireNonNull(accountId);
        this.scopes = scopes.map(Set::copyOf);
        this.info = Objects.requireNonNull(info);
        this.schema = Objects.requireNonNull(schema);
    }

    /**
     * Patches Stalwart 1.2.1 x:SystemSettings/set singleton with wire defaultDomainId,
     * requiring sysSystemSettingsUpdate and urn:stalwart:jmap.
     * @param domainId selected active domain ID
     * @return per-object outcome to reconcile against x:SystemSettings/get
     */
    public CompletableFuture<RegistryWriteResult> defaultDomain(String domainId) {
        return patch(Kind.SETTINGS, "singleton", Map.of("defaultDomainId", domainId));
    }

    /**
     * Creates Stalwart 1.2.1 x:Domain/set by wire name with sysDomainCreate and urn:stalwart:jmap.
     * @param name DNS name of the new domain
     * @return creation outcome with the ID allocated by the server
     */
    public CompletableFuture<RegistryWriteResult> createDomain(String name) {
        return create(Kind.DOMAIN, Map.of("name", name));
    }

    /**
     * Creates a qualified x:Account variant under Stalwart 1.2.1 urn:stalwart:jmap
     * with sysAccountCreate. Authentication credentials are administered separately.
     * @param variant wire @type User, Group or Resource
     * @param name wire name of the new account
     * @param domainId wire domainId of its owner domain
     * @return creation outcome or local rejection for an unqualified variant
     */
    public CompletableFuture<RegistryWriteResult> createAccount(
            String variant, String name, String domainId) {
        if (!knownAccount(variant)) return refused("unknownVariant");
        return create(Kind.ACCOUNT, Map.of("@type", variant, "name", name, "domainId", domainId));
    }

    /**
     * Creates a Stalwart 1.2.1 x:MailingList under urn:stalwart:jmap with sysMailingListCreate.
     * @param name wire name of the list
     * @param domainId wire domainId of its owner domain
     * @return creation outcome with the server-allocated list ID
     */
    public CompletableFuture<RegistryWriteResult> createMailingList(String name, String domainId) {
        return create(Kind.MAILING_LIST, Map.of("name", name, "domainId", domainId));
    }

    /**
     * Changes one qualified scalar in Stalwart 1.2.1 x:Domain, x:Account or x:MailingList
     * under urn:stalwart:jmap. Requires the target kind's sys…Update permission.
     * @param kind target registry object type
     * @param id wire ID
     * @param variant selected account's wire @type, ignored for single-variant targets
     * @param field wire name, description or Domain enable as permitted by this contract
     * @param value replacement string or boolean appropriate to the field
     * @return server outcome or unqualifiedField/unknownVariant without transmission
     */
    public CompletableFuture<RegistryWriteResult> updateScalar(
            Kind kind, String id, String variant, String field, Object value) {
        if (kind == Kind.ACCOUNT && !knownAccount(variant)) return refused("unknownVariant");
        boolean text =
                (kind == Kind.ACCOUNT || kind == Kind.DOMAIN || kind == Kind.MAILING_LIST)
                        && (field.equals("name") || field.equals("description"))
                        && value instanceof String;
        boolean flag = kind == Kind.DOMAIN && field.equals("enable") && value instanceof Boolean;
        if (!text && !flag) return refused("unqualifiedField");
        return patch(kind, id, Map.of(field, value));
    }

    /**
     * Writes a new x:EmailAlias entry at an explicitly vacant key in an owner's aliases
     * map (Stalwart 1.2.1 urn:stalwart:jmap, sysAccountUpdate or sysMailingListUpdate).
     * @param kind ACCOUNT or MAILING_LIST
     * @param ownerId wire owner ID
     * @param variant wire account @type, ignored for mailing lists
     * @param key storage key confirmed vacant by the caller's pre-write read
     * @param name wire name local to the alias domain
     * @param domainId wire domainId of the alias
     * @param enabled wire enable flag
     * @return per-owner write outcome
     */
    public CompletableFuture<RegistryWriteResult> addAlias(
            Kind kind,
            String ownerId,
            String variant,
            String key,
            String name,
            String domainId,
            boolean enabled) {
        if (!aliasOwner(kind, variant)) return refused("unknownVariant");
        return patch(
                kind,
                ownerId,
                Map.of(
                        JmapSet.path("aliases", key),
                        Map.of("name", name, "domainId", domainId, "enable", enabled)));
    }

    /**
     * Patches only the known leaves of an existing x:EmailAlias in Stalwart 1.2.1
     * urn:stalwart:jmap. Requires sysAccountUpdate or sysMailingListUpdate on the owner.
     * @param kind ACCOUNT or MAILING_LIST
     * @param ownerId wire ID of the existing owner
     * @param variant wire account @type, ignored for mailing lists
     * @param key original stored alias key
     * @param name new wire name
     * @param domainId new wire domainId
     * @param enabled new wire enable flag
     * @return per-owner write outcome preserving unmentioned fields
     */
    public CompletableFuture<RegistryWriteResult> editAlias(
            Kind kind,
            String ownerId,
            String variant,
            String key,
            String name,
            String domainId,
            boolean enabled) {
        if (!aliasOwner(kind, variant)) return refused("unknownVariant");
        return patch(
                kind,
                ownerId,
                Map.of(
                        JmapSet.path("aliases", key, "name"),
                        name,
                        JmapSet.path("aliases", key, "domainId"),
                        domainId,
                        JmapSet.path("aliases", key, "enable"),
                        enabled));
    }

    /**
     * Removes one embedded alias using its original owner and storage key.
     * Stalwart 1.2.1 urn:stalwart:jmap requires sysAccountUpdate or sysMailingListUpdate.
     * @param kind ACCOUNT or MAILING_LIST
     * @param ownerId owning wire ID which may belong to another domain
     * @param variant owning account @type, ignored for mailing lists
     * @param key original wire aliases key
     * @return per-owner update outcome
     */
    public CompletableFuture<RegistryWriteResult> removeAlias(
            Kind kind, String ownerId, String variant, String key) {
        if (!aliasOwner(kind, variant)) return refused("unknownVariant");
        return patch(kind, ownerId, Collections.singletonMap(JmapSet.path("aliases", key), null));
    }

    /**
     * Changes one User x:Account memberGroupIds entry (Stalwart 1.2.1
     * urn:stalwart:jmap, sysAccountUpdate), preserving other memberships.
     * @param userId owning user account ID
     * @param groupId target group account ID
     * @param included true to add, false to remove
     * @return per-owner update outcome
     */
    public CompletableFuture<RegistryWriteResult> membership(
            String userId, String groupId, boolean included) {
        return patch(
                Kind.ACCOUNT,
                userId,
                Collections.singletonMap(
                        JmapSet.path("memberGroupIds", groupId), included ? true : null));
    }

    /**
     * Changes one stored recipient address of x:MailingList (Stalwart 1.2.1
     * urn:stalwart:jmap, sysMailingListUpdate).
     * @param listId owner ID
     * @param address exact wire recipient text, preserving spelling
     * @param included true to add, false to remove
     * @return per-list update outcome
     */
    public CompletableFuture<RegistryWriteResult> recipient(
            String listId, String address, boolean included) {
        return patch(
                Kind.MAILING_LIST,
                listId,
                Collections.singletonMap(
                        JmapSet.path("recipients", address), included ? true : null));
    }

    /**
     * Destroys one qualified registry object using x:Type/set and the object's
     * sys…Destroy permission (Stalwart 1.2.1 urn:stalwart:jmap).
     * @param kind Domain, Account, MailingList or DkimSignature
     * @param id exact wire target ID
     * @return result including all linkedObjects references for objectIsLinked
     */
    public CompletableFuture<RegistryWriteResult> destroy(Kind kind, String id) {
        if (kind == Kind.SETTINGS) return refused("singleton");
        return send(kind, "Destroy", id, new JmapSet(Map.of(), Map.of(), List.of(id), null));
    }

    /**
     * Recognizes account variants qualified for registry writes.
     * @param variant registry account discriminator
     * @return whether the variant is supported
     */
    private static boolean knownAccount(String variant) {
        return variant != null && Set.of("User", "Group", "Resource").contains(variant);
    }

    /**
     * Checks if the selected object can own alias records.
     * @param kind registry object kind
     * @param variant registry account discriminator
     * @return whether the owner kind and variant are supported
     */
    private static boolean aliasOwner(Kind kind, String variant) {
        return kind == Kind.MAILING_LIST || kind == Kind.ACCOUNT && knownAccount(variant);
    }

    /**
     * Updates only the supplied paths on the selected registry object.
     * @param kind registry object kind
     * @param id account-local object identifier
     * @param fields named wire properties
     * @return classified write outcome
     */
    private CompletableFuture<RegistryWriteResult> patch(
            Kind kind, String id, Map<String, ?> fields) {
        return send(kind, "Update", id, new JmapSet(Map.of(), Map.of(id, fields), List.of(), null));
    }

    /**
     * Submits one registry creation with a client-side creation key.
     * @param kind registry object kind
     * @param fields named wire properties
     * @return classified creation outcome
     */
    private CompletableFuture<RegistryWriteResult> create(Kind kind, Map<String, ?> fields) {
        return send(
                kind,
                "Create",
                "new",
                new JmapSet(Map.of("new", fields), Map.of(), List.of(), null));
    }

    /**
     * Records a locally refused operation without submitting a request.
     * @param reason classification of the local refusal
     * @return completed refusal with its reason
     */
    private static CompletableFuture<RegistryWriteResult> refused(String reason) {
        return CompletableFuture.completedFuture(
                new RegistryWriteResult(REFUSED, null, reason, List.of()));
    }

    /**
     * Checks scope, rights and schema before sending a single registry write.
     * @param kind registry object kind
     * @param operation Create, Update or Destroy operation
     * @param key selected wire property or object key
     * @param edit Set operation to submit
     * @return acknowledged, refused or indeterminate outcome
     */
    private CompletableFuture<RegistryWriteResult> send(
            Kind kind, String operation, String key, JmapSet edit) {
        var account = session.accounts().get(accountId);
        if (account == null) return refused("unknownAccount");
        var gate =
                StalwartAccessDecision.forWrite(
                        account, scopes, info, "sys" + kind.type + operation, schema);
        if (gate != StalwartAccessDecision.AVAILABLE) return refused(gate.name());
        var call = edit.invocation(accountId, kind.wire(), "registry");
        return client.execute(
                        session,
                        new JmapRequest(
                                List.of(StalwartAccessDecision.CAPABILITY), List.of(call), null))
                .handle(
                        (reply, error) -> {
                            if (error != null) {
                                var cause =
                                        error instanceof CompletionException
                                                ? error.getCause()
                                                : error;
                                int status =
                                        cause instanceof JmapHttpException h
                                                ? h.status()
                                                : cause instanceof JmapRequestException p
                                                        ? p.status()
                                                        : 0;
                                if (status >= 400 && status < 500)
                                    return new RegistryWriteResult(
                                            REJECTED,
                                            operation.equals("Create") ? null : key,
                                            "http" + status,
                                            List.of());
                                return unknown();
                            }
                            var first =
                                    reply.methodResponses().stream()
                                            .filter(r -> r.callId().equals(call.callId()))
                                            .findFirst();
                            if (first.isEmpty()) return unknown();
                            var row = first.get();
                            if (row.name().equals("error")
                                    && row.arguments().get("type") instanceof String type) {
                                return new RegistryWriteResult(
                                        type.equals("serverPartialFail") ? UNKNOWN : REJECTED,
                                        operation.equals("Create") ? null : key,
                                        type,
                                        List.of());
                            }
                            if (!row.name().equals(call.name())
                                    || !accountId.equals(row.arguments().get("accountId")))
                                return unknown();
                            return decode(operation, key, row.arguments());
                        });
    }

    /**
     * Records a write whose effect cannot be determined.
     * @return indeterminate registry outcome
     */
    private static RegistryWriteResult unknown() {
        return new RegistryWriteResult(UNKNOWN, null, "outcomeUnknown", List.of());
    }

    /**
     * Checks that the registry accounts for exactly the expected operation and key.
     * @param operation Create, Update or Destroy operation
     * @param key selected wire property or object key
     * @param data parsed response arguments
     * @return validated write outcome
     */
    private static RegistryWriteResult decode(
            String operation, String key, Map<String, Object> data) {
        String success =
                switch (operation) {
                    case "Create" -> "created";
                    case "Update" -> "updated";
                    default -> "destroyed";
                };
        Object field = data.get(success);
        String failure = "not" + Character.toUpperCase(success.charAt(0)) + success.substring(1);
        Object failures = data.get(failure);
        boolean hasFailure = !empty(failures);
        boolean hasSuccess = !empty(field);
        if (hasFailure == hasSuccess) return unknown();
        // The request contained exactly one action; evidence for another action is inconsistent.
        for (String name :
                List.of(
                        "created",
                        "updated",
                        "destroyed",
                        "notCreated",
                        "notUpdated",
                        "notDestroyed")) {
            if (!name.equals(success) && !name.equals(failure) && !empty(data.get(name)))
                return unknown();
        }
        if (hasFailure) {
            if (!(failures instanceof Map<?, ?> errors)
                    || !errors.keySet().equals(Set.of(key))
                    || !(errors.get(key) instanceof Map<?, ?> error)
                    || !(error.get("type") instanceof String type)) {
                return unknown();
            }
            var links = new ArrayList<DirectoryReference>();
            Object linked = error.get("linkedObjects");
            if (linked != null) {
                if (!(linked instanceof List<?> refs)) return unknown();
                for (var ref : refs) {
                    if (!(ref instanceof Map<?, ?> link)
                            || !(link.get("object") instanceof String object)
                            || object.isBlank()
                            || !(link.get("id") instanceof String id)
                            || id.isBlank()) return unknown();
                    // Stalwart 1.2.1 serializes the registry type as e.g. "Account".
                    links.add(
                            new DirectoryReference(
                                    object.contains(":") ? object : "x:" + object, id));
                }
            }
            return new RegistryWriteResult(
                    REJECTED, operation.equals("Create") ? null : key, type, links);
        }
        if (operation.equals("Destroy")) {
            return List.of(key).equals(field)
                    ? new RegistryWriteResult(APPLIED, key, null, List.of())
                    : unknown();
        }
        if (!(field instanceof Map<?, ?> rows) || !rows.keySet().equals(Set.of(key)))
            return unknown();
        Object value = rows.get(key);
        if (operation.equals("Update")) {
            return value == null || value instanceof Map<?, ?>
                    ? new RegistryWriteResult(APPLIED, key, null, List.of())
                    : unknown();
        }
        if (!(value instanceof Map<?, ?> object)
                || !(object.get("id") instanceof String id)
                || id.isBlank()) return unknown();
        return new RegistryWriteResult(APPLIED, id, null, List.of());
    }

    /**
     * Checks for absent or empty per-object outcome collections.
     * @param value wire value to inspect
     * @return whether the supplied result contains no entries
     */
    private static boolean empty(Object value) {
        return value == null
                || value instanceof Map<?, ?> map && map.isEmpty()
                || value instanceof List<?> list && list.isEmpty();
    }
}
