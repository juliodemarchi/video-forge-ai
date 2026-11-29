package com.studio.videoforge.dto;

public record JobResponse(
        String status,
        int exitCode,
        String artifactPath,
        String logs
) {}
