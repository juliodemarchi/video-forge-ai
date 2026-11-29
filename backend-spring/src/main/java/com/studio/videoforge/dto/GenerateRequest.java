package com.studio.videoforge.dto;

public record GenerateRequest(
        String prompt,
        Integer frames,
        Integer fps,
        String outputFileName
) {
    public String resolvedPrompt() {
        return (prompt == null || prompt.isBlank()) ? "cena abstrata em movimento suave" : prompt;
    }

    public int resolvedFrames() {
        return (frames == null || frames <= 0) ? 24 : frames;
    }

    public int resolvedFps() {
        return (fps == null || fps <= 0) ? 12 : fps;
    }

    public String resolvedOutputFileName() {
        if (outputFileName == null || outputFileName.isBlank()) {
            return "video_" + System.currentTimeMillis() + ".mp4";
        }
        return outputFileName.endsWith(".mp4") ? outputFileName : outputFileName + ".mp4";
    }
}
