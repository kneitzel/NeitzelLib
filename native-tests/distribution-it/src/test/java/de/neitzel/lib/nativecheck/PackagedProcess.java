package de.neitzel.lib.nativecheck;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.TimeUnit;

/** Runs one externally packaged program while retaining its output and enforcing a deadline. */
final class PackagedProcess {

    /** Prevents construction of the command driver. */
    private PackagedProcess() {}

    /**
     * Starts a command with separate stdout/stderr logs and a finite timeout.
     *
     * @param name basename for the log files
     * @param work working directory of the command
     * @param command argument vector
     * @param timeout allowed duration before cleanup
     * @return the exit code and both output streams
     * @throws IOException if the command cannot be started, logged or completed before the timeout
     * @throws InterruptedException if the driving thread is interrupted
     */
    static Result run(String name, Path work, List<String> command, Duration timeout)
            throws IOException, InterruptedException {
        Path logs = Files.createDirectories(Path.of(System.getProperty("native.tests.logs")));
        Path stdout = logs.resolve(name + ".stdout");
        Path stderr = logs.resolve(name + ".stderr");
        Process process = new ProcessBuilder(command)
                .directory(work.toFile())
                .redirectOutput(stdout.toFile())
                .redirectError(stderr.toFile())
                .start();
        try {
            process.getOutputStream().close();
            if (!process.waitFor(timeout.toMillis(), TimeUnit.MILLISECONDS)) {
                throw new IOException("Timed out after " + timeout + ": " + command);
            }
            return new Result(process.exitValue(), Files.readString(stdout), Files.readString(stderr));
        } catch (IOException | InterruptedException failure) {
            if (process.isAlive()) {
                try {
                    terminate(process);
                } catch (IOException | InterruptedException cleanupFailure) {
                    failure.addSuppressed(cleanupFailure);
                    if (cleanupFailure instanceof InterruptedException) {
                        Thread.currentThread().interrupt();
                    }
                }
            }
            throw failure;
        }
    }

    /**
     * Terminates known children first and lets their parent collect their process statuses.
     *
     * @param process timed-out process
     * @throws IOException if a process survives forced termination
     * @throws InterruptedException if the driving thread is interrupted while waiting
     */
    private static void terminate(Process process) throws IOException, InterruptedException {
        var children = process.descendants().toList();
        children.forEach(ProcessHandle::destroyForcibly);
        try {
            if (!process.waitFor(1, TimeUnit.SECONDS)) {
                process.destroyForcibly();
                if (!process.waitFor(1, TimeUnit.SECONDS)) {
                    throw new IOException("Process survived forced termination: " + process.pid());
                }
            }
        } catch (InterruptedException interrupted) {
            process.destroyForcibly();
            throw interrupted;
        }
        var survivors = children.stream().filter(ProcessHandle::isAlive).map(ProcessHandle::pid).toList();
        if (!survivors.isEmpty()) {
            throw new IOException("Child processes survived forced termination: " + survivors);
        }
    }

    /**
     * Captures a completed child process.
     *
     * @param exit process exit status
     * @param stdout text from standard output
     * @param stderr text from standard error
     */
    record Result(int exit, String stdout, String stderr) {
        /**
         * Includes both streams for assertion failures.
         *
         * @return process output with stream labels
         */
        String output() {
            return "stdout:\n" + stdout + "\nstderr:\n" + stderr;
        }
    }
}
