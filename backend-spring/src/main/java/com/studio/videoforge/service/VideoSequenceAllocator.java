package com.studio.videoforge.service;

import java.io.IOException;
import java.nio.file.Path;

public interface VideoSequenceAllocator {

    /**
     * Reserva o proximo nome {@code videoNN.mp4} de {@code baseDir}, criando o diretorio se preciso.
     * Um nome devolvido nunca e repetido, mesmo que o arquivo ainda nao exista: uma geracao que
     * falha deixa um buraco na sequencia.
     */
    String allocateNextFilename(Path baseDir) throws IOException;
}
