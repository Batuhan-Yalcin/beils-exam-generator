package com.batuhanyalcin.exam_generator.service;

import com.batuhanyalcin.exam_generator.model.StoredFile;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import okhttp3.*;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import lombok.AllArgsConstructor;
import lombok.Getter;

@Service
@Slf4j
public class GeminiService {

    @Value("${gemini.api.key}")
    private String apiKey;

    private static final String GEMINI_API_URL = "https://generativelanguage.googleapis.com/v1beta/models/gemini-2.0-flash:generateContent";

    private final ObjectMapper objectMapper = new ObjectMapper();

    public String askQuestion(StoredFile file, String question) throws IOException {
        // Excel dosyasını oku ve kolon indekslerini bul
        ExcelData excelData = convertExcelToTextWithIndices(file);
        
        // İlk birkaç satırı logla (debug için)
        String[] lines = excelData.getTextData().split("\n");
        int previewLines = Math.min(15, lines.length);
        log.info("=== Excel verisi önizleme (ilk {} satır / toplam {} satır) ===", previewLines, lines.length);
        for (int i = 0; i < previewLines; i++) {
            log.info("  {}", lines[i]);
        }
        log.info("=== Excel önizleme sonu (Toplam {} satır var, TÜMÜ AI'ya gönderilecek) ===", lines.length);
        
        // Backend'de sayımı yap
        int backendCount = countInBackend(file, excelData, question);
        log.info("Backend sayım sonucu: {}", backendCount);
        
        // Eğer backend sayımı başarılıysa, direkt döndür
        if (backendCount >= 0) {
            return String.valueOf(backendCount);
        }
        
        // Backend sayımı başarısızsa AI'ya gönder
        String prompt = buildPrompt(excelData, question);
        log.info("Prompt uzunluğu: {} karakter", prompt.length());
        return callGeminiAPI(prompt);
    }

    private int countInBackend(StoredFile file, ExcelData excelData, String question) {
        try {
            // Sorudan bilgileri çıkar
            String questionUpper = question.toUpperCase();
            
            // Sınıf ve şube bilgisini çıkar (4A, 4 A, 4-A, vb.)
            int grade = -1;
            String classVal = null;
            
            // Sınıf ve şube bilgisini çıkar (4A, 4 A, 4-A, 4-A şubesi, vb.)
            // Daha esnek pattern: sayı + tire/boşluk + harf
            java.util.regex.Pattern gradeClassPattern = java.util.regex.Pattern.compile("(\\d+)\\s*[-]?\\s*([A-ZÇĞİÖŞÜ])", java.util.regex.Pattern.CASE_INSENSITIVE);
            java.util.regex.Matcher matcher = gradeClassPattern.matcher(question);
            if (matcher.find()) {
                grade = Integer.parseInt(matcher.group(1));
                classVal = matcher.group(2).toUpperCase();
                log.debug("Grade ve class çıkarıldı: grade={}, class={}", grade, classVal);
            } else {
                log.warn("Grade ve class çıkarılamadı, soru: {}", question);
            }
            
            // Hangi CEFR LEVEL kolonunu kullanacağımızı belirle
            int cefrIndex = -1;
            String targetLevel = null;
            
            if (questionUpper.contains("LISTENING")) {
                cefrIndex = excelData.getListeningCefrIndex();
                log.debug("LISTENING kolonu seçildi, indeks: {}", cefrIndex);
            } else if (questionUpper.contains("SPEAKING")) {
                cefrIndex = excelData.getSpeakingCefrIndex();
                log.debug("SPEAKING kolonu seçildi, indeks: {}", cefrIndex);
            } else if (questionUpper.contains("READING")) {
                cefrIndex = excelData.getReadingCefrIndex();
                log.debug("READING kolonu seçildi, indeks: {}", cefrIndex);
            } else if (questionUpper.contains("WRITING")) {
                cefrIndex = excelData.getWritingCefrIndex();
                log.debug("WRITING kolonu seçildi, indeks: {}", cefrIndex);
            } else if (questionUpper.contains("GENERAL")) {
                cefrIndex = excelData.getGeneralCefrIndex();
                log.debug("GENERAL kolonu seçildi, indeks: {}", cefrIndex);
            }
            
            // Seviye bilgisini çıkar (Pre-A1, PRE-A1, vb.) - daha esnek pattern
            java.util.regex.Pattern levelPattern = java.util.regex.Pattern.compile("(PRE[-\\s]?A1|A1[.\\s,-]?[123]|A2[.\\s,-]?[12]|B1[.\\s,-]?[12]?)", java.util.regex.Pattern.CASE_INSENSITIVE);
            java.util.regex.Matcher levelMatcher = levelPattern.matcher(questionUpper);
            if (levelMatcher.find()) {
                String rawLevel = levelMatcher.group(1);
                targetLevel = normalizeCefrLevel(rawLevel);
                log.debug("Seviye çıkarıldı: raw={}, normalized={}", rawLevel, targetLevel);
            } else {
                log.warn("Seviye çıkarılamadı, soru: {}", question);
            }
            
            if (grade < 0 || classVal == null || cefrIndex < 0 || targetLevel == null) {
                log.warn("Backend sayımı için gerekli bilgiler çıkarılamadı: grade={}, class={}, cefrIndex={}, targetLevel={}", 
                         grade, classVal, cefrIndex, targetLevel);
                return -1; // Backend sayımı başarısız, AI'ya gönder
            }
            
            log.info("Backend sayımı başlatılıyor: grade={}, class={}, cefrIndex={}, targetLevel={}", grade, classVal, cefrIndex, targetLevel);
            
            // Excel dosyasından direkt okuyarak sayım yap
            int count = 0;
            try (Workbook workbook = new XSSFWorkbook(file.getInputStream())) {
                Sheet sheet = workbook.getSheetAt(0);
                int lastRowNum = sheet.getLastRowNum();
                
                log.info("Excel'den direkt okuma başlatılıyor, {} satır kontrol edilecek", lastRowNum + 1);
                
                for (int rowIndex = 1; rowIndex <= lastRowNum; rowIndex++) {
                    Row row = sheet.getRow(rowIndex);
                    if (row == null) continue;
                    
                    try {
                        // GRADE kontrolü
                        String rowGrade = "";
                        if (excelData.getGradeIndex() >= 0) {
                            Cell gradeCell = row.getCell(excelData.getGradeIndex());
                            if (gradeCell != null) {
                                rowGrade = getCellValueAsString(gradeCell).trim();
                            }
                        }
                        
                        // CLASS kontrolü
                        String rowClass = "";
                        if (excelData.getClassIndex() >= 0) {
                            Cell classCell = row.getCell(excelData.getClassIndex());
                            if (classCell != null) {
                                rowClass = getCellValueAsString(classCell).trim().toUpperCase();
                            }
                        }
                        
                        // CEFR LEVEL kontrolü
                        String rowCefr = "";
                        if (cefrIndex >= 0) {
                            Cell cefrCell = row.getCell(cefrIndex);
                            if (cefrCell != null) {
                                rowCefr = getCellValueAsString(cefrCell).trim();
                            }
                        }
                        
                        // Eşleşme kontrolü
                        if (rowGrade.isEmpty() || rowClass.isEmpty()) {
                            continue;
                        }
                        
                        int rowGradeInt = Integer.parseInt(rowGrade);
                        String normalizedRowCefr = normalizeCefrLevel(rowCefr);
                        
                        boolean gradeMatch = rowGradeInt == grade;
                        boolean classMatch = rowClass.equals(classVal);
                        boolean cefrMatch = normalizedRowCefr.equals(targetLevel);
                        
                        // İlk 15 satırı detaylı logla
                        if (rowIndex <= 15) {
                            log.info("ROW {}: GRADE={}({}={}), CLASS={}({}={}), CEFR={}->{}({}={}), target={}", 
                                     rowIndex + 1, rowGrade, rowGradeInt, gradeMatch, rowClass, classMatch, 
                                     rowCefr, normalizedRowCefr, cefrMatch, targetLevel);
                        }
                        
                        if (gradeMatch && classMatch && cefrMatch) {
                            count++;
                            log.info("✓ EŞLEŞME: ROW {}, GRADE={}, CLASS={}, CEFR={}", 
                                     rowIndex + 1, rowGrade, rowClass, normalizedRowCefr);
                        }
                    } catch (NumberFormatException e) {
                        log.debug("ROW {} GRADE parse edilemedi: {}", rowIndex + 1, e.getMessage());
                    } catch (Exception e) {
                        log.warn("ROW {} kontrol hatası: {}", rowIndex + 1, e.getMessage());
                    }
                }
            } catch (IOException e) {
                log.error("Excel dosyası okunamadı", e);
                return -1;
            }
            
            log.info("Backend sayımı tamamlandı: {} eşleşme bulundu", count);
            return count;
        } catch (Exception e) {
            log.error("Backend sayımı hatası", e);
            return -1; // Hata durumunda AI'ya gönder
        }
    }
    
    private String normalizeCefrLevel(String level) {
        if (level == null || level.isEmpty()) {
            return "";
        }
        String normalized = level.trim().toUpperCase();
        
        // Pre-A1, PRE-A1, pre-a1, Pre A1, PRE A1, PREA1 → PRE-A1
        if (normalized.startsWith("PRE")) {
            return "PRE-A1";
        }
        
        // A1.2, A1,2, A1-2, A1 2 → A1.2 formatına çevir
        normalized = normalized.replaceAll("[,]", ".").replaceAll("\\s+", "");
        // Tire varsa noktaya çevir (A1-2 → A1.2)
        normalized = normalized.replaceAll("-", ".");
        return normalized;
    }

    @Getter
    @AllArgsConstructor
    private static class ExcelData {
        private String textData;
        private int generalCefrIndex;
        private int listeningCefrIndex;
        private int readingCefrIndex;
        private int speakingCefrIndex;
        private int writingCefrIndex;
        private int gradeIndex;
        private int classIndex;
    }

    private ExcelData convertExcelToTextWithIndices(StoredFile file) throws IOException {
        StringBuilder textData = new StringBuilder();
        int generalCefrIndex = -1;
        int listeningCefrIndex = -1;
        int readingCefrIndex = -1;
        int speakingCefrIndex = -1;
        int writingCefrIndex = -1;
        int gradeIndex = -1;
        int classIndex = -1;
        
        try (Workbook workbook = new XSSFWorkbook(file.getInputStream())) {
            for (int sheetIndex = 0; sheetIndex < workbook.getNumberOfSheets(); sheetIndex++) {
                Sheet sheet = workbook.getSheetAt(sheetIndex);
                textData.append("=== Sheet: ").append(sheet.getSheetName()).append(" ===\n\n");
                
                // Tüm satırları oku - getLastRowNum() kullan ve limit kaldır
                int lastRowNum = sheet.getLastRowNum();
                int maxRows = lastRowNum + 1; // +1 çünkü getLastRowNum() 0-based index döner
                log.info("Excel sheet '{}' toplam {} satır bulundu (lastRowNum: {})", sheet.getSheetName(), maxRows, lastRowNum);
                
                // Alternatif olarak getPhysicalNumberOfRows() da dene
                int physicalRows = sheet.getPhysicalNumberOfRows();
                if (physicalRows > maxRows) {
                    maxRows = physicalRows;
                    log.info("PhysicalNumberOfRows daha büyük: {}, maxRows güncellendi", physicalRows);
                }
                
                // Header satırını bul - ilk birkaç satırı kontrol et (bazen header 0. satırda olmayabilir)
                Row headerRow = sheet.getRow(0);
                if (headerRow == null) {
                    // İlk satır boşsa, bir sonraki satırı dene
                    for (int i = 1; i < Math.min(5, maxRows); i++) {
                        Row row = sheet.getRow(i);
                        if (row != null) {
                            headerRow = row;
                            break;
                        }
                    }
                }
                
                if (headerRow != null) {
                    List<String> headers = new ArrayList<>();
                    for (int cellIndex = 0; cellIndex < headerRow.getLastCellNum(); cellIndex++) {
                        Cell cell = headerRow.getCell(cellIndex);
                        String headerValue = getCellValueAsString(cell);
                        headers.add(headerValue);
                        
                        // Kolon indekslerini bul (case-insensitive)
                        String headerUpper = headerValue.toUpperCase().trim();
                        if (headerUpper.contains("GENERAL") && headerUpper.contains("CEFR") && headerUpper.contains("LEVEL")) {
                            generalCefrIndex = cellIndex;
                        } else if (headerUpper.contains("LISTENING") && headerUpper.contains("CEFR") && headerUpper.contains("LEVEL")) {
                            listeningCefrIndex = cellIndex;
                        } else if (headerUpper.contains("READING") && headerUpper.contains("CEFR") && headerUpper.contains("LEVEL")) {
                            readingCefrIndex = cellIndex;
                        } else if (headerUpper.contains("SPEAKING") && headerUpper.contains("CEFR") && headerUpper.contains("LEVEL")) {
                            speakingCefrIndex = cellIndex;
                        } else if (headerUpper.contains("WRITING") && headerUpper.contains("CEFR") && headerUpper.contains("LEVEL")) {
                            writingCefrIndex = cellIndex;
                        } else if (headerUpper.equals("GRADE") || headerUpper.contains("GRADE")) {
                            gradeIndex = cellIndex;
                        } else if (headerUpper.equals("CLASS") || headerUpper.contains("CLASS")) {
                            classIndex = cellIndex;
                        }
                    }
                    textData.append("HEADERS: ").append(String.join(" | ", headers)).append("\n\n");
                    
                    // Header'dan sonraki satırları oku
                    int dataStartRow = 1;
                    if (headerRow == sheet.getRow(0)) {
                        dataStartRow = 1;
                    } else {
                        // Header farklı bir satırdaysa, ondan sonraki satırdan başla
                        for (int i = 0; i < maxRows; i++) {
                            if (sheet.getRow(i) == headerRow) {
                                dataStartRow = i + 1;
                                break;
                            }
                        }
                    }
                    
                    // Veri satırlarını oku
                    for (int rowIndex = dataStartRow; rowIndex < maxRows; rowIndex++) {
                        Row row = sheet.getRow(rowIndex);
                        if (row == null) continue;
                        
                        // Boş satırları atla
                        boolean isEmpty = true;
                        List<String> rowData = new ArrayList<>();
                        for (int cellIndex = 0; cellIndex < row.getLastCellNum(); cellIndex++) {
                            Cell cell = row.getCell(cellIndex);
                            String cellValue = getCellValueAsString(cell);
                            if (!cellValue.trim().isEmpty()) {
                                isEmpty = false;
                            }
                            rowData.add(cellValue);
                        }
                        
                        if (!isEmpty) {
                            textData.append("ROW ").append(rowIndex + 1).append(": ").append(String.join(" | ", rowData)).append("\n");
                        }
                    }
                } else {
                    // Header bulunamadı, tüm satırları oku
                for (int rowIndex = 0; rowIndex < maxRows; rowIndex++) {
                    Row row = sheet.getRow(rowIndex);
                    if (row == null) continue;
                    
                        boolean isEmpty = true;
                    List<String> rowData = new ArrayList<>();
                    for (int cellIndex = 0; cellIndex < row.getLastCellNum(); cellIndex++) {
                        Cell cell = row.getCell(cellIndex);
                        String cellValue = getCellValueAsString(cell);
                            if (!cellValue.trim().isEmpty()) {
                                isEmpty = false;
                            }
                        rowData.add(cellValue);
                        }
                        
                        if (!isEmpty) {
                            textData.append("ROW ").append(rowIndex + 1).append(": ").append(String.join(" | ", rowData)).append("\n");
                        }
                    }
                }
                textData.append("\n");
            }
        }
        
        log.info("Kolon indeksleri - GENERAL: {}, LISTENING: {}, READING: {}, SPEAKING: {}, WRITING: {}, GRADE: {}, CLASS: {}", 
                 generalCefrIndex, listeningCefrIndex, readingCefrIndex, speakingCefrIndex, writingCefrIndex, gradeIndex, classIndex);
        
        return new ExcelData(textData.toString(), generalCefrIndex, listeningCefrIndex, readingCefrIndex, 
                            speakingCefrIndex, writingCefrIndex, gradeIndex, classIndex);
    }

    private String getCellValueAsString(Cell cell) {
        if (cell == null) return "";
        
        switch (cell.getCellType()) {
            case STRING:
                return cell.getStringCellValue();
            case NUMERIC:
                if (DateUtil.isCellDateFormatted(cell)) {
                    return cell.getDateCellValue().toString();
                } else {
                    return String.valueOf((long) cell.getNumericCellValue());
                }
            case BOOLEAN:
                return String.valueOf(cell.getBooleanCellValue());
            case FORMULA:
                return cell.getCellFormula();
            default:
                return "";
        }
    }

    private String buildPrompt(ExcelData excelData, String question) {
        StringBuilder prompt = new StringBuilder();
        
        // Veriyi daha yapılandırılmış formatta hazırla - sadece ilgili kolonları göster
        String structuredData = buildStructuredData(excelData);
        
        // Satır sayısını say (header ve separator hariç)
        String[] dataLines = structuredData.split("\n");
        int rowCount = 0;
        for (String line : dataLines) {
            if (line.trim().startsWith("SATIR") || line.trim().startsWith("------")) {
                continue; // Header ve separator satırlarını atla
            }
            if (!line.trim().isEmpty() && line.contains("|")) {
                rowCount++;
            }
        }
        log.info("Yapılandırılmış veri hazırlandı, toplam {} veri satırı", rowCount);
        log.debug("Yapılandırılmış veri (ilk 500 karakter):\n{}", structuredData.length() > 500 ? structuredData.substring(0, 500) + "..." : structuredData);
        
        prompt.append("Sen bir Excel dosyası analiz uzmanısın. Aşağıda öğrenci sınav sonuçları verileri var.\n\n");
        
        prompt.append("YAPILANDIRILMIŞ VERİLER (TOPLAM ").append(rowCount).append(" SATIR VAR - HEPSİNİ KONTROL ET!):\n").append(structuredData).append("\n\n");
        prompt.append("Soru: ").append(question).append("\n\n");
        prompt.append("KRİTİK TALİMATLAR:\n");
        prompt.append("1. Sorudan bilgileri çıkar:\n");
        prompt.append("   - '4A', '4 A', '4-A', '4-A şubesi' → GRADE=4, CLASS=A\n");
        prompt.append("   - 'LISTENING CEFR LEVEL' veya 'Listening' veya 'LISTENING' → LISTENING kolonunu kullan\n");
        prompt.append("   - 'SPEAKING CEFR LEVEL' veya 'Speaking' veya 'SPEAKING' → SPEAKING kolonunu kullan\n");
        prompt.append("   - 'READING CEFR LEVEL' veya 'Reading' veya 'READING' → READING kolonunu kullan\n");
        prompt.append("   - 'WRITING CEFR LEVEL' veya 'Writing' veya 'WRITING' → WRITING kolonunu kullan\n");
        prompt.append("   - 'GENERAL CEFR LEVEL' veya 'General' veya 'GENERAL' → GENERAL kolonunu kullan\n");
        prompt.append("   - Seviye: 'Pre-A1', 'PRE-A1', 'pre-a1', 'Pre A1', 'PRE A1' → HEPSİ AYNI (Pre-A1)\n");
        prompt.append("   - Seviye: 'A1.2', 'A1,2', 'A1-2', 'a1.2', 'A1 2' → HEPSİ AYNI (A1.2)\n\n");
        prompt.append("2. YUKARIDAKİ TABLODA TÜM ").append(rowCount).append(" SATIRI TEK TEK KONTROL ET:\n");
        prompt.append("   - İlk satırdan başla, son satıra kadar DEVAM ET!\n");
        prompt.append("   - Her satır için ADIM ADIM kontrol et:\n");
        prompt.append("     ADIM 1: GRADE kolonundaki değeri oku (örnek: '4')\n");
        prompt.append("     ADIM 2: CLASS kolonundaki değeri oku (örnek: 'A')\n");
        prompt.append("     ADIM 3: İlgili CEFR LEVEL kolonundaki değeri oku (örnek: 'Pre-A1')\n");
        prompt.append("     ADIM 4: Karşılaştır:\n");
        prompt.append("       - GRADE='4' VE soru '4A' diyorsa → EŞLEŞİYOR\n");
        prompt.append("       - CLASS='A' VE soru '4A' diyorsa → EŞLEŞİYOR (büyük/küçük harf duyarsız, 'A'='a')\n");
        prompt.append("       - CEFR LEVEL='Pre-A1' VE soru 'Pre-A1' diyorsa → EŞLEŞİYOR\n");
        prompt.append("       - CEFR LEVEL='PRE-A1' VE soru 'Pre-A1' diyorsa → EŞLEŞİYOR (aynı şey)\n");
        prompt.append("       - CEFR LEVEL='pre-a1' VE soru 'Pre-A1' diyorsa → EŞLEŞİYOR (aynı şey)\n");
        prompt.append("       - CEFR LEVEL='Pre A1' VE soru 'Pre-A1' diyorsa → EŞLEŞİYOR (aynı şey)\n");
        prompt.append("     ADIM 5: Eğer GRADE EŞLEŞİYOR VE CLASS EŞLEŞİYOR VE CEFR LEVEL EŞLEŞİYORSA → BU SATIRI SAY\n");
        prompt.append("   - TÜM ").append(rowCount).append(" SATIRI KONTROL ETTİKTEN SONRA sayımı yap!\n\n");
        prompt.append("3. ÖNEMLİ UYARILAR:\n");
        prompt.append("   - Sadece ilk birkaç satırı değil, TABLONUN TAMAMINI (").append(rowCount).append(" satır) kontrol et!\n");
        prompt.append("   - Her satırı TEK TEK kontrol et, hiçbirini atlama!\n");
        prompt.append("   - Pre-A1, PRE-A1, pre-a1, Pre A1, PRE A1 → HEPSİ AYNI, HEPSİNİ KABUL ET!\n");
        prompt.append("   - Büyük/küçük harf farkını YOK SAY!\n");
        prompt.append("   - Tire/boşluk farkını YOK SAY!\n\n");
        prompt.append("4. TÜM eşleşen satırları say ve SADECE SAYIYI VER (örnek: '10' veya '0')\n");
        prompt.append("BAŞKA HİÇBİBİR AÇIKLAMA YAPMA, SADECE SAYI VER!");
        
        return prompt.toString();
    }
    
    private String buildStructuredData(ExcelData excelData) {
        StringBuilder structured = new StringBuilder();
        int dataRowCount = 0;
        
        // HEADERS satırını parse et
        String[] lines = excelData.getTextData().split("\n");
        
        // Tablo başlığı
        structured.append("SATIR | GRADE | CLASS");
        if (excelData.getGeneralCefrIndex() >= 0) structured.append(" | GENERAL");
        if (excelData.getListeningCefrIndex() >= 0) structured.append(" | LISTENING");
        if (excelData.getReadingCefrIndex() >= 0) structured.append(" | READING");
        if (excelData.getSpeakingCefrIndex() >= 0) structured.append(" | SPEAKING");
        if (excelData.getWritingCefrIndex() >= 0) structured.append(" | WRITING");
        structured.append("\n");
        structured.append("------|-------|-------");
        if (excelData.getGeneralCefrIndex() >= 0) structured.append("|--------");
        if (excelData.getListeningCefrIndex() >= 0) structured.append("|----------");
        if (excelData.getReadingCefrIndex() >= 0) structured.append("|---------");
        if (excelData.getSpeakingCefrIndex() >= 0) structured.append("|---------");
        if (excelData.getWritingCefrIndex() >= 0) structured.append("|--------");
        structured.append("\n");
        
        // ROW satırlarını parse et
        for (String line : lines) {
            if (line.startsWith("ROW ")) {
                String rowNum = line.substring(4, line.indexOf(':'));
                String rowData = line.substring(line.indexOf(':') + 1).trim();
                String[] values = rowData.split("\\|");
                
                // İlgili kolonları bul
                String grade = "";
                String classVal = "";
                String general = "";
                String listening = "";
                String reading = "";
                String speaking = "";
                String writing = "";
                
                if (excelData.getGradeIndex() >= 0 && excelData.getGradeIndex() < values.length) {
                    grade = values[excelData.getGradeIndex()].trim();
                }
                if (excelData.getClassIndex() >= 0 && excelData.getClassIndex() < values.length) {
                    classVal = values[excelData.getClassIndex()].trim();
                }
                if (excelData.getGeneralCefrIndex() >= 0 && excelData.getGeneralCefrIndex() < values.length) {
                    general = values[excelData.getGeneralCefrIndex()].trim();
                }
                if (excelData.getListeningCefrIndex() >= 0 && excelData.getListeningCefrIndex() < values.length) {
                    listening = values[excelData.getListeningCefrIndex()].trim();
                }
                if (excelData.getReadingCefrIndex() >= 0 && excelData.getReadingCefrIndex() < values.length) {
                    reading = values[excelData.getReadingCefrIndex()].trim();
                }
                if (excelData.getSpeakingCefrIndex() >= 0 && excelData.getSpeakingCefrIndex() < values.length) {
                    speaking = values[excelData.getSpeakingCefrIndex()].trim();
                }
                if (excelData.getWritingCefrIndex() >= 0 && excelData.getWritingCefrIndex() < values.length) {
                    writing = values[excelData.getWritingCefrIndex()].trim();
                }
                
                // Boş satırları atla (GRADE ve CLASS boşsa)
                if (grade.isEmpty() && classVal.isEmpty()) {
                    continue;
                }
                
                // Tablo satırı oluştur
                structured.append(rowNum).append(" | ").append(grade.isEmpty() ? "" : grade)
                         .append(" | ").append(classVal.isEmpty() ? "" : classVal);
                if (excelData.getGeneralCefrIndex() >= 0) structured.append(" | ").append(general.isEmpty() ? "" : general);
                if (excelData.getListeningCefrIndex() >= 0) structured.append(" | ").append(listening.isEmpty() ? "" : listening);
                if (excelData.getReadingCefrIndex() >= 0) structured.append(" | ").append(reading.isEmpty() ? "" : reading);
                if (excelData.getSpeakingCefrIndex() >= 0) structured.append(" | ").append(speaking.isEmpty() ? "" : speaking);
                if (excelData.getWritingCefrIndex() >= 0) structured.append(" | ").append(writing.isEmpty() ? "" : writing);
                structured.append("\n");
                dataRowCount++;
            }
        }
        
        log.info("Yapılandırılmış veri oluşturuldu, {} veri satırı eklendi", dataRowCount);
        return structured.toString();
    }

    private String callGeminiAPI(String prompt) throws IOException {
        OkHttpClient client = new OkHttpClient();
        
        // JSON oluştur
        Map<String, Object> requestMap = new HashMap<>();
        Map<String, Object> content = new HashMap<>();
        Map<String, Object> part = new HashMap<>();
        part.put("text", prompt);
        content.put("parts", List.of(part));
        requestMap.put("contents", List.of(content));
        
        String requestBody = objectMapper.writeValueAsString(requestMap);
        
        RequestBody body = RequestBody.create(
            requestBody,
            MediaType.parse("application/json")
        );
        
        Request request = new Request.Builder()
            .url(GEMINI_API_URL + "?key=" + apiKey)
            .post(body)
            .addHeader("Content-Type", "application/json")
            .build();
        
        try (Response response = client.newCall(request).execute()) {
            if (!response.isSuccessful()) {
                String errorBody = response.body() != null ? response.body().string() : "Unknown error";
                log.error("Gemini API error: {}", errorBody);
                throw new IOException("Gemini API error: " + response.code() + " - " + errorBody);
            }
            
            String responseBody = response.body().string();
            JsonNode jsonNode = objectMapper.readTree(responseBody);
            
            // Gemini API yanıtını parse et
            if (jsonNode.has("candidates") && jsonNode.get("candidates").isArray() && 
                jsonNode.get("candidates").size() > 0) {
                JsonNode candidate = jsonNode.get("candidates").get(0);
                if (candidate.has("content") && candidate.get("content").has("parts")) {
                    JsonNode parts = candidate.get("content").get("parts");
                    if (parts.isArray() && parts.size() > 0) {
                        return parts.get(0).get("text").asText();
                    }
                }
            }
            
            return "Cevap alınamadı";
        }
    }
}

