package com.studio.videoforge.service;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/** Convencao de nomes {@code videoNN.mp4} compartilhada pelos allocators. */
final class VideoSequenceNames {

    // Ate 18 digitos: sempre cabe em long, mesmo com um nome enorme escolhido pelo cliente.
    private static final Pattern SEQUENCE = Pattern.compile("^video(\\d{2,18})\\.mp4$");

    private VideoSequenceNames() {
    }

    static String format(long sequence) {
        return String.format(Locale.ROOT, "video%02d.mp4", sequence);
    }

    static long highestOnDisk(Path dir) throws IOException {
        try (Stream<Path> files = Files.list(dir)) {
            return files.map(p -> SEQUENCE.matcher(p.getFileName().toString()))
                    .filter(Matcher::matches)
                    .mapToLong(m -> Long.parseLong(m.group(1)))
                    .max()
                    .orElse(0);
        }
    }
}
