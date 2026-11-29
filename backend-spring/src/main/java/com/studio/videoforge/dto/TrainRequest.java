package com.studio.videoforge.dto;

public record TrainRequest(
        String manifestPath,
        Integer epochs,
        Double learningRate
) {
    public String resolvedManifestPath() {
        return (manifestPath == null || manifestPath.isBlank()) ? "data/dataset.jsonl" : manifestPath;
    }

    public int resolvedEpochs() {
        return (epochs == null || epochs <= 0) ? 5 : epochs;
    }

    public double resolvedLearningRate() {
        return (learningRate == null || learningRate <= 0.0) ? 0.001 : learningRate;
    }
}
