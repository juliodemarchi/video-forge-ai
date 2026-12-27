package com.studio.videoforge.render;

import com.studio.videoforge.roteiro.Roteiro;
import java.nio.file.Path;

public interface VideoRenderer {

    /** Bloqueia ate gravar o MP4 em {@code output}. */
    void render(Roteiro roteiro, Path output) throws RenderException, InterruptedException;
}
