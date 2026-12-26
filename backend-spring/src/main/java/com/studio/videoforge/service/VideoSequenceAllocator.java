package com.studio.videoforge.service;

import java.nio.file.Path;

public interface VideoSequenceAllocator {
    String allocateNextFilename(Path baseDir);
}
