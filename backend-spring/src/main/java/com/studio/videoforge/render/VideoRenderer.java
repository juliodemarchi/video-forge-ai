package com.studio.videoforge.render;

import java.nio.file.Path;

public interface VideoRenderer {

    /** Bloqueia ate gravar o MP4 em {@code output}. */
    void render(VideoSpec spec, Path output) throws RenderException, InterruptedException;
}
