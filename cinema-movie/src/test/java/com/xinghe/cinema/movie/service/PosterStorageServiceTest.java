package com.xinghe.cinema.movie.service;

import com.xinghe.cinema.common.exception.BizException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.mock.web.MockMultipartFile;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Base64;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PosterStorageServiceTest {

    private static final byte[] ONE_PIXEL_PNG = Base64.getDecoder().decode(
            "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mNk+A8AAQUBAScY42YAAAAASUVORK5CYII=");

    @TempDir
    Path tempDir;

    @Test
    void storesValidPngWithGeneratedName() throws Exception {
        PosterStorageService service = new PosterStorageService(tempDir.toString());
        MockMultipartFile file = new MockMultipartFile(
                "file", "poster.png", "image/png", ONE_PIXEL_PNG);

        String url = service.store(file);

        assertThat(url).matches("/media/posters/[0-9a-f]{32}\\.png");
        String fileName = url.substring("/media/posters/".length());
        assertThat(Files.readAllBytes(tempDir.resolve(fileName))).isEqualTo(ONE_PIXEL_PNG);
    }

    @Test
    void rejectsFileWhoseContentDoesNotMatchImageHeader() {
        PosterStorageService service = new PosterStorageService(tempDir.toString());
        MockMultipartFile file = new MockMultipartFile(
                "file", "fake.png", "image/png", "not-an-image".getBytes());

        assertThatThrownBy(() -> service.store(file))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("不是有效的");
    }

    @Test
    void rejectsOversizedFile() {
        PosterStorageService service = new PosterStorageService(tempDir.toString());
        MockMultipartFile file = new MockMultipartFile(
                "file", "large.png", "image/png", new byte[(int) PosterStorageService.MAX_FILE_SIZE + 1]);

        assertThatThrownBy(() -> service.store(file))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("5MB");
    }
}
