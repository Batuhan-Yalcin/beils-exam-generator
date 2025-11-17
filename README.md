# Excel Analiz Sistemi - AI Destekli

Bu proje, Excel dosyalarını yapay zeka (Google Gemini) kullanarak analiz etmenizi sağlar. Özellikle öğrenci sınav sonuçlarını analiz etmek için tasarlanmıştır.

## Özellikler

- 📊 Excel dosyası yükleme (.xlsx, .xls)
- 🤖 Google Gemini AI ile doğal dilde soru sorma
- 📈 Şube, sınıf ve seviye bazlı öğrenci sayısı analizi
- 🎨 Modern ve kullanıcı dostu arayüz

## Teknolojiler

### Backend
- Spring Boot 3.5.7
- Apache POI (Excel işleme)
- Google Gemini API
- OkHttp (HTTP client)

### Frontend
- React
- Modern CSS

## Kurulum

### 1. Backend Kurulumu

```bash
cd exam-generator
```

`application.properties` dosyasında Gemini API anahtarınızı ayarlayın:

```properties
gemini.api.key=YOUR_GEMINI_API_KEY
```

Veya environment variable olarak:

```bash
export GEMINI_API_KEY=your-api-key-here
```

Backend'i çalıştırın:

```bash
./mvnw spring-boot:run
```

Backend `http://localhost:8080` adresinde çalışacaktır.

### 2. Frontend Kurulumu

```bash
cd frontend
npm install
npm start
```

Frontend `http://localhost:3000` adresinde çalışacaktır.

## Gemini API Anahtarı Nasıl Alınır?

1. [Google AI Studio](https://makersuite.google.com/app/apikey) adresine gidin
2. Google hesabınızla giriş yapın
3. "Create API Key" butonuna tıklayın
4. Oluşturulan API anahtarını kopyalayın
5. `application.properties` dosyasına ekleyin veya environment variable olarak ayarlayın

## Kullanım

1. **Dosya Yükleme**: Ana sayfada "Dosya Seç" butonuna tıklayın ve Excel dosyanızı seçin
2. **Yükle**: Seçtiğiniz dosyayı yüklemek için "Yükle" butonuna tıklayın
3. **Soru Sor**: Doğal dilde sorunuzu yazın (örnek: "9-A şubesinde Listening bölümünde A1.2 alan kaç öğrenci var?")
4. **Cevap Al**: AI analiz edip cevabınızı verecektir

## Örnek Sorular

- "9-A şubesinde Listening bölümünde A1.2 alan kaç öğrenci var?"
- "9-B şubesinde Reading bölümünde Pre-A1 alan kaç öğrenci var?"
- "10-A şubesinde Speaking bölümünde B1.2 alan kaç öğrenci var?"
- "Writing bölümünde A1 seviyesinde olan toplam kaç öğrenci var?"

## API Endpoints

### POST `/api/excel/upload`
Excel dosyası yükleme

**Request:**
- `file`: MultipartFile (Excel dosyası)

**Response:**
```json
{
  "message": "Dosya başarıyla yüklendi",
  "fileName": "TAD AKHISAR.xlsx"
}
```

### POST `/api/excel/ask`
AI'ya soru sorma

**Request:**
```json
{
  "question": "9-A şubesinde Listening bölümünde A1.2 alan kaç öğrenci var?",
  "fileName": "TAD AKHISAR.xlsx"
}
```

**Response:**
```json
{
  "answer": "5 öğrenci"
}
```

### GET `/api/excel/files`
Yüklenen dosyaları listeleme

**Response:**
```json
{
  "files": ["TAD AKHISAR.xlsx"]
}
```

## Notlar

- Excel dosyaları geçici olarak bellekte tutulur (uygulama yeniden başlatıldığında silinir)
- Büyük dosyalar için ilk 100 satır analiz edilir
- Gemini API kullanım limitlerine dikkat edin

## Lisans

Bu proje eğitim amaçlıdır.

