package com.studio.videoforge.service;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/**
 * Allocator padrao: guarda o ultimo numero em {@code .video-sequence}, protegido por lock de
 * arquivo, para que varias JVMs no mesmo disco nao recebam o mesmo nome.
 */
@Component
@ConditionalOnProperty(name = "videoforge.sequence-allocator", havingValue = "file-lock", matchIfMissing = true)
public class FileLockVideoSequenceAllocator implements VideoSequenceAllocator {

    static final String SEQUENCE_FILE = ".video-sequence";

    // FileLock vale por JVM: threads do mesmo processo receberiam OverlappingFileLockException.
    private static final Object JVM_MONITOR = new Object();

    @Override
    public String allocateNextFilename(Path baseDir) throws IOException {
        Path dir = baseDir.toAbsolutePath().normalize();
        synchronized (JVM_MONITOR) {
            Files.createDirectories(dir);
            try (FileChannel channel = FileChannel.open(dir.resolve(SEQUENCE_FILE),
                    StandardOpenOption.CREATE, StandardOpenOption.READ, StandardOpenOption.WRITE);
                 FileLock ignored = channel.lock()) {
                long next = Math.max(readLast(channel), VideoSequenceNames.highestOnDisk(dir)) + 1;
                writeLast(channel, next);
                return VideoSequenceNames.format(next);
            }
        }
    }

    private static long readLast(FileChannel channel) throws IOException {
        ByteBuffer buffer = ByteBuffer.allocate(32);
        while (buffer.hasRemaining() && channel.read(buffer) != -1) {
            // le ate o fim do arquivo
        }
        String text = new String(buffer.array(), 0, buffer.position(), StandardCharsets.US_ASCII).trim();
        try {
            return text.isEmpty() ? 0 : Long.parseLong(text);
        } catch (NumberFormatException e) {
            throw new IOException("Conteudo invalido em " + SEQUENCE_FILE + ": '" + text + "'", e);
        }
    }

    private static void writeLast(FileChannel channel, long value) throws IOException {
        ByteBuffer data = ByteBuffer.wrap(Long.toString(value).getBytes(StandardCharsets.US_ASCII));
        channel.position(0);
        while (data.hasRemaining()) {
            channel.write(data);
        }
        channel.truncate(data.limit());
        channel.force(true);
    }
}
