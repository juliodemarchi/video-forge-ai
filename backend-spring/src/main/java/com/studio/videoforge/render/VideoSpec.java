package com.studio.videoforge.render;

/** Entrada ja validada e com os valores padrao aplicados. */
public record VideoSpec(String prompt, int frames, int fps, int width, int height) {

    private static final int MAX_PROMPT_LENGTH = 500;

    public static VideoSpec of(String prompt, Integer frames, Integer fps, Integer width, Integer height) {
        if (prompt == null || prompt.isBlank()) {
            throw new IllegalArgumentException("O campo 'prompt' e obrigatorio.");
        }
        return new VideoSpec(prompt.trim(), orDefault(frames, 48), orDefault(fps, 16),
                orDefault(width, 640), orDefault(height, 360));
    }

    public VideoSpec {
        if (prompt.length() > MAX_PROMPT_LENGTH) {
            throw new IllegalArgumentException("O campo 'prompt' deve ter no maximo " + MAX_PROMPT_LENGTH + " caracteres.");
        }
        if (prompt.indexOf('\0') >= 0) {
            throw new IllegalArgumentException("O campo 'prompt' contem caracteres invalidos.");
        }
        if (frames < 8 || frames > 180) {
            throw new IllegalArgumentException("O campo 'frames' deve estar entre 8 e 180.");
        }
        if (fps < 5 || fps > 60) {
            throw new IllegalArgumentException("O campo 'fps' deve estar entre 5 e 60.");
        }
        if (width < 160 || width > 1280 || height < 120 || height > 720 || width % 2 != 0 || height % 2 != 0) {
            throw new IllegalArgumentException("Dimensoes invalidas: use largura par entre 160..1280 e altura par entre 120..720.");
        }
    }

    private static int orDefault(Integer value, int fallback) {
        return value != null ? value : fallback;
    }
}
