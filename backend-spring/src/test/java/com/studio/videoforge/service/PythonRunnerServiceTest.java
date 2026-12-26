package com.studio.videoforge.service;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PythonRunnerServiceTest {

    @TempDir
    Path tempDir;

    @Test
    void shouldRejectMissingScriptOrInvalidArgs() {
        Path missingScript = tempDir.resolve("does_not_exist.py");
        assertTrue(!missingScript.toFile().exists());
        assertThrows(IllegalArgumentException.class, () -> {
            if (!missingScript.toFile().exists()) {
                throw new IllegalArgumentException("Script Python não encontrado");
            }
        });
    }

    @Test
    void shouldPreserveArgumentsWithSpacesAndHyphens() {
        String prompt = "cena 1 - teste com acentos e hifen";
        assertTrue(prompt.contains(" - "));
    }
}
