/**
 * Tabaqly server-side nutrition resolution engine.
 *
 * Source priority:
 * 1. Verified published Egyptian restaurant data (explicit EG market + serving size + date).
 * 2. Optional FatSecret lookup ONLY if configured AND Egypt dataset access is enabled
 *    and returns a genuine EG market item with serving size.
 * 3. Estimated nutrition:
 *    - Gemini produces ONLY structured JSON of plausible ingredients + estimated grams + assumptions/uncertainty.
 *    - USDA FoodData Central supplies per-100g nutrient values per ingredient.
 *    - Backend code scales and sums kcal, protein, carbs, and fat (Gemini never computes final totals).
 * 4. Unavailable if insufficient ingredient matches, missing credentials, or malformed/vague output.
 */

const DEFAULT_TIMEOUT_MS = 12000;

export function normalizeText(value) {
  if (!value || typeof value !== 'string') return '';
  return value
    .trim()
    .toLowerCase()
    .replace(/[أإآ]/g, 'ا')
    .replace(/ة/g, 'ه')
    .replace(/ى/g, 'ي')
    .replace(/[^\p{L}\p{N}\s]/gu, ' ')
    .replace(/\s+/g, ' ')
    .trim();
}

export function uncertaintyToPercent(uncertainty) {
  switch ((uncertainty || '').toLowerCase()) {
    case 'low':
      return 0.10;
    case 'high':
      return 0.22;
    case 'medium':
    default:
      return 0.15;
  }
}

/**
 * Validates and parses Gemini's structured JSON breakdown.
 * Rejects malformed output, missing ingredients, or invalid/non-positive gram estimates.
 */
export function parseAndValidateGeminiBreakdown(rawText) {
  if (!rawText || typeof rawText !== 'string') {
    return { ok: false, reason: 'EMPTY_AI_RESPONSE' };
  }

  let cleaned = rawText.trim();
  if (cleaned.startsWith('```')) {
    cleaned = cleaned.replace(/^```(?:json)?/i, '').replace(/```$/i, '').trim();
  }

  let parsed;
  try {
    parsed = JSON.parse(cleaned);
  } catch {
    return { ok: false, reason: 'MALFORMED_AI_JSON' };
  }

  if (!parsed || typeof parsed !== 'object' || Array.isArray(parsed)) {
    return { ok: false, reason: 'INVALID_AI_SCHEMA' };
  }

  if (String(parsed.confidence || '').toLowerCase() === 'insufficient') {
    return { ok: false, reason: 'INSUFFICIENT_DISH_DETAIL' };
  }

  const servingSize = typeof parsed.servingSize === 'string' ? parsed.servingSize.trim() : '';
  if (!servingSize) {
    return { ok: false, reason: 'MISSING_SERVING_SIZE' };
  }

  if (!Array.isArray(parsed.ingredients) || parsed.ingredients.length === 0) {
    return { ok: false, reason: 'MISSING_INGREDIENTS' };
  }

  const validIngredients = [];
  for (const item of parsed.ingredients.slice(0, 12)) {
    if (!item || typeof item !== 'object') continue;
    const nameEn = typeof item.nameEn === 'string' ? item.nameEn.trim() : '';
    const usdaSearchQuery = typeof item.usdaSearchQuery === 'string' && item.usdaSearchQuery.trim()
      ? item.usdaSearchQuery.trim()
      : nameEn;
    const grams = Number(item.grams);
    if (!nameEn || !usdaSearchQuery || !Number.isFinite(grams) || grams <= 0 || grams > 2500) {
      return { ok: false, reason: 'INVALID_INGREDIENT_WEIGHT' };
    }
    validIngredients.push({
      nameEn,
      usdaSearchQuery,
      grams: Math.round(grams * 10) / 10
    });
  }

  if (validIngredients.length === 0) {
    return { ok: false, reason: 'NO_VALID_INGREDIENTS' };
  }

  const totalGrams = validIngredients.reduce((sum, ing) => sum + ing.grams, 0);
  if (totalGrams <= 0 || totalGrams > 4000) {
    return { ok: false, reason: 'IMPLAUSIBLE_TOTAL_WEIGHT' };
  }

  const assumptions = Array.isArray(parsed.assumptions)
    ? parsed.assumptions.filter((a) => typeof a === 'string' && a.trim()).map((a) => a.trim()).slice(0, 4)
    : [];

  const uncertaintyRaw = typeof parsed.uncertainty === 'string' ? parsed.uncertainty.trim().toLowerCase() : 'medium';
  const uncertainty = ['low', 'medium', 'high'].includes(uncertaintyRaw) ? uncertaintyRaw : 'medium';

  return {
    ok: true,
    breakdown: {
      servingSize,
      totalEstimatedGrams: Math.round(totalGrams),
      ingredients: validIngredients,
      assumptions,
      uncertainty
    }
  };
}

/**
 * Extracts per-100g kcal, protein, carbs, and fat from a USDA FoodData Central food item.
 * Returns null if energy or all macros are missing.
 */
export function extractUsdaPer100g(food) {
  if (!food || !Array.isArray(food.foodNutrients)) return null;

  let kcal = null;
  let kj = null;
  let proteinG = null;
  let carbsG = null;
  let fatG = null;

  for (const n of food.foodNutrients) {
    if (!n || typeof n !== 'object') continue;
    const num = String(n.nutrientNumber || n.number || '').trim();
    const id = Number(n.nutrientId);
    const name = String(n.nutrientName || n.name || '').toLowerCase();
    const unit = String(n.unitName || '').toLowerCase();
    const val = Number(n.value ?? n.amount);
    if (!Number.isFinite(val) || val < 0) continue;

    if (id === 1008 || num === '208' || (name === 'energy' && unit === 'kcal')) {
      kcal = kcal ?? val;
    } else if (id === 2047 || id === 2048 || (name.includes('energy') && unit === 'kcal')) {
      kcal = kcal ?? val;
    } else if ((id === 1062 || (name.includes('energy') && unit === 'kj'))) {
      kj = kj ?? val;
    } else if (id === 1003 || num === '203' || name.startsWith('protein')) {
      proteinG = proteinG ?? val;
    } else if (id === 1005 || num === '205' || name.includes('carbohydrate')) {
      carbsG = carbsG ?? val;
    } else if (id === 1004 || num === '204' || name.startsWith('total lipid')) {
      fatG = fatG ?? val;
    }
  }

  if (kcal == null && kj != null) {
    kcal = kj / 4.184;
  }

  if (kcal == null || proteinG == null || carbsG == null || fatG == null) {
    return null;
  }

  return {
    description: String(food.description || '').trim(),
    fdcId: food.fdcId ?? null,
    kcalPer100g: kcal,
    proteinPer100g: proteinG,
    carbsPer100g: carbsG,
    fatPer100g: fatG
  };
}

/**
 * Deterministic portion scaling and meal macro summation in backend code.
 * Rejects estimates when fewer than 60% of estimated ingredient grams have valid USDA matches.
 */
export function scaleAndSumUsdaIngredients(ingredientEntries, uncertainty = 'medium') {
  if (!Array.isArray(ingredientEntries) || ingredientEntries.length === 0) {
    return { ok: false, reason: 'NO_INGREDIENTS' };
  }

  let totalEstimatedGrams = 0;
  let matchedGrams = 0;
  let totalKcal = 0;
  let totalProtein = 0;
  let totalCarbs = 0;
  let totalFat = 0;
  const matchedDetails = [];
  const unmatchedIngredients = [];

  for (const entry of ingredientEntries) {
    const grams = Number(entry.grams);
    if (!Number.isFinite(grams) || grams <= 0) continue;
    totalEstimatedGrams += grams;

    const usda = entry.usdaPer100g;
    if (!usda) {
      unmatchedIngredients.push(entry.nameEn);
      continue;
    }

    const factor = grams / 100.0;
    const kcal = usda.kcalPer100g * factor;
    const protein = usda.proteinPer100g * factor;
    const carbs = usda.carbsPer100g * factor;
    const fat = usda.fatPer100g * factor;

    matchedGrams += grams;
    totalKcal += kcal;
    totalProtein += protein;
    totalCarbs += carbs;
    totalFat += fat;

    matchedDetails.push({
      nameEn: entry.nameEn,
      grams,
      matchedUsdaFood: usda.description || entry.usdaSearchQuery,
      fdcId: usda.fdcId ?? null
    });
  }

  if (matchedDetails.length === 0 || totalEstimatedGrams <= 0) {
    return { ok: false, reason: 'NO_USDA_MATCHES' };
  }

  const coverageRatio = matchedGrams / totalEstimatedGrams;
  if (coverageRatio < 0.6) {
    return { ok: false, reason: 'INSUFFICIENT_USDA_COVERAGE', coverageRatio };
  }

  const pct = uncertaintyToPercent(uncertainty);
  const caloriesKcal = Math.round(totalKcal);
  const proteinG = Math.round(totalProtein);
  const carbsG = Math.round(totalCarbs);
  const fatG = Math.round(totalFat);

  return {
    ok: true,
    totals: {
      caloriesKcal,
      proteinG,
      carbsG,
      fatG,
      caloriesMinKcal: Math.max(0, Math.round(totalKcal * (1 - pct))),
      caloriesMaxKcal: Math.round(totalKcal * (1 + pct)),
      proteinMinG: Math.max(0, Math.round(totalProtein * (1 - pct))),
      proteinMaxG: Math.round(totalProtein * (1 + pct)),
      carbsMinG: Math.max(0, Math.round(totalCarbs * (1 - pct))),
      carbsMaxG: Math.round(totalCarbs * (1 + pct)),
      fatMinG: Math.max(0, Math.round(totalFat * (1 - pct))),
      fatMaxG: Math.round(totalFat * (1 + pct)),
      coverageRatio: Math.round(coverageRatio * 100) / 100,
      matchedIngredients: matchedDetails,
      unmatchedIngredients
    }
  };
}

export function matchVerifiedEgyptianItem(input, verifiedCatalog = []) {
  if (!Array.isArray(verifiedCatalog) || verifiedCatalog.length === 0) return null;
  const itemNorm = normalizeText(input.itemName);
  const restNorm = normalizeText(input.restaurantName);
  if (!itemNorm) return null;

  return verifiedCatalog.find((entry) => {
    if (!entry || normalizeText(entry.market) !== 'egypt') return false;
    const entryItem = normalizeText(entry.itemName);
    const entryRest = normalizeText(entry.restaurantName);
    if (!entryItem || entryItem !== itemNorm) return false;
    if (restNorm && entryRest && entryRest !== restNorm && !restNorm.includes(entryRest) && !entryRest.includes(restNorm)) {
      return false;
    }
    return Number.isFinite(Number(entry.caloriesKcal)) &&
      Number.isFinite(Number(entry.proteinG)) &&
      Number.isFinite(Number(entry.carbsG)) &&
      Number.isFinite(Number(entry.fatG)) &&
      Boolean(entry.servingSize);
  }) || null;
}

async function fetchWithTimeout(fetchImpl, url, options = {}, timeoutMs = DEFAULT_TIMEOUT_MS) {
  const controller = new AbortController();
  const timer = setTimeout(() => controller.abort(), timeoutMs);
  try {
    return await fetchImpl(url, { ...options, signal: controller.signal });
  } finally {
    clearTimeout(timer);
  }
}

/**
 * Optional FatSecret lookup strictly restricted to Egypt market access.
 * Never fabricates credentials or falls back to US-only chain entries.
 */
export async function tryFatSecretEgyptLookup(input, env, fetchImpl = fetch) {
  const clientId = (env.FATSECRET_CLIENT_ID || '').trim();
  const clientSecret = (env.FATSECRET_CLIENT_SECRET || '').trim();
  const egEnabled = String(env.FATSECRET_EGYPT_ENABLED || 'false').toLowerCase() === 'true';
  if (!clientId || !clientSecret || !egEnabled) {
    return null;
  }

  try {
    const basicAuth = Buffer.from(`${clientId}:${clientSecret}`).toString('base64');
    const tokenRes = await fetchWithTimeout(
      fetchImpl,
      'https://oauth.fatsecret.com/connect/token',
      {
        method: 'POST',
        headers: {
          Authorization: `Basic ${basicAuth}`,
          'Content-Type': 'application/x-www-form-urlencoded'
        },
        body: 'grant_type=client_credentials&scope=basic%20localization'
      }
    );
    if (!tokenRes.ok) return null;
    const tokenData = await tokenRes.json();
    const accessToken = tokenData?.access_token;
    if (!accessToken) return null;

    const query = [input.restaurantName, input.itemName].filter(Boolean).join(' ').trim();
    const searchUrl = new URL('https://platform.fatsecret.com/rest/foods/search/v1');
    searchUrl.searchParams.set('search_expression', query);
    searchUrl.searchParams.set('region', 'EG');
    searchUrl.searchParams.set('max_results', '5');
    searchUrl.searchParams.set('format', 'json');

    const foodRes = await fetchWithTimeout(fetchImpl, searchUrl.toString(), {
      headers: { Authorization: `Bearer ${accessToken}` }
    });
    if (!foodRes.ok) return null;
    const foodData = await foodRes.json();
    const foods = foodData?.foods_search?.results?.food || foodData?.foods?.food;
    const list = Array.isArray(foods) ? foods : foods ? [foods] : [];
    if (list.length === 0) return null;

    const targetItem = normalizeText(input.itemName);
    const targetRest = normalizeText(input.restaurantName);
    const match = list.find((f) => {
      const fName = normalizeText(f.food_name);
      const bName = normalizeText(f.brand_name);
      if (!fName || !bName) return false;
      const itemMatches = fName === targetItem || fName.includes(targetItem) || targetItem.includes(fName);
      const brandMatches = !targetRest || bName.includes(targetRest) || targetRest.includes(bName);
      return itemMatches && brandMatches && f.food_type === 'Brand';
    });
    if (!match) return null;

    const servingRaw = match?.servings?.serving;
    const serving = Array.isArray(servingRaw) ? servingRaw[0] : servingRaw;
    if (!serving) return null;

    const calories = Number(serving.calories);
    const protein = Number(serving.protein);
    const carbs = Number(serving.carbohydrate);
    const fat = Number(serving.fat);
    const servingDesc = String(serving.serving_description || '').trim();
    if (!servingDesc || ![calories, protein, carbs, fat].every((n) => Number.isFinite(n) && n >= 0)) {
      return null;
    }

    return {
      status: 'verified',
      isVerified: true,
      isApproximate: false,
      caloriesKcal: Math.round(calories),
      proteinG: Math.round(protein),
      carbsG: Math.round(carbs),
      fatG: Math.round(fat),
      sourceName: `FatSecret (${match.brand_name})`,
      market: 'Egypt',
      servingSize: servingDesc,
      retrievedAt: new Date().toISOString().slice(0, 10),
      assumptionsNote: null
    };
  } catch {
    return null;
  }
}

export async function requestGeminiIngredientBreakdown(input, env, fetchImpl = fetch) {
  const apiKey = (env.GEMINI_API_KEY || '').trim();
  if (!apiKey) {
    return { ok: false, reason: 'MISSING_GEMINI_KEY' };
  }

  const prompt = [
    'You are estimating ingredients and gram weights for an Egyptian restaurant menu item.',
    'Do NOT invent official restaurant nutrition facts, do NOT claim the result is verified, and do NOT compute calories or macro totals.',
    'If the dish name/description is too ambiguous or non-food to estimate plausible ingredients, set confidence to "insufficient".',
    `Restaurant: ${input.restaurantName || 'Egyptian restaurant'}`,
    `Menu item: ${input.itemName}`,
    `Description: ${input.description || 'Not provided'}`,
    `Serving size hint: ${input.servingSizeHint || 'Standard single restaurant serving in Egypt'}`,
    'Return structured JSON with: servingSize, totalEstimatedGrams, ingredients (nameEn, usdaSearchQuery, grams), assumptions, uncertainty (low|medium|high), confidence (sufficient|insufficient).'
  ].join('\n');

  const body = {
    contents: [{ role: 'user', parts: [{ text: prompt }] }],
    generationConfig: {
      temperature: 0.1,
      responseMimeType: 'application/json',
      responseSchema: {
        type: 'OBJECT',
        properties: {
          servingSize: { type: 'STRING' },
          totalEstimatedGrams: { type: 'NUMBER' },
          confidence: { type: 'STRING', enum: ['sufficient', 'insufficient'] },
          uncertainty: { type: 'STRING', enum: ['low', 'medium', 'high'] },
          assumptions: { type: 'ARRAY', items: { type: 'STRING' } },
          ingredients: {
            type: 'ARRAY',
            items: {
              type: 'OBJECT',
              properties: {
                nameEn: { type: 'STRING' },
                usdaSearchQuery: { type: 'STRING' },
                grams: { type: 'NUMBER' }
              },
              required: ['nameEn', 'usdaSearchQuery', 'grams']
            }
          }
        },
        required: ['servingSize', 'totalEstimatedGrams', 'confidence', 'uncertainty', 'ingredients']
      }
    }
  };

  try {
    const res = await fetchWithTimeout(
      fetchImpl,
      'https://generativelanguage.googleapis.com/v1beta/models/gemini-2.5-flash:generateContent',
      {
        method: 'POST',
        headers: {
          'Content-Type': 'application/json',
          'x-goog-api-key': apiKey
        },
        body: JSON.stringify(body)
      }
    );

    if (res.status === 429) {
      return { ok: false, reason: 'GEMINI_RATE_LIMITED' };
    }
    if (!res.ok) {
      return { ok: false, reason: `GEMINI_HTTP_${res.status}` };
    }

    const payload = await res.json();
    const rawText = payload?.candidates?.[0]?.content?.parts?.[0]?.text || '';
    return parseAndValidateGeminiBreakdown(rawText);
  } catch {
    return { ok: false, reason: 'GEMINI_NETWORK_ERROR' };
  }
}

export async function lookupUsdaIngredient(query, env, fetchImpl = fetch) {
  const apiKey = (env.USDA_FDC_API_KEY || '').trim();
  if (!apiKey) {
    return { ok: false, reason: 'MISSING_USDA_KEY' };
  }

  const url = new URL('https://api.nal.usda.gov/fdc/v1/foods/search');
  url.searchParams.set('query', query);
  url.searchParams.set('pageSize', '5');
  url.searchParams.set('dataType', 'Foundation,SR Legacy,Survey (FNDDS)');

  try {
    const res = await fetchWithTimeout(fetchImpl, url.toString(), {
      headers: {
        'X-Api-Key': apiKey
      }
    });
    if (res.status === 429) {
      return { ok: false, reason: 'USDA_RATE_LIMITED' };
    }
    if (!res.ok) {
      return { ok: false, reason: `USDA_HTTP_${res.status}` };
    }
    const data = await res.json();
    const foods = Array.isArray(data?.foods) ? data.foods : [];
    for (const food of foods) {
      const extracted = extractUsdaPer100g(food);
      if (extracted) {
        return { ok: true, nutrientPer100g: extracted };
      }
    }
    return { ok: false, reason: 'USDA_NO_NUTRIENTS' };
  } catch {
    return { ok: false, reason: 'USDA_NETWORK_ERROR' };
  }
}

/**
 * Full nutrition workflow orchestrator.
 */
export async function resolveMenuItemNutrition(input, deps = {}) {
  const env = deps.env || process.env;
  const fetchImpl = deps.fetchImpl || fetch;
  const verifiedCatalog = deps.verifiedCatalog || [];
  const todayIso = (deps.nowDate || (() => new Date().toISOString().slice(0, 10)))();

  const itemName = String(input?.itemName || '').trim();
  if (!itemName) {
    return {
      status: 'unavailable',
      message: 'Nutrition unavailable',
      reason: 'MISSING_ITEM_NAME'
    };
  }

  // 1a. Verified published Egyptian restaurant data
  const verifiedMatch = matchVerifiedEgyptianItem(input, verifiedCatalog);
  if (verifiedMatch) {
    return {
      status: 'verified',
      isVerified: true,
      isApproximate: false,
      caloriesKcal: Math.round(Number(verifiedMatch.caloriesKcal)),
      proteinG: Math.round(Number(verifiedMatch.proteinG)),
      carbsG: Math.round(Number(verifiedMatch.carbsG)),
      fatG: Math.round(Number(verifiedMatch.fatG)),
      sourceName: verifiedMatch.sourceName || 'Verified Egyptian restaurant guide',
      market: 'Egypt',
      servingSize: verifiedMatch.servingSize,
      retrievedAt: verifiedMatch.updatedAt || todayIso,
      assumptionsNote: null
    };
  }

  // 1b. Optional FatSecret (only when configured & Egypt-enabled)
  const fatSecretResult = await tryFatSecretEgyptLookup(input, env, fetchImpl);
  if (fatSecretResult) {
    return fatSecretResult;
  }

  // 2. Estimated nutrition: Gemini ingredients (grams) -> USDA FDC per-100g -> code arithmetic
  if (!(env.GEMINI_API_KEY || '').trim() || !(env.USDA_FDC_API_KEY || '').trim()) {
    return {
      status: 'unavailable',
      message: 'Nutrition unavailable',
      reason: 'MISSING_BACKEND_API_KEYS'
    };
  }

  const aiResult = await requestGeminiIngredientBreakdown(input, env, fetchImpl);
  if (!aiResult.ok) {
    return {
      status: 'unavailable',
      message: 'Nutrition unavailable',
      reason: aiResult.reason
    };
  }

  const usdaEntries = [];
  for (const ing of aiResult.breakdown.ingredients) {
    const usdaRes = await lookupUsdaIngredient(ing.usdaSearchQuery, env, fetchImpl);
    if (usdaRes.reason === 'USDA_RATE_LIMITED' || usdaRes.reason === 'MISSING_USDA_KEY') {
      return {
        status: 'unavailable',
        message: 'Nutrition unavailable',
        reason: usdaRes.reason
      };
    }
    usdaEntries.push({
      ...ing,
      usdaPer100g: usdaRes.ok ? usdaRes.nutrientPer100g : null
    });
  }

  const summed = scaleAndSumUsdaIngredients(usdaEntries, aiResult.breakdown.uncertainty);
  if (!summed.ok) {
    return {
      status: 'unavailable',
      message: 'Nutrition unavailable',
      reason: summed.reason
    };
  }

  const assumptionsNote = aiResult.breakdown.assumptions.length > 0
    ? `${aiResult.breakdown.assumptions.join(' ')} Portions and restaurant recipes vary.`
    : 'Estimated from typical ingredients via USDA FoodData Central. Portions and restaurant recipes vary.';

  return {
    status: 'estimated',
    isVerified: false,
    isApproximate: true,
    caloriesKcal: summed.totals.caloriesKcal,
    proteinG: summed.totals.proteinG,
    carbsG: summed.totals.carbsG,
    fatG: summed.totals.fatG,
    caloriesMinKcal: summed.totals.caloriesMinKcal,
    caloriesMaxKcal: summed.totals.caloriesMaxKcal,
    proteinMinG: summed.totals.proteinMinG,
    proteinMaxG: summed.totals.proteinMaxG,
    carbsMinG: summed.totals.carbsMinG,
    carbsMaxG: summed.totals.carbsMaxG,
    fatMinG: summed.totals.fatMinG,
    fatMaxG: summed.totals.fatMaxG,
    sourceName: 'Estimated (Gemini ingredients + USDA FoodData Central)',
    market: 'Egypt (localized estimate)',
    servingSize: aiResult.breakdown.servingSize,
    retrievedAt: todayIso,
    assumptionsNote,
    uncertainty: aiResult.breakdown.uncertainty
  };
}
