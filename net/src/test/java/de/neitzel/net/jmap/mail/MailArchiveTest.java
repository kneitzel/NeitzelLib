package de.neitzel.net.jmap.mail;

import static org.junit.jupiter.api.Assertions.*;

import de.neitzel.net.jmap.*;
import de.neitzel.net.jmap.fixture.StandardServer;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.atomic.*;

/** Checks MIME imports and independent streaming of selected attachments. */
class MailArchiveTest {
    /** Creates an isolated test instance for JUnit. */
    MailArchiveTest() {}

    /**
     * Checks that a redirect or non-JMAP success response leaves the import outcome indeterminate.
     * @throws Exception if fixture setup, the exchange or teardown fails
     */
    @Test void nonJmapSuccessAndRedirectCannotRuleOutAnAppliedImport() throws Exception {
        try(var wire=new StandardServer(Map.of(MailAccount.CAPABILITY,Map.of()))){
            for(int status: List.of(204,303,403,503)){
                String path="/import-response-"+status;
                wire.endpoint(path,ex->{try(ex){ex.sendResponseHeaders(status,-1);}});
                var old=wire.session;
                var session=new JmapSession(old.username(),old.state(),old.apiUrl().resolve(path),old.downloadUrl(),old.uploadUrl(),
                        old.eventSourceUrl(),old.capabilities(),old.accounts(),old.primaryAccounts());
                var archive=new MailArchive(new MailAccount(wire.client,session,"a"));
                var result=archive.importBlob(new JmapBlob("a","uploaded","message/rfc822",12),"inbox",null).join();
                assertEquals(status==403?EmailImportResult.Status.REJECTED:EmailImportResult.Status.UNKNOWN,result.status());
            }
        }
    }

    /**
     * Checks MIME import, header-only projection and independent streaming of the selected attachment.
     * @param tmp temporary directory managed by JUnit
     * @throws Exception if fixture setup, the exchange or teardown fails
     */
    @Test
    void importsMimeAndSeparatesHeaderProjectionFromAttachmentStreaming(@TempDir Path tmp)
            throws Exception {
        try (var wire = new StandardServer(Map.of(MailAccount.CAPABILITY, Map.of()))) {
            var mime =
                    ("From: a@example.test\r\n"
                         + "To: b@example.test\r\n"
                         + "Subject: Fixture\r\n"
                         + "MIME-Version: 1.0\r\n"
                         + "Content-Type: multipart/mixed; boundary=z\r\n\r\n"
                         + "--z\r\n"
                         + "Content-Type: text/plain\r\n\r\n"
                         + "text\r\n"
                         + "--z\r\n"
                         + "Content-Type: application/octet-stream\r\n"
                         + "Content-Disposition: attachment; filename=x.bin\r\n"
                         + "Content-Transfer-Encoding: base64\r\n\r\n"
                         + "AAEC/w==\r\n"
                         + "--z--\r\n")
                            .getBytes(StandardCharsets.US_ASCII);
            var uploaded = new AtomicReference<byte[]>();
            var downloads = new AtomicInteger();
            wire.endpoint(
                    "/upload/",
                    ex -> {
                        try (ex) {
                            uploaded.set(ex.getRequestBody().readAllBytes());
                            var data =
                                    ("{\"blobId\":\"uploaded\",\"accountId\":\"a\",\"type\":\"message/rfc822\",\"size\":"
                                                    + mime.length
                                                    + "}")
                                            .getBytes(StandardCharsets.UTF_8);
                            ex.sendResponseHeaders(201, data.length);
                            ex.getResponseBody().write(data);
                        }
                    });
            wire.endpoint(
                    "/download/a/attachment/",
                    ex -> {
                        try (ex) {
                            downloads.incrementAndGet();
                            byte[] data = {0, 1, 2, -1};
                            ex.sendResponseHeaders(200, data.length);
                            ex.getResponseBody().write(data);
                        }
                    });
            var archive = new MailArchive(new MailAccount(wire.client, wire.session, "a"));
            Path file = Files.write(tmp.resolve("mail.eml"), mime);
            var blob = archive.upload(file).join();
            assertArrayEquals(mime, uploaded.get());
            var reject = new AtomicBoolean();
            wire.reply =
                    (name, args) ->
                            switch (name) {
                                case "Email/import" -> {
                                    var spec =
                                            args.getAsJsonObject("emails")
                                                    .getAsJsonObject("message");
                                    assertEquals("uploaded", spec.get("blobId").getAsString());
                                    assertTrue(
                                            spec.getAsJsonObject("mailboxIds")
                                                    .get("inbox")
                                                    .getAsBoolean());
                                    yield reject.get()
                                            ? Map.of(
                                                    "accountId",
                                                    "a",
                                                    "newState",
                                                    "s",
                                                    "notCreated",
                                                    Map.of(
                                                            "message",
                                                            Map.of(
                                                                    "type",
                                                                    "alreadyExists",
                                                                    "existingId",
                                                                    "m")))
                                            : Map.of(
                                                    "accountId",
                                                    "a",
                                                    "newState",
                                                    "s",
                                                    "created",
                                                    Map.of(
                                                            "message",
                                                            Map.of(
                                                                    "id",
                                                                    "m",
                                                                    "blobId",
                                                                    "normalized",
                                                                    "threadId",
                                                                    "t",
                                                                    "size",
                                                                    mime.length)));
                                }
                                case "Thread/get" ->
                                        Map.of(
                                                "accountId",
                                                "a",
                                                "state",
                                                "t",
                                                "notFound",
                                                List.of(),
                                                "list",
                                                List.of(
                                                        Map.of(
                                                                "id",
                                                                "t",
                                                                "emailIds",
                                                                List.of("m", "another"))));
                                default -> {
                                    var fields =
                                            args.getAsJsonArray("properties").asList().stream()
                                                    .map(com.google.gson.JsonElement::getAsString)
                                                    .toList();
                                    var item = new HashMap<String, Object>(Map.of("id", "m"));
                                    if (fields.contains("attachments"))
                                        item.put(
                                                "attachments",
                                                List.of(
                                                        Map.of(
                                                                "blobId",
                                                                "attachment",
                                                                "type",
                                                                "application/octet-stream")));
                                    if (fields.contains("subject")) item.put("subject", "Fixture");
                                    yield Map.of(
                                            "accountId",
                                            "a",
                                            "state",
                                            "s",
                                            "list",
                                            List.of(item),
                                            "notFound",
                                            List.of());
                                }
                            };
            var imported = archive.importBlob(blob, "inbox", null).join();
            assertEquals(EmailImportResult.Status.CREATED, imported.status());
            assertEquals("normalized", imported.blobId());
            assertEquals(
                    "Fixture",
                    archive.headers(List.of(imported.emailId()))
                            .result()
                            .toCompletableFuture()
                            .join()
                            .objects()
                            .get("m")
                            .get("subject"));
            assertEquals(
                    List.of("m", "another"),
                    archive.threads(List.of(imported.threadId()))
                            .result()
                            .toCompletableFuture()
                            .join()
                            .objects()
                            .get("t")
                            .get("emailIds"));
            assertEquals(0, downloads.get());
            var metadata =
                    archive.bodyStructure(List.of("m"))
                            .result()
                            .toCompletableFuture()
                            .join()
                            .objects()
                            .get("m");
            var attachment = (Map<?, ?>) ((List<?>) metadata.get("attachments")).getFirst();
            var bytes =
                    archive.readBlob(
                                    (String) attachment.get("blobId"),
                                    "application/octet-stream",
                                    "part.bin",
                                    java.io.InputStream::readAllBytes)
                            .join();
            assertArrayEquals(new byte[] {0, 1, 2, -1}, bytes);
            assertEquals(1, downloads.get());
            reject.set(true);
            var failure = archive.importBlob(blob, "inbox", null).join();
            assertEquals(EmailImportResult.Status.REJECTED, failure.status());
            assertEquals("alreadyExists", failure.error().get("type"));
            assertThrows(
                    java.util.concurrent.CompletionException.class,
                    () -> archive.upload(tmp.resolve("absent.eml")).join());
            wire.reply = (n, a) -> Map.of("accountId", "a", "newState", "s");
            assertEquals(
                    EmailImportResult.Status.UNKNOWN,
                    archive.importBlob(blob, "inbox", null).join().status());
        }
    }
}
