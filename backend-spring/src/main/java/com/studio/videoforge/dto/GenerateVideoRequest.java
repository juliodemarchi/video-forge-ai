package com.studio.videoforge.dto;

public record GenerateVideoRequest(
        String prompt,
        Integer frames,
        Integer fps,
        Integer width,
        Integer height,
        String filename
) {
}
