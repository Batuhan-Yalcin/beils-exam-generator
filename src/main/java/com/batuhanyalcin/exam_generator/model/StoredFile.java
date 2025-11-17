package com.batuhanyalcin.exam_generator.model;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.springframework.web.multipart.MultipartFile;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class StoredFile {
    private String fileName;
    private byte[] content;
    private String contentType;
    private long size;

    public static StoredFile fromMultipartFile(MultipartFile file) throws IOException {
        StoredFile storedFile = new StoredFile();
        storedFile.setFileName(file.getOriginalFilename());
        storedFile.setContent(file.getBytes());
        storedFile.setContentType(file.getContentType());
        storedFile.setSize(file.getSize());
        return storedFile;
    }

    public InputStream getInputStream() {
        return new ByteArrayInputStream(content);
    }
}

