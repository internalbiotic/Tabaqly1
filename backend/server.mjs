import http from 'node:http';
import fs from 'node:fs';
import path from 'node:path';
import { resolveMenuItemNutrition } from './nutritionEngine.mjs';

const PORT = Number(process.env.PORT || 8080);
const MAX_BODY_BYTES = 64 * 1024;

function loadVerifiedCatalog() {
  const catalogPath = path.resolve(process.cwd(), 'verified_egypt_nutrition.json');
  try {
    if (!fs.existsSync(catalogPath)) return [];
    const parsed = JSON.parse(fs.readFileSync(catalogPath, 'utf8'));
    return Array.isArray(parsed) ? parsed : [];
  } catch {
    return [];
  }
}

const verifiedCatalog = loadVerifiedCatalog();

function sendJson(res, statusCode, payload) {
  const body = JSON.stringify(payload);
  res.writeHead(statusCode, {
    'Content-Type': 'application/json; charset=utf-8',
    'Cache-Control': 'no-store'
  });
  res.end(body);
}

function readJsonBody(req) {
  return new Promise((resolve, reject) => {
    let size = 0;
    const chunks = [];
    req.on('data', (chunk) => {
      size += chunk.length;
      if (size > MAX_BODY_BYTES) {
        reject(new Error('PAYLOAD_TOO_LARGE'));
        req.destroy();
        return;
      }
      chunks.push(chunk);
    });
    req.on('end', () => {
      try {
        const text = Buffer.concat(chunks).toString('utf8');
        resolve(text ? JSON.parse(text) : {});
      } catch {
        reject(new Error('INVALID_JSON'));
      }
    });
    req.on('error', reject);
  });
}

const server = http.createServer(async (req, res) => {
  const url = new URL(req.url || '/', `http://${req.headers.host || 'localhost'}`);

  if (req.method === 'GET' && url.pathname === '/health') {
    sendJson(res, 200, {
      ok: true,
      service: 'tabaqly-nutrition-backend',
      geminiConfigured: Boolean((process.env.GEMINI_API_KEY || '').trim()),
      usdaConfigured: Boolean((process.env.USDA_FDC_API_KEY || '').trim()),
      fatSecretEgyptEnabled:
        Boolean((process.env.FATSECRET_CLIENT_ID || '').trim()) &&
        Boolean((process.env.FATSECRET_CLIENT_SECRET || '').trim()) &&
        String(process.env.FATSECRET_EGYPT_ENABLED || 'false').toLowerCase() === 'true'
    });
    return;
  }

  if (req.method === 'POST' && url.pathname === '/api/nutrition/resolve') {
    let body;
    try {
      body = await readJsonBody(req);
    } catch (err) {
      const code = err?.message === 'PAYLOAD_TOO_LARGE' ? 413 : 400;
      sendJson(res, code, { status: 'unavailable', message: 'Nutrition unavailable', reason: err?.message || 'BAD_REQUEST' });
      return;
    }

    const itemName = typeof body?.itemName === 'string' ? body.itemName.trim().slice(0, 200) : '';
    const description = typeof body?.description === 'string' ? body.description.trim().slice(0, 500) : '';
    const restaurantName = typeof body?.restaurantName === 'string' ? body.restaurantName.trim().slice(0, 160) : '';
    const servingSizeHint = typeof body?.servingSizeHint === 'string' ? body.servingSizeHint.trim().slice(0, 120) : '';

    if (!itemName) {
      sendJson(res, 400, { status: 'unavailable', message: 'Nutrition unavailable', reason: 'MISSING_ITEM_NAME' });
      return;
    }

    const result = await resolveMenuItemNutrition(
      { itemName, description, restaurantName, servingSizeHint },
      { env: process.env, verifiedCatalog }
    );
    sendJson(res, 200, result);
    return;
  }

  sendJson(res, 404, { error: 'Not found' });
});

server.listen(PORT, () => {
  console.log(`Tabaqly nutrition backend listening on port ${PORT}`);
});
