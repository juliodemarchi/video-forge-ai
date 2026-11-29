package com.studio.videoforge.dto;

import java.time.Instant;

public record VideoInfo(
        String filename,
        long sizeBytes,
        Instant lastModified
) {
}
