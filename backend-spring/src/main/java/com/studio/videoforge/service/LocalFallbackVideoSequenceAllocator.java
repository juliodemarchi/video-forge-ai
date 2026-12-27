package com.studio.videoforge.service;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/**
 * Reserva em memoria, valida apenas dentro de uma JVM. Para discos sem suporte a lock de arquivo;
 * ative com {@code videoforge.sequence-allocator=local}.
 */
@Component
@ConditionalOnProperty(name = "videoforge.sequence-allocator", havingValue = "local")
public class LocalFallbackVideoSequenceAllocator implements VideoSequenceAllocator {

    private final Map<Path, Long> lastByDir = new HashMap<>();

    @Override
    public synchronized String allocateNextFilename(Path baseDir) throws IOException {
        Path dir = baseDir.toAbsolutePath().normalize();
        Files.createDirectories(dir);
        long next = Math.max(lastByDir.getOrDefault(dir, 0L), VideoSequenceNames.highestOnDisk(dir)) + 1;
        lastByDir.put(dir, next);
        return VideoSequenceNames.format(next);
    }
}
