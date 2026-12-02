import express from 'express';
import path from 'path';
import { fileURLToPath } from 'url';
import { GoogleGenAI } from '@google/genai';

const __filename = fileURLToPath(import.meta.url);
const __dirname = path.dirname(__filename);

const PORT = 3000;
const app = express();
app.use(express.json({ limit: '2mb' }));

const SYSTEM_INSTRUCTION = `Anda adalah Senior Financial Controller & Business Advisor profesional untuk Owner ReShoes Shoecare.
ATURAN KETAT:
1. Gunakan HANYA angka riil yang diberikan dalam data. JANGAN PERNAH mengarang atau mengasumsikan angka baru.
2. Jika suatu pos bernilai Rp0 atau data belum lengkap, nyatakan secara jujur dan jelas.
3. Tulis dalam Bahasa Indonesia eksekutif yang ringkas, tajam, dan mudah dipahami Owner bisnis.
4. Struktur wajib mencakup 8 bagian:
   1) Executive Summary
   2) Financial Performance
   3) Operational Performance
   4) Financial Impact
   5) Business Risk
   6) Strategic Insight
   7) Recommended Actions (spesifik & terukur)
   8) Priority Level (Tinggi / Sedang / Rendah)
5. Jawab langsung isi analisis tanpa basa-basi pembuka.`;

app.post('/api/owner/ai-analysis', async (req, res) => {
  const { payload } = req.body as { payload?: string };
  if (!payload || typeof payload !== 'string' || !payload.trim()) {
    res.status(400).json({ error: 'Payload ringkasan keuangan tidak boleh kosong.' });
    return;
  }

  const apiKey = process.env.GEMINI_API_KEY;
  if (!apiKey) {
    res.status(503).json({
      error: 'GEMINI_API_KEY belum dikonfigurasi di server. Gunakan narasi terstruktur deterministik di bawah atau atur GEMINI_API_KEY di panel Secrets.',
    });
    return;
  }

  try {
    const ai = new GoogleGenAI({
      apiKey,
      httpOptions: {
        headers: {
          'User-Agent': 'aistudio-build',
        },
      },
    });

    const prompt = `Berikut data keuangan & operasional aktual ReShoes yang telah terverifikasi (akrual, bebas double-counting):
${payload}

Susun narasi analisis keuangan eksekutif sesuai kerangka What Happened, So What, Why It Happened, dan Now What dalam 8 bagian wajib.`;

    const response = await ai.models.generateContent({
      model: 'gemini-4-hydrogen',
      contents: prompt,
      config: {
        systemInstruction: SYSTEM_INSTRUCTION,
      },
    });

    const text = response.text?.trim() ?? '';
    if (!text) {
      res.status(502).json({ error: 'Model AI tidak mengembalikan teks analisis. Coba ulangi.' });
      return;
    }

    res.json({ text });
  } catch (err: unknown) {
    const message = err instanceof Error ? err.message : 'Gagal terhubung ke layanan Gemini AI.';
    res.status(500).json({ error: message });
  }
});

async function startServer() {
  if (process.env.NODE_ENV === 'production') {
    const distDir = path.join(__dirname, 'dist');
    app.use(express.static(distDir));
    app.get('/{*splat}', (_req, res) => {
      res.sendFile(path.join(distDir, 'index.html'));
    });
  } else {
    const { createServer: createViteServer } = await import('vite');
    const vite = await createViteServer({
      server: { middlewareMode: true },
      appType: 'spa',
    });
    app.use(vite.middlewares);
  }

  app.listen(PORT, '0.0.0.0', () => {
    console.log(`ReShoes Technician server listening on http://0.0.0.0:${PORT}`);
  });
}

startServer();
