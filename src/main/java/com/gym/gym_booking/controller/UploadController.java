package com.gym.gym_booking.controller;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/upload")
public class UploadController {

    private static final Logger log = LoggerFactory.getLogger(UploadController.class);
    private static final long MAX_FILE_SIZE = 5 * 1024 * 1024; // 5MB

    private final Path uploadRoot;

    public UploadController(@Value("${gym.upload.dir:uploads}") String uploadDir) {
        this.uploadRoot = Paths.get(uploadDir).toAbsolutePath().normalize();
    }

    @PostMapping(consumes = {"multipart/form-data"})
    public ResponseEntity<Map<String, Object>> uploadFile(
            @RequestParam("file") MultipartFile file
    ) {
        if (file.isEmpty()) {
            return ResponseEntity.badRequest()
                    .body(Map.of("message", "Vui lòng chọn một file để tải lên."));
        }

        if (file.getSize() > MAX_FILE_SIZE) {
            return ResponseEntity.status(HttpStatus.valueOf(413))
                    .body(Map.of("message", "Kích thước ảnh không được vượt quá 5MB."));
        }

        try {
            byte[] content = file.getBytes();
            DetectedImage image = detectImageType(content);
            if (image == null) {
                return ResponseEntity.badRequest()
                        .body(Map.of("message", "Chỉ chấp nhận các định dạng file ảnh hợp lệ (JPEG, PNG, GIF, WEBP)."));
            }

            Files.createDirectories(uploadRoot);

            String newFilename = UUID.randomUUID() + image.extension();
            Path destination = uploadRoot.resolve(newFilename).normalize();
            if (!destination.startsWith(uploadRoot)) {
                return ResponseEntity.badRequest()
                        .body(Map.of("message", "Tên file không hợp lệ."));
            }

            Files.write(destination, content);

            String fileDownloadUri = ServletUriComponentsBuilder.fromCurrentContextPath()
                    .path("/uploads/")
                    .path(newFilename)
                    .toUriString();

            return ResponseEntity.ok(Map.of(
                    "imageUrl", fileDownloadUri,
                    "format", image.mimeType(),
                    "createdAt", Instant.now().toString()
            ));

        } catch (IOException e) {
            log.error("Failed to store uploaded image", e);
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .body(Map.of("message", "Không thể lưu file trên máy chủ. Vui lòng thử lại sau."));
        }
    }

    private static DetectedImage detectImageType(byte[] data) {
        if (data.length >= 3
                && (data[0] & 0xFF) == 0xFF
                && (data[1] & 0xFF) == 0xD8
                && (data[2] & 0xFF) == 0xFF) {
            return new DetectedImage(".jpg", "image/jpeg");
        }
        if (data.length >= 8
                && (data[0] & 0xFF) == 0x89
                && data[1] == 0x50 && data[2] == 0x4E && data[3] == 0x47
                && data[4] == 0x0D && data[5] == 0x0A && data[6] == 0x1A && data[7] == 0x0A) {
            return new DetectedImage(".png", "image/png");
        }
        if (data.length >= 6
                && data[0] == 'G' && data[1] == 'I' && data[2] == 'F' && data[3] == '8'
                && (data[4] == '7' || data[4] == '9') && data[5] == 'a') {
            return new DetectedImage(".gif", "image/gif");
        }
        if (data.length >= 12
                && data[0] == 'R' && data[1] == 'I' && data[2] == 'F' && data[3] == 'F'
                && data[8] == 'W' && data[9] == 'E' && data[10] == 'B' && data[11] == 'P') {
            return new DetectedImage(".webp", "image/webp");
        }
        return null;
    }

    private record DetectedImage(String extension, String mimeType) {}
}
