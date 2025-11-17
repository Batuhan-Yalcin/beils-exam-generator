package com.batuhanyalcin.exam_generator.controller;

import com.batuhanyalcin.exam_generator.dto.AIResponse;
import com.batuhanyalcin.exam_generator.dto.QuestionRequest;
import com.batuhanyalcin.exam_generator.entity.UploadedFile;
import com.batuhanyalcin.exam_generator.model.StoredFile;
import com.batuhanyalcin.exam_generator.repository.UploadedFileRepository;
import com.batuhanyalcin.exam_generator.service.GeminiService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@RestController
@RequestMapping("/api/excel")
@RequiredArgsConstructor
@Slf4j
@CrossOrigin(origins = "http://localhost:3000")
public class ExcelController {

    private final GeminiService geminiService;
    private final UploadedFileRepository uploadedFileRepository;
    private final Map<String, StoredFile> uploadedFiles = new HashMap<>();

    @PostMapping("/upload")
    public ResponseEntity<Map<String, String>> uploadFile(@RequestParam("file") MultipartFile file) {
        try {
            if (file == null || file.isEmpty()) {
                return ResponseEntity.badRequest().body(Map.of("error", "Dosya boş veya geçersiz"));
            }

            String fileName = file.getOriginalFilename();
            if (fileName == null || fileName.trim().isEmpty()) {
                return ResponseEntity.badRequest().body(Map.of("error", "Dosya adı geçersiz"));
            }
            
            // Dosya içeriğini byte array olarak sakla (geçici dosya silinmesin diye)
            StoredFile storedFile = StoredFile.fromMultipartFile(file);
            uploadedFiles.put(fileName, storedFile);
            
            // Veritabanına kaydet (metadata) - hata olursa devam et
            try {
                UploadedFile uploadedFile = uploadedFileRepository.findByFileName(fileName)
                    .orElse(new UploadedFile());
                uploadedFile.setFileName(fileName);
                uploadedFile.setFileSize(file.getSize());
                uploadedFile.setContentType(file.getContentType() != null ? file.getContentType() : "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");
                uploadedFileRepository.save(uploadedFile);
                log.info("Dosya veritabanına kaydedildi: {}", fileName);
            } catch (Exception dbException) {
                log.warn("Dosya veritabanına kaydedilemedi (devam ediliyor): {}", dbException.getMessage());
                // Veritabanı hatası olsa bile dosya memory'de, devam edebiliriz
            }
            
            log.info("Dosya başarıyla yüklendi: {}", fileName);
            return ResponseEntity.ok(Map.of(
                "message", "Dosya başarıyla yüklendi",
                "fileName", fileName
            ));
        } catch (Exception e) {
            log.error("Dosya yükleme hatası", e);
            String errorMessage = e.getMessage();
            if (errorMessage == null || errorMessage.isEmpty()) {
                errorMessage = "Bilinmeyen bir hata oluştu";
            }
            return ResponseEntity.internalServerError().body(Map.of("error", "Dosya yükleme hatası: " + errorMessage));
        }
    }

    @PostMapping("/ask")
    public ResponseEntity<AIResponse> askQuestion(@RequestBody QuestionRequest request) {
        try {
            StoredFile storedFile = uploadedFiles.get(request.getFileName());
            if (storedFile == null) {
                AIResponse errorResponse = new AIResponse();
                errorResponse.setError("Dosya bulunamadı. Lütfen önce dosyayı yükleyin.");
                return ResponseEntity.badRequest().body(errorResponse);
            }

            String answer = geminiService.askQuestion(storedFile, request.getQuestion());
            
            AIResponse response = new AIResponse();
            response.setAnswer(answer);
            
            return ResponseEntity.ok(response);
        } catch (IOException e) {
            log.error("Soru sorma hatası", e);
            AIResponse errorResponse = new AIResponse();
            errorResponse.setError("Hata: " + e.getMessage());
            return ResponseEntity.internalServerError().body(errorResponse);
        }
    }

    @GetMapping("/files")
    public ResponseEntity<Map<String, Object>> getUploadedFiles() {
        Map<String, Object> response = new HashMap<>();
        
        // Memory'deki dosyalar
        response.put("files", uploadedFiles.keySet());
        
        // Veritabanındaki dosyalar
        List<Map<String, Object>> dbFiles = uploadedFileRepository.findAll().stream()
            .map(file -> {
                Map<String, Object> fileInfo = new HashMap<>();
                fileInfo.put("id", file.getId());
                fileInfo.put("fileName", file.getFileName());
                fileInfo.put("fileSize", file.getFileSize());
                fileInfo.put("contentType", file.getContentType());
                fileInfo.put("uploadedAt", file.getUploadedAt());
                return fileInfo;
            })
            .collect(Collectors.toList());
        response.put("dbFiles", dbFiles);
        
        return ResponseEntity.ok(response);
    }

    @GetMapping("/health")
    public ResponseEntity<Map<String, String>> health() {
        return ResponseEntity.ok(Map.of("status", "OK", "message", "Backend çalışıyor"));
    }
}

