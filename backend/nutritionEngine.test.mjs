import test from 'node:test';
import assert from 'node:assert/strict';
import {
  extractUsdaPer100g,
  parseAndValidateGeminiBreakdown,
  resolveMenuItemNutrition,
  scaleAndSumUsdaIngredients
} from './nutritionEngine.mjs';

test('parseAndValidateGeminiBreakdown rejects malformed JSON and invalid weights', () => {
  assert.equal(parseAndValidateGeminiBreakdown('not-json').ok, false);
  assert.equal(
    parseAndValidateGeminiBreakdown(JSON.stringify({ confidence: 'insufficient', servingSize: '1 bowl', ingredients: [] })).ok,
    false
  );
  assert.equal(
    parseAndValidateGeminiBreakdown(
      JSON.stringify({
        confidence: 'sufficient',
        servingSize: '1 plate (~300g)',
        uncertainty: 'medium',
        ingredients: [{ nameEn: 'Chicken', usdaSearchQuery: 'chicken breast', grams: -50 }]
      })
    ).ok,
    false
  );
});

test('scaleAndSumUsdaIngredients scales per-100g USDA nutrients accurately and builds approx range', () => {
  const res = scaleAndSumUsdaIngredients(
    [
      {
        nameEn: 'Grilled chicken breast',
        usdaSearchQuery: 'chicken breast grilled',
        grams: 150,
        usdaPer100g: {
          description: 'Chicken, broilers or fryers, breast, meat only, roasted',
          fdcId: 171477,
          kcalPer100g: 165,
          proteinPer100g: 31,
          carbsPer100g: 0,
          fatPer100g: 3.6
        }
      },
      {
        nameEn: 'Cooked white rice',
        usdaSearchQuery: 'rice white cooked',
        grams: 200,
        usdaPer100g: {
          description: 'Rice, white, long-grain, cooked',
          fdcId: 168878,
          kcalPer100g: 130,
          proteinPer100g: 2.7,
          carbsPer100g: 28.2,
          fatPer100g: 0.3
        }
      }
    ],
    'low'
  );

  assert.equal(res.ok, true);
  // 1.5*165 + 2*130 = 247.5 + 260 = 507.5 -> 508 kcal
  assert.equal(res.totals.caloriesKcal, 508);
  // 1.5*31 + 2*2.7 = 46.5 + 5.4 = 51.9 -> 52 g
  assert.equal(res.totals.proteinG, 52);
  // 2*28.2 = 56.4 -> 56 g
  assert.equal(res.totals.carbsG, 56);
  // 1.5*3.6 + 2*0.3 = 5.4 + 0.6 = 6.0 -> 6 g
  assert.equal(res.totals.fatG, 6);
  assert.ok(res.totals.caloriesMinKcal < res.totals.caloriesKcal);
  assert.ok(res.totals.caloriesMaxKcal > res.totals.caloriesKcal);
});

test('resolveMenuItemNutrition prioritizes verified Egyptian data over FatSecret or Gemini estimation', async () => {
  let fetchCalled = false;
  const result = await resolveMenuItemNutrition(
    { itemName: 'Baladi Ful', restaurantName: 'Zooba' },
    {
      env: { GEMINI_API_KEY: 'test', USDA_FDC_API_KEY: 'test', FATSECRET_EGYPT_ENABLED: 'false' },
      verifiedCatalog: [
        {
          market: 'Egypt',
          restaurantName: 'Zooba',
          itemName: 'Baladi Ful',
          caloriesKcal: 430,
          proteinG: 18,
          carbsG: 56,
          fatG: 14,
          servingSize: '1 bowl (~320g)',
          sourceName: 'Zooba Egypt Nutrition Guide',
          updatedAt: '2026-11-15'
        }
      ],
      fetchImpl: async () => {
        fetchCalled = true;
        throw new Error('Should not call external APIs when verified EG data matches');
      }
    }
  );

  assert.equal(fetchCalled, false);
  assert.equal(result.status, 'verified');
  assert.equal(result.isVerified, true);
  assert.equal(result.caloriesKcal, 430);
  assert.equal(result.market, 'Egypt');
  assert.equal(result.servingSize, '1 bowl (~320g)');
  assert.equal(result.retrievedAt, '2026-11-15');
});

test('resolveMenuItemNutrition returns unavailable when USDA nutrients are missing or AI fails', async () => {
  const unavailable = await resolveMenuItemNutrition(
    { itemName: 'Mystery Special' },
    {
      env: { GEMINI_API_KEY: 'test', USDA_FDC_API_KEY: 'test' },
      fetchImpl: async (url) => {
        if (String(url).includes('generativelanguage')) {
          return {
            ok: true,
            status: 200,
            json: async () => ({
              candidates: [{ content: { parts: [{ text: 'malformed {' }] } }]
            })
          };
        }
        throw new Error('Unexpected call');
      }
    }
  );

  assert.equal(unavailable.status, 'unavailable');
  assert.equal(unavailable.message, 'Nutrition unavailable');
});

test('extractUsdaPer100g converts kJ fallback when kcal is absent and rejects incomplete nutrients', () => {
  const converted = extractUsdaPer100g({
    fdcId: 1,
    description: 'Test Food',
    foodNutrients: [
      { nutrientId: 1062, unitName: 'kJ', value: 418.4 },
      { nutrientId: 1003, unitName: 'g', value: 10 },
      { nutrientId: 1005, unitName: 'g', value: 12 },
      { nutrientId: 1004, unitName: 'g', value: 2 }
    ]
  });
  assert.ok(converted);
  assert.equal(Math.round(converted.kcalPer100g), 100);

  const missingFat = extractUsdaPer100g({
    fdcId: 2,
    description: 'Incomplete Food',
    foodNutrients: [
      { nutrientId: 1008, unitName: 'kcal', value: 100 },
      { nutrientId: 1003, unitName: 'g', value: 10 },
      { nutrientId: 1005, unitName: 'g', value: 12 }
    ]
  });
  assert.equal(missingFat, null);
});
