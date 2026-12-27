package com.studio.videoforge.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.studio.videoforge.VideoForgeApplication;
import com.studio.videoforge.dto.GenerateRequest;
import com.studio.videoforge.dto.JobResponse;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.boot.test.context.ConfigDataApplicationContextInitializer;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

class VideoSequenceAllocatorTest {

    @TempDir
    Path dir;

    static Stream<VideoSequenceAllocator> allocators() {
        return Stream.of(new FileLockVideoSequenceAllocator(), new LocalFallbackVideoSequenceAllocator());
    }

    @ParameterizedTest
    @MethodSource("allocators")
    void continuesAfterHighestAndNeverRepeatsUnusedNames(VideoSequenceAllocator allocator) throws IOException {
        Files.createFile(dir.resolve("video01.mp4"));
        Files.createFile(dir.resolve("video07.mp4"));
        Files.createFile(dir.resolve("video99999999999999999999.mp4"));

        assertEquals("video08.mp4", allocator.allocateNextFilename(dir));
        assertEquals("video09.mp4", allocator.allocateNextFilename(dir));
    }

    @ParameterizedTest
    @MethodSource("allocators")
    void concurrentCallsReceiveDistinctNames(VideoSequenceAllocator allocator) throws Exception {
        List<Callable<String>> tasks = new ArrayList<>();
        for (int i = 0; i < 100; i++) {
            tasks.add(() -> allocator.allocateNextFilename(dir));
        }
        Set<String> names = new HashSet<>();
        try (var pool = Executors.newFixedThreadPool(16)) {
            for (Future<String> f : pool.invokeAll(tasks)) {
                names.add(f.get());
            }
        }
        assertEquals(100, names.size());
    }

    @Test
    void fileLockIsSafeAcrossProcesses() throws Exception {
        List<Process> processes = new ArrayList<>();
        for (int i = 0; i < 3; i++) {
            processes.add(new ProcessBuilder(
                    Path.of(System.getProperty("java.home"), "bin", "java").toString(),
                    "-cp", System.getProperty("java.class.path"),
                    AllocatorProcess.class.getName(), dir.toString())
                    .redirectError(ProcessBuilder.Redirect.INHERIT).start());
        }
        List<String> names = new ArrayList<>();
        for (Process p : processes) {
            names.addAll(new String(p.getInputStream().readAllBytes()).lines().toList());
            assertEquals(0, p.waitFor());
        }
        assertEquals(150, names.size());
        assertEquals(150, new HashSet<>(names).size());
    }

    static final class AllocatorProcess {
        public static void main(String[] args) throws IOException {
            for (int i = 0; i < 50; i++) {
                System.out.println(new FileLockVideoSequenceAllocator().allocateNextFilename(Path.of(args[0])));
            }
        }
    }

    @Test
    void corruptSequenceFileFailsInsteadOfRepeatingNames() throws IOException {
        Files.writeString(dir.resolve(FileLockVideoSequenceAllocator.SEQUENCE_FILE), "lixo");
        assertThrows(IOException.class, () -> new FileLockVideoSequenceAllocator().allocateNextFilename(dir));
    }

    @Test
    void springSelectsAllocatorByProperty() {
        ApplicationContextRunner runner =
                new ApplicationContextRunner()
                        .withInitializer(new ConfigDataApplicationContextInitializer())
                        .withUserConfiguration(VideoForgeApplication.class);
        runner.run(ctx -> {
            assertInstanceOf(FileLockVideoSequenceAllocator.class, ctx.getBean(VideoSequenceAllocator.class));
            ctx.getBean(PythonRunnerService.class);
        });
        runner.withPropertyValues("videoforge.sequence-allocator=local").run(ctx ->
                assertInstanceOf(LocalFallbackVideoSequenceAllocator.class, ctx.getBean(VideoSequenceAllocator.class)));
    }

    @Test
    void jobGenerationWritesToTheListedVideosDirectory() throws IOException {
        Path script = dir.resolve("ml-engine-python/generate_video.py");
        Files.createDirectories(script.getParent());
        Files.writeString(script, """
                import sys
                open(sys.argv[sys.argv.index("--output") + 1], "wb").write(b"fake")
                """);
        VideoArtifactService artifacts = new VideoArtifactService(dir);

        JobResponse response = new PythonRunnerService(artifacts)
                .runGeneration(new GenerateRequest("gato", null, null, null));

        assertEquals("COMPLETED", response.status());
        assertTrue(Files.isRegularFile(dir.resolve("outputs/videos/video01.mp4")));
        assertEquals("video01.mp4", artifacts.listVideos().getFirst().filename());
    }
}
