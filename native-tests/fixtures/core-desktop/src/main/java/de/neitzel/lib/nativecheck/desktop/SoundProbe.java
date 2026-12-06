package de.neitzel.lib.nativecheck.desktop;

import de.neitzel.core.sound.ToneGenerator;
import java.io.IOException;
import java.nio.file.Path;
import java.util.Arrays;
import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.DataLine;
import javax.sound.sampled.LineUnavailableException;
import javax.sound.sampled.SourceDataLine;
import javax.sound.sampled.UnsupportedAudioFileException;

/** Checks the JavaSound provider and the public tone helper using separate process cases. */
public final class SoundProbe {

    /** This application runs through its entry point. */
    private SoundProbe() {
    }

    /**
     * Tests WAV decoding or attempts playback in an environment selected by the outer driver.
     * @param args input mode and, for decoding, the paths of valid and unsupported audio files
     * @throws IOException if a WAV fixture cannot be read
     * @throws UnsupportedAudioFileException if the standard WAV decoder cannot recognize the fixture
     * @throws LineUnavailableException if an explicitly requested playback line cannot be opened
     */
    public static void main(String[] args) throws IOException, UnsupportedAudioFileException,
            LineUnavailableException {
        switch (args[0]) {
            case "decode" -> checkDecoder(Path.of(args[1]), Path.of(args[2]));
            case "missing-mixer" -> checkMissingMixer();
            case "play" -> {
                ToneGenerator.playTone(440, 20);
                System.out.println("PASS public tone playback");
            }
            default -> throw new IllegalArgumentException("Unknown sound case");
        }
    }

    /**
     * Decodes the reference WAV and checks the JDK's exception for unsupported input bytes.
     * @param input path of a three-frame little-endian PCM wave file
     * @param invalid path of bytes without an audio decoder
     * @throws IOException if the fixture audio cannot be read
     * @throws UnsupportedAudioFileException if the valid WAV cannot be decoded
     */
    private static void checkDecoder(Path input, Path invalid) throws IOException, UnsupportedAudioFileException {
        try (var audio = AudioSystem.getAudioInputStream(input.toFile())) {
            if (audio.getFrameLength() != 3 || audio.getFormat().getChannels() != 1
                    || audio.getFormat().getSampleRate() != 8000 || audio.getFormat().getSampleSizeInBits() != 16
                    || !Arrays.equals(audio.readAllBytes(), new byte[]{0, 0, 0, 16, 0, -16})) {
                throw new AssertionError("Decoded WAV did not match the expected PCM samples");
            }
        }
        try (var unexpected = AudioSystem.getAudioInputStream(invalid.toFile())) {
            throw new AssertionError("Unsupported bytes unexpectedly selected an audio decoder");
        } catch (UnsupportedAudioFileException expected) {
            System.out.println("PASS PCM decoding and unsupported audio");
        }
    }

    /**
     * Exercises the public helper when JavaSound has no mixer supporting the required output.
     * @throws LineUnavailableException if an installed line fails after selection
     */
    private static void checkMissingMixer() throws LineUnavailableException {
        var format = new AudioFormat(44100, 16, 2, true, false);
        if (AudioSystem.isLineSupported(new DataLine.Info(SourceDataLine.class, format))) {
            throw new AssertionError("This environment has a mixer supporting the tone format");
        }
        try {
            ToneGenerator.playTone(440, 20);
        } catch (IllegalArgumentException expected) {
            System.out.println("PASS missing mixer: " + expected.getClass().getSimpleName());
            return;
        }
        throw new AssertionError("Audio playback unexpectedly succeeded in the missing-mixer environment");
    }
}
