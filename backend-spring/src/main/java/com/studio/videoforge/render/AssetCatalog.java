package com.studio.videoforge.render;

import com.studio.videoforge.roteiro.Visual;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.Optional;
import java.util.stream.Stream;

/** Imagens que os roteiros podem usar: {@code <assetId>.jpg}, {@code .jpeg} ou {@code .png}. */
public class AssetCatalog {

    private final Path dir;

    public AssetCatalog(Path dir) {
        this.dir = dir;
    }

    /** Recebe {@link Visual.Imagem}, e nao texto, porque ela garante que o id nao contem um caminho. */
    public Optional<Path> find(Visual.Imagem imagem) {
        return Stream.of(".jpg", ".jpeg", ".png")
                .map(extensao -> dir.resolve(imagem.assetId() + extensao))
                .filter(arquivo -> Files.isRegularFile(arquivo, LinkOption.NOFOLLOW_LINKS))
                .findFirst();
    }
}
