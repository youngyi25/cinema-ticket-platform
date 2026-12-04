package com.xinghe.cinema.movie.service;

import com.xinghe.cinema.common.exception.BizException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.Locale;
import java.util.UUID;

/**
 * 海报文件存储。文件名由服务端生成，上传内容通过文件头判断真实格式。
 */
@Service
public class PosterStorageService {

    static final long MAX_FILE_SIZE = 5L * 1024 * 1024;

    private final Path root;

    public PosterStorageService(@Value("${cinema.upload.poster-dir:./data/uploads/posters}") String posterDir) {
        this.root = Path.of(posterDir).toAbsolutePath().normalize();
    }

    public String store(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new BizException("请选择要上传的海报图片");
        }
        if (file.getSize() > MAX_FILE_SIZE) {
            throw new BizException("海报图片不能超过 5MB");
        }
        String contentType = file.getContentType() == null ? "" : file.getContentType().toLowerCase(Locale.ROOT);
        if (!contentType.equals("image/png")
                && !contentType.equals("image/jpeg")
                && !contentType.equals("image/webp")) {
            throw new BizException("海报仅支持 PNG、JPEG 或 WebP 格式");
        }

        try {
            byte[] bytes = file.getBytes();
            String extension = detectExtension(bytes);
            if (extension == null) {
                throw new BizException("上传文件不是有效的 PNG、JPEG 或 WebP 图片");
            }
            Files.createDirectories(root);
            String fileName = UUID.randomUUID().toString().replace("-", "") + extension;
            Path target = root.resolve(fileName).normalize();
            if (!target.startsWith(root)) {
                throw new BizException("海报保存路径不合法");
            }
            Files.write(target, bytes, StandardOpenOption.CREATE_NEW);
            return "/media/posters/" + fileName;
        } catch (IOException e) {
            throw new BizException("海报保存失败，请稍后重试");
        }
    }

    private String detectExtension(byte[] bytes) {
        if (bytes.length >= 8
                && (bytes[0] & 0xFF) == 0x89
                && bytes[1] == 0x50
                && bytes[2] == 0x4E
                && bytes[3] == 0x47
                && bytes[4] == 0x0D
                && bytes[5] == 0x0A
                && bytes[6] == 0x1A
                && bytes[7] == 0x0A) {
            return ".png";
        }
        if (bytes.length >= 3
                && (bytes[0] & 0xFF) == 0xFF
                && (bytes[1] & 0xFF) == 0xD8
                && (bytes[2] & 0xFF) == 0xFF) {
            return ".jpg";
        }
        if (bytes.length >= 12
                && asciiEquals(bytes, 0, "RIFF")
                && asciiEquals(bytes, 8, "WEBP")) {
            return ".webp";
        }
        return null;
    }

    private boolean asciiEquals(byte[] bytes, int offset, String value) {
        byte[] expected = value.getBytes(StandardCharsets.US_ASCII);
        for (int i = 0; i < expected.length; i++) {
            if (bytes[offset + i] != expected[i]) {
                return false;
            }
        }
        return true;
    }
}
