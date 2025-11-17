import React, { useState, useEffect } from 'react';
import './App.css';

const API_BASE_URL = 'http://localhost:8080/api/excel';

function App() {
  const [selectedFile, setSelectedFile] = useState(null);
  const [uploadedFileName, setUploadedFileName] = useState('');
  const [question, setQuestion] = useState('');
  const [answer, setAnswer] = useState('');
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState('');
  const [backendStatus, setBackendStatus] = useState('checking');

  // Backend bağlantısını kontrol et
  useEffect(() => {
    const checkBackend = async () => {
      try {
        const response = await fetch(`${API_BASE_URL}/health`);
        if (response.ok) {
          setBackendStatus('connected');
        } else {
          setBackendStatus('error');
        }
      } catch (err) {
        setBackendStatus('error');
      }
    };
    checkBackend();
  }, []);

  const handleFileChange = (e) => {
    const file = e.target.files[0];
    if (file) {
      setSelectedFile(file);
      setError('');
    }
  };

  const handleUpload = async () => {
    if (!selectedFile) {
      setError('Lütfen bir dosya seçin');
      return;
    }

    setLoading(true);
    setError('');

    const formData = new FormData();
    formData.append('file', selectedFile);

    try {
      const response = await fetch(`${API_BASE_URL}/upload`, {
        method: 'POST',
        body: formData,
      });

      const data = await response.json();

      if (response.ok) {
        setUploadedFileName(data.fileName);
        setError('');
        alert('Dosya başarıyla yüklendi!');
      } else {
        setError(data.error || 'Dosya yükleme hatası');
      }
    } catch (err) {
      if (err.message === 'Failed to fetch' || err.message.includes('fetch')) {
        setError('Backend\'e bağlanılamıyor. Lütfen backend\'in çalıştığından emin olun (http://localhost:8080)');
      } else {
        setError('Dosya yükleme sırasında bir hata oluştu: ' + err.message);
      }
    } finally {
      setLoading(false);
    }
  };

  const handleAskQuestion = async () => {
    if (!uploadedFileName) {
      setError('Önce bir dosya yükleyin');
      return;
    }

    if (!question.trim()) {
      setError('Lütfen bir soru girin');
      return;
    }

    setLoading(true);
    setError('');
    setAnswer('');

    try {
      const response = await fetch(`${API_BASE_URL}/ask`, {
        method: 'POST',
        headers: {
          'Content-Type': 'application/json',
        },
        body: JSON.stringify({
          question: question,
          fileName: uploadedFileName,
        }),
      });

      const data = await response.json();

      if (response.ok) {
        setAnswer(data.answer || 'Cevap alınamadı');
        setError('');
      } else {
        setError(data.error || 'Soru sorma hatası');
      }
    } catch (err) {
      setError('Soru sorma sırasında bir hata oluştu: ' + err.message);
    } finally {
      setLoading(false);
    }
  };

  return (
    <div className="App">
      <div className="container">
        <header className="header">
          <h1>📊 Excel Analiz Sistemi</h1>
          <p>AI ile Excel dosyalarınızı analiz edin</p>
          {backendStatus === 'checking' && (
            <p style={{marginTop: '10px', fontSize: '0.9rem'}}>🔄 Backend bağlantısı kontrol ediliyor...</p>
          )}
          {backendStatus === 'connected' && (
            <p style={{marginTop: '10px', fontSize: '0.9rem'}}>✅ Backend bağlantısı başarılı</p>
          )}
          {backendStatus === 'error' && (
            <p style={{marginTop: '10px', fontSize: '0.9rem', color: '#ffcccc'}}>
              ⚠️ Backend bağlantısı yok! Lütfen backend'i başlatın (http://localhost:8080)
            </p>
          )}
        </header>

        <div className="content">
          {/* Dosya Yükleme Bölümü */}
          <div className="section">
            <h2>1. Excel Dosyası Yükle</h2>
            <div className="upload-area">
              <input
                type="file"
                accept=".xlsx,.xls"
                onChange={handleFileChange}
                className="file-input"
                id="file-input"
              />
              <label htmlFor="file-input" className="file-label">
                {selectedFile ? selectedFile.name : 'Dosya Seç'}
              </label>
              <button
                onClick={handleUpload}
                disabled={!selectedFile || loading}
                className="btn btn-primary"
              >
                {loading ? 'Yükleniyor...' : 'Yükle'}
              </button>
            </div>
            {uploadedFileName && (
              <div className="success-message">
                ✓ Yüklenen dosya: <strong>{uploadedFileName}</strong>
              </div>
            )}
          </div>

          {/* Soru Sorma Bölümü */}
          <div className="section">
            <h2>2. Soru Sor</h2>
            <div className="question-area">
              <textarea
                value={question}
                onChange={(e) => setQuestion(e.target.value)}
                placeholder="Örnek: 9-A şubesinde Listening bölümünde A1.2 alan kaç öğrenci var?"
                className="question-input"
                rows="4"
              />
              <button
                onClick={handleAskQuestion}
                disabled={!uploadedFileName || loading}
                className="btn btn-primary btn-large"
              >
                {loading ? 'Analiz ediliyor...' : 'Soruyu Sor'}
              </button>
            </div>
          </div>

          {/* Cevap Bölümü */}
          {answer && (
            <div className="section">
              <h2>3. Cevap</h2>
              <div className="answer-box">
                <p>{answer}</p>
              </div>
            </div>
          )}

          {/* Hata Mesajı */}
          {error && (
            <div className="error-message">
              ⚠️ {error}
            </div>
          )}

          {/* Örnek Sorular */}
          <div className="section examples">
            <h3>💡 Örnek Sorular (Tıklayarak kullanabilirsiniz):</h3>
            <ul className="example-list">
              <li onClick={() => {
                setQuestion('9-A şubesinde Listening bölümünde A1.2 alan kaç öğrenci var?');
                setAnswer('');
              }}>
                <strong>9-A şubesinde Listening bölümünde A1.2 alan kaç öğrenci var?</strong>
              </li>
              <li onClick={() => {
                setQuestion('9-A şubesinde Listening bölümünde PRE-A1 alan kaç öğrenci var?');
                setAnswer('');
              }}>
                <strong>9-A şubesinde Listening bölümünde PRE-A1 alan kaç öğrenci var?</strong>
              </li>
              <li onClick={() => {
                setQuestion('9-B şubesinde Reading bölümünde Pre-A1 alan kaç öğrenci var?');
                setAnswer('');
              }}>
                <strong>9-B şubesinde Reading bölümünde Pre-A1 alan kaç öğrenci var?</strong>
              </li>
              <li onClick={() => {
                setQuestion('9-B şubesinde Listening bölümünde B1.2 alan kaç öğrenci var?');
                setAnswer('');
              }}>
                <strong>9-B şubesinde Listening bölümünde B1.2 alan kaç öğrenci var?</strong>
              </li>
              <li onClick={() => {
                setQuestion('10-A şubesinde Speaking bölümünde B1.2 alan kaç öğrenci var?');
                setAnswer('');
              }}>
                <strong>10-A şubesinde Speaking bölümünde B1.2 alan kaç öğrenci var?</strong>
              </li>
              <li onClick={() => {
                setQuestion('Writing bölümünde A1 seviyesinde olan toplam kaç öğrenci var?');
                setAnswer('');
              }}>
                <strong>Writing bölümünde A1 seviyesinde olan toplam kaç öğrenci var?</strong>
              </li>
            </ul>
            <p style={{marginTop: '15px', color: '#666', fontSize: '0.9rem'}}>
              💬 İstediğiniz şube, bölüm (Listening/Reading/Speaking/Writing) ve seviye (A1, A1.2, PRE-A1, B1, B1.2, B2, B2.1 vb.) kombinasyonuyla soru sorabilirsiniz.
            </p>
          </div>
        </div>
      </div>
    </div>
  );
}

export default App;
