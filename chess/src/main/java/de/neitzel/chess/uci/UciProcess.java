package de.neitzel.chess.uci;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayDeque;
import java.util.List;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/** Bounds I/O and lifetime for one session with an external UCI executable. */
final class UciProcess implements AutoCloseable {

    /** Maximum length of a line accepted from either stream. */
    private static final int MAX_LINE = 64 * 1024;
    /** Number of diagnostic lines retained from the independent error stream. */
    private static final int ERROR_LINES = 8;
    /** The process performing the request. */
    private final Process process;
    /** Writer for standard input. */
    private final BufferedWriter input;
    /** Any pending response lines or terminal marker from standard output. */
    private final ArrayBlockingQueue<Reply> stdout = new ArrayBlockingQueue<>(128);
    /** Bounded history from standard error, guarded by its monitor. */
    private final ArrayDeque<String> stderr = new ArrayDeque<>();
    /** Start of the common deadline. */
    private final long started;
    /** Total time available for handshake, commands and search, in nanoseconds. */
    private final long allowance;
    /** Reader draining standard output. */
    private final Thread outputReader;
    /** Reader draining standard error. */
    private final Thread errorReader;

    /**
     * Starts the configured process and starts draining both streams.
     *
     * @param command executable followed by any literal arguments
     * @param timeout time allowed for this session
     * @throws IOException if the executable cannot start
     */
    UciProcess(List<String> command, Duration timeout) throws IOException {
        started = System.nanoTime();
        allowance = timeout.toNanos();
        process = new ProcessBuilder(command).start();
        input = new BufferedWriter(new OutputStreamWriter(process.getOutputStream(), StandardCharsets.UTF_8));
        outputReader = Thread.ofVirtual().name("uci-stdout").start(this::readOutput);
        errorReader = Thread.ofVirtual().name("uci-stderr").start(this::readErrors);
    }

    /**
     * Writes and flushes commands within the common deadline.
     *
     * @param commands newline-free UCI commands
     * @throws IOException if input is closed or writing times out
     * @throws InterruptedException if the caller cancels the request
     */
    void send(String... commands) throws IOException, InterruptedException {
        var write = new FutureTask<Void>(() -> {
            for (String command : commands) {
                input.write(command);
                input.newLine();
            }
            input.flush();
            return null;
        });
        Thread.ofVirtual().start(write);
        try {
            write.get(remaining(), TimeUnit.NANOSECONDS);
        } catch (ExecutionException failed) {
            throw new IOException("Unable to send a UCI command" + diagnostics(), failed.getCause());
        } catch (TimeoutException expired) {
            throw new IOException("Timed out sending a UCI command" + diagnostics(), expired);
        } finally {
            write.cancel(true);
        }
    }

    /**
     * Waits for the next protocol response within the common deadline.
     *
     * @return line from standard output
     * @throws IOException on timeout, early termination or invalid stream data
     * @throws InterruptedException if the caller cancels the request
     */
    String receive() throws IOException, InterruptedException {
        Reply reply = stdout.poll(remaining(), TimeUnit.NANOSECONDS);
        if (reply == null) {
            throw new IOException("Timed out waiting for a UCI reply" + diagnostics());
        }
        if (reply.failure() != null) {
            throw new IOException(reply.failure().getMessage() + diagnostics(), reply.failure());
        }
        return reply.text().strip();
    }

    /**
     * Returns the remaining time or detects deadline exhaustion.
     *
     * @return time in nanoseconds
     * @throws IOException if the deadline has already expired
     */
    private long remaining() throws IOException {
        long left = allowance - (System.nanoTime() - started);
        if (left <= 0) {
            throw new IOException("UCI request deadline expired" + diagnostics());
        }
        return left;
    }

    /** Reads standard output and publishes a failure marker on early exit. */
    private void readOutput() {
        try (var reader = new BufferedReader(new InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8))) {
            String line;
            while ((line = readLine(reader)) != null) {
                stdout.put(new Reply(line, null));
            }
            stdout.put(new Reply(null, new IOException("Engine closed UCI output")));
        } catch (IOException failure) {
            try {
                stdout.put(new Reply(null, failure));
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
            }
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        }
    }

    /** Drains diagnostics independently so errors cannot fill the native error pipe. */
    private void readErrors() {
        try (var reader = new BufferedReader(new InputStreamReader(process.getErrorStream(), StandardCharsets.UTF_8))) {
            String line;
            while ((line = readLine(reader)) != null) {
                retainError(line);
            }
        } catch (IOException failure) {
            retainError(failure.getMessage());
        }
    }

    /**
     * Bounds the size of one line while reading it from the pipe.
     *
     * @param reader process stream
     * @return line or null at end of stream
     * @throws IOException if a line exceeds the size limit or the stream fails
     */
    private static String readLine(BufferedReader reader) throws IOException {
        var line = new StringBuilder();
        int character;
        while ((character = reader.read()) != -1 && character != '\n') {
            if (line.length() == MAX_LINE) {
                throw new IOException("External UCI engine emitted an oversized line");
            }
            line.append((char) character);
        }
        return character == -1 && line.isEmpty() ? null : line.toString();
    }

    /**
     * Adds a diagnostic line while retaining only the most recent entries.
     *
     * @param line diagnostic text
     */
    private void retainError(String line) {
        synchronized (stderr) {
            if (stderr.size() == ERROR_LINES) {
                stderr.removeFirst();
            }
            stderr.addLast(line);
        }
    }

    /**
     * Formats any captured diagnostic lines for communication errors.
     *
     * @return suffix with diagnostics, possibly empty
     */
    private String diagnostics() {
        synchronized (stderr) {
            return stderr.isEmpty() ? "" : System.lineSeparator() + String.join(System.lineSeparator(), stderr);
        }
    }

    /** Ends the request, allowing a brief graceful quit before reclaiming the process. */
    @Override
    public void close() {
        try {
            if (process.isAlive()) {
                try {
                    send("quit");
                } catch (IOException unavailable) {
                    process.destroy();
                }
                if (!process.waitFor(100, TimeUnit.MILLISECONDS)) {
                    process.destroyForcibly().waitFor(1, TimeUnit.SECONDS);
                }
            }
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        } finally {
            process.destroyForcibly();
            outputReader.interrupt();
            errorReader.interrupt();
        }
    }

    /**
     * An output line or a reader termination cause.
     *
     * @param text standard-output line on success
     * @param failure error or early end of stream
     */
    private record Reply(String text, IOException failure) {
    }
}
