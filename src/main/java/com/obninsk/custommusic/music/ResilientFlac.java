package com.obninsk.custommusic.music;

import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioInputStream;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.spi.AudioFileReader;
import javax.sound.sampled.spi.FormatConversionProvider;
import java.io.EOFException;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.util.function.Consumer;

/** On a decoder failure reopen with the next matching reader/converter pair and
 * discard already delivered PCM bytes. The source file itself is never changed. */
public final class ResilientFlac extends InputStream {
    private final File file;
    private final AudioFormat target;
    private final Consumer<String> log;
    private AudioInputStream pcm;
    private int provider = -1;
    private long position;
    private boolean closed;

    private ResilientFlac(File file, AudioFormat target, Consumer<String> log) throws IOException {
        this.file = file;
        this.target = target;
        this.log = log;
        if (!switchProvider(0, 0)) throw new IOException("No compatible FLAC decoder for " + target);
    }

    public static AudioInputStream open(File file, AudioFormat target, Consumer<String> log) throws IOException {
        return new AudioInputStream(new ResilientFlac(file, target, log), target, AudioSystem.NOT_SPECIFIED);
    }

    private boolean switchProvider(int start, long discard) {
        for (int i = start; i < AudioSpiSelector.FLAC_READERS.length; i++) {
            AudioInputStream input = null;
            AudioInputStream converted = null;
            try {
                AudioFileReader reader = (AudioFileReader) Class.forName(AudioSpiSelector.FLAC_READERS[i]).getDeclaredConstructor().newInstance();
                FormatConversionProvider converter = (FormatConversionProvider) Class.forName(AudioSpiSelector.FLAC_CONVERTERS[i]).getDeclaredConstructor().newInstance();
                input = reader.getAudioInputStream(file);
                converted = input.getFormat().matches(target) ? input : converter.getAudioInputStream(target, input);
                if (discard > 0) {
                    byte[] buf = new byte[8192 - 8192 % Math.max(1, target.getFrameSize())];
                    long left = discard;
                    while (left > 0) {
                        int n = converted.read(buf, 0, (int) Math.min(left, buf.length));
                        if (n <= 0) throw new EOFException("Decoder ended while restoring playback position");
                        left -= n;
                    }
                }
                pcm = converted;
                provider = i;
                log.accept("FLAC decoder: " + AudioSpiSelector.FLAC_READERS[i] + " (PCM offset " + discard + ")");
                return true;
            } catch (Exception | LinkageError error) {
                log.accept("FLAC decoder unavailable: " + AudioSpiSelector.FLAC_READERS[i] + " - " + error);
                try { if (converted != null) converted.close(); else if (input != null) input.close(); } catch (IOException ignored) {}
            }
        }
        return false;
    }

    @Override public int read(byte[] b, int off, int len) throws IOException {
        if (closed) throw new IOException("Stream closed");
        if (len == 0) return 0;
        while (true) {
            try {
                int n = pcm.read(b, off, len);
                if (n > 0) position += n;
                return n;
            } catch (Exception | LinkageError failure) {
                int next = provider + 1;
                log.accept("FLAC decoder failed while reading at PCM byte " + position + ": " + failure);
                try { pcm.close(); } catch (Exception ignored) {}
                if (!switchProvider(next, position)) throw new IOException("FLAC decoding failed; no usable fallback", failure);
            }
        }
    }

    @Override public int read() throws IOException {
        // AudioInputStream requests whole frames; support the 1-byte API with a
        // clear exception instead of consuming incomplete frames silently.
        throw new IOException("Use frame-aligned reads for PCM audio");
    }

    @Override public void close() throws IOException {
        if (!closed) { closed = true; if (pcm != null) pcm.close(); }
    }
}
