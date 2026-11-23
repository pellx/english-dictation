const http = require('node:http');
const fs = require('node:fs');
const path = require('node:path');
const { EdgeTTS } = require('node-edge-tts');

const ROOT = __dirname;
const PORT = Number(process.env.PORT) || 8767;
const sentencePattern = /^[A-Za-z0-9 ,;:'-]+\.$/;
const VOICES = new Set([
  'en-US-AvaNeural', 'en-US-AndrewNeural', 'en-US-EmmaNeural', 'en-US-BrianNeural',
  'en-US-JennyNeural', 'en-US-GuyNeural', 'en-US-AriaNeural', 'en-US-ChristopherNeural',
  'en-US-EricNeural', 'en-US-MichelleNeural', 'en-US-RogerNeural', 'en-US-SteffanNeural'
]);

const server = http.createServer(async (req, res) => {
  const headers = { 'Cache-Control': 'no-store', 'X-Content-Type-Options': 'nosniff' };
  if (req.method === 'OPTIONS') {
    res.writeHead(204, { ...headers, 'Access-Control-Allow-Origin': '*', 'Access-Control-Allow-Methods': 'POST', 'Access-Control-Allow-Headers': 'Content-Type' });
    res.end();
    return;
  }
  if (req.method === 'GET' && req.url === '/') {
    res.writeHead(200, { ...headers, 'Content-Type': 'text/html; charset=utf-8' });
    res.end(fs.readFileSync(path.join(ROOT, 'index.html')));
    return;
  }
  if (req.method === 'POST' && req.url === '/api/tts') {
    let body = '';
    req.on('data', chunk => { body += chunk; if (body.length > 4096) req.destroy(); });
    req.on('end', async () => {
      try {
        const { text, voice = 'en-US-JennyNeural' } = JSON.parse(body);
        if (typeof text !== 'string' || text.length > 240 || !sentencePattern.test(text) || !VOICES.has(voice)) {
          res.writeHead(400, { ...headers, 'Access-Control-Allow-Origin': '*', 'Content-Type': 'application/json' });
          res.end(JSON.stringify({ error: 'Invalid sentence or voice' }));
          return;
        }
        let audio = null;
        for (let attempt = 0; attempt < 2 && !audio; attempt++) {
          const chunks = [];
          try {
            const tts = new EdgeTTS({ voice, lang: 'en-US', rate: '+0%', volume: '+0%', timeout: 15000 });
            for await (const chunk of tts.streamAudio(text)) {
              if (Buffer.isBuffer(chunk)) chunks.push(chunk);
            }
            // A partial stream is not a usable recording; retry it instead.
            if (chunks.length > 0) audio = Buffer.concat(chunks);
          } catch (error) {
            console.error(`TTS attempt ${attempt + 1} failed:`, error.message);
          }
        }
        if (!audio) throw new Error('No complete audio received');
        res.writeHead(200, { ...headers, 'Access-Control-Allow-Origin': '*', 'Content-Type': 'audio/mpeg', 'Content-Length': audio.length });
        res.end(audio);
      } catch (error) {
        console.error('TTS synthesis failed:', error.message);
        res.writeHead(500, { ...headers, 'Access-Control-Allow-Origin': '*', 'Content-Type': 'application/json' });
        res.end(JSON.stringify({ error: 'Edge TTS synthesis failed after retries' }));
      }
    });
    return;
  }
  res.writeHead(404, headers);
  res.end('Not found');
});
server.listen(PORT, '127.0.0.1', () => {
  console.log(`Listening at http://127.0.0.1:${PORT}`);
  console.log('Keep this window open while using English Dictation.');
});
