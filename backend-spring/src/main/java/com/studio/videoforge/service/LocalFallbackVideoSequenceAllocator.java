package com.studio.videoforge.service;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnMissingBean(VideoSequenceAllocator.class)
public class LocalFallbackVideoSequenceAllocator implements VideoSequenceAllocator {

    private final Object monitor = new Object();

    @Override
    public String allocateNextFilename(Path baseDir) {
        Path normalizedBase = baseDir.toAbsolutePath().normalize();
        synchronized (monitor) {
            int next = 1;
            while (true) {
                String candidate = String.format(Locale.ROOT, "video%02d.mp4", next);
                Path target = normalizedBase.resolve(candidate).normalize();
                if (!Files.exists(target)) {
                    return candidate;
                }
                next++;
            }
        }
    }
}
