package com.example

import android.content.Context
import android.content.res.Configuration
import android.location.Location
import android.location.LocationManager
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.example.ui.screens.WelcomeAuthScreen
import com.example.ui.theme.TabaqlyTheme
import com.example.data.location.AndroidDeviceLocationService
import com.example.data.model.DataProvenance
import com.example.data.restaurants.GeoapifyRestaurantSearchProvider
import com.example.data.restaurants.NearbyDistanceFilter
import com.example.data.restaurants.RestaurantProviderResult
import kotlinx.coroutines.test.runTest
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.Locale

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

  @get:Rule
  val composeTestRule = createAndroidComposeRule<MainActivity>()

  @Test
  @Config(sdk = [36], qualifiers = "xxxhdpi")
  fun `MainActivity launches welcome screen, supports Arabic toggle, and Get Started enters onboarding`() {
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithText("Tabaqly").assertIsDisplayed()
    composeTestRule.onNodeWithTag("welcome_language_toggle").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithText("طبقلي").assertIsDisplayed()
    composeTestRule.onNodeWithTag("welcome_language_toggle").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("continue_guest_button").assertIsDisplayed()
    composeTestRule.onNodeWithTag("continue_guest_button").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithText("What would you like help with?").assertIsDisplayed()
  }

  @Test
  fun `read English and Arabic app_name, onboarding, and location strings`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    assertEquals("Tabaqly", context.getString(R.string.app_name))
    assertEquals("Get Started", context.getString(R.string.welcome_get_started))
    assertEquals(
      "Find meals that fit your plan at the places you love.",
      context.getString(R.string.welcome_subtitle)
    )
    assertEquals("Pick your favorite restaurants", context.getString(R.string.onb_q7_title))
    assertEquals("Menu Scan", context.getString(R.string.nav_menu_scan))
    assertEquals("Meal details", context.getString(R.string.meal_detail_title))
    assertEquals("Something savory", context.getString(R.string.craving_savory))
    assertEquals("Scanned Menu (Unverified)", context.getString(R.string.label_scanned_unverified))
    assertEquals("Calculated Recipe Estimate", context.getString(R.string.label_calculated_recipe))
    assertEquals("Saved meals", context.getString(R.string.saved_meals_section_title))
    assertEquals("Day", context.getString(R.string.dob_day_label))
    assertEquals("Month", context.getString(R.string.dob_month_label))
    assertEquals("Year", context.getString(R.string.dob_year_label))
    assertEquals("Searching near Obour City", context.getString(R.string.searching_near_area, "Obour City"))
    assertEquals("Searching near 35.6595, 139.7004", context.getString(R.string.searching_near_coordinates, 35.6595, 139.7004))
    assertEquals("Refresh location", context.getString(R.string.action_refresh_location))
    assertEquals("Obtaining your current location…", context.getString(R.string.loading_obtaining_location))
    assertEquals("No nearby places found", context.getString(R.string.empty_restaurants_title))
    assertEquals("Powered by Geoapify • © OpenStreetMap contributors", context.getString(R.string.geoapify_osm_attribution_text))
    assertEquals(
      "If you’re under 18, you’ll need permission from a parent or legal guardian.",
      context.getString(R.string.birth_year_under18_hint)
    )
    assertEquals(
      "My parent or legal guardian has given me permission to use Tabaqly.",
      context.getString(R.string.guardian_checkbox_label)
    )

    val arConfig = Configuration(context.resources.configuration).apply {
      setLocale(Locale.forLanguageTag("ar"))
    }
    val arContext = context.createConfigurationContext(arConfig)
    assertEquals("طبقلي", arContext.getString(R.string.app_name))
    assertEquals("ابدأ الآن", arContext.getString(R.string.welcome_get_started))
    assertEquals(
      "اعثر على وجبات تناسب خطتك في الأماكن التي تحبها.",
      arContext.getString(R.string.welcome_subtitle)
    )
    assertEquals("اختر مطاعمك المفضلة", arContext.getString(R.string.onb_q7_title))
    assertEquals("فحص القائمة", arContext.getString(R.string.nav_menu_scan))
    assertEquals("تفاصيل الوجبة", arContext.getString(R.string.meal_detail_title))
    assertEquals("شيء مالح", arContext.getString(R.string.craving_savory))
    assertEquals("من صورة قائمة (غير مؤكد)", arContext.getString(R.string.label_scanned_unverified))
    assertEquals("تقدير محسوب من وصفة", arContext.getString(R.string.label_calculated_recipe))
    assertEquals("الوجبات المحفوظة", arContext.getString(R.string.saved_meals_section_title))
    assertEquals("اليوم", arContext.getString(R.string.dob_day_label))
    assertEquals("الشهر", arContext.getString(R.string.dob_month_label))
    assertEquals("السنة", arContext.getString(R.string.dob_year_label))
    assertEquals("جارٍ البحث بالقرب من مدينة العبور", arContext.getString(R.string.searching_near_area, "مدينة العبور"))
    assertEquals("تحديث الموقع", arContext.getString(R.string.action_refresh_location))
    assertEquals("جارٍ تحديد موقعك الحالي…", arContext.getString(R.string.loading_obtaining_location))
    assertEquals("لم يتم العثور على أماكن قريبة", arContext.getString(R.string.empty_restaurants_title))
    assertEquals(
      "لقد منحني أحد الوالدين أو الوصي القانوني الإذن لاستخدام تطبيق طبقلي.",
      arContext.getString(R.string.guardian_checkbox_label)
    )
  }

  @Test
  fun `AndroidDeviceLocationService rejects stale locations and enforces freshness`() {
    val fresh = Location(LocationManager.GPS_PROVIDER).apply {
      latitude = 51.5074
      longitude = -0.1278
      accuracy = 15f
      time = System.currentTimeMillis()
    }
    assertTrue(AndroidDeviceLocationService.isValidCoordinate(fresh.latitude, fresh.longitude))
    assertTrue(AndroidDeviceLocationService.isLocationRecent(fresh))

    val stale = Location(LocationManager.GPS_PROVIDER).apply {
      latitude = 37.4220
      longitude = -122.0840
      accuracy = 15f
      time = System.currentTimeMillis() - 120_000L // 2 minutes old
    }
    assertFalse(AndroidDeviceLocationService.isLocationRecent(stale))
    assertFalse(AndroidDeviceLocationService.isValidCoordinate(0.0, 0.0))
  }

  @Test
  fun `Geoapify parser excludes non-Egypt and unlocated entries, keeps Egypt places, and filters by radius`() {
    val geoJson = """
      {
        "type": "FeatureCollection",
        "features": [
          {
            "type": "Feature",
            "properties": {
              "place_id": "p_tokyo_1",
              "name": "Shibuya Bistro",
              "suburb": "Shibuya",
              "city": "Tokyo",
              "country": "Japan",
              "country_code": "jp",
              "formatted": "Shibuya, Tokyo, Japan",
              "lat": 35.6602,
              "lon": 139.7012,
              "categories": ["catering.restaurant"]
            }
          },
          {
            "type": "Feature",
            "properties": {
              "place_id": "p_no_coords",
              "name": "Missing Coords Place",
              "city": "Cairo",
              "country_code": "eg",
              "categories": ["catering.cafe"]
            }
          },
          {
            "type": "Feature",
            "properties": {
              "place_id": "p_zamalek",
              "name": "Zamalek Nile Terrace",
              "suburb": "Zamalek",
              "city": "Cairo",
              "country": "Egypt",
              "country_code": "eg",
              "lat": 30.0615,
              "lon": 31.2211,
              "categories": ["catering.restaurant"],
              "datasource": {
                "raw": {
                  "name:en": "Zamalek Nile Terrace",
                  "cuisine": "egyptian",
                  "diet:vegetarian": "yes",
                  "opening_hours": "Mo-Su 10:00-22:00"
                }
              }
            }
          }
        ]
      }
    """.trimIndent()

    val parsed = GeoapifyRestaurantSearchProvider.parseGeoapifyPlacesJson(geoJson)
    assertEquals(1, parsed.size)
    assertEquals("geo_p_zamalek", parsed[0].id)
    assertEquals(DataProvenance.GEOAPIFY_OSM, parsed[0].provenance)
    assertEquals("Zamalek", parsed[0].neighborhoodEn)
    assertEquals("Cairo", parsed[0].cityEn)
    assertTrue(parsed[0].hasValidCoordinates())

    val within5km = NearbyDistanceFilter.filterAndSort(parsed, 30.0609, 31.2197, 5.0)
    assertEquals(1, within5km.size)
    assertEquals("geo_p_zamalek", within5km[0].id)
  }

  @Test
  fun `Geoapify forward geocode and nearby search enforce countrycode_eg and rect bounds and forceRefresh bypasses cache`() = runTest {
    val requestedUrls = mutableListOf<String>()
    var callCount = 0

    val client = OkHttpClient.Builder()
      .addInterceptor { chain ->
        val url = chain.request().url.toString()
        requestedUrls += url
        callCount++
        val body = when {
          url.contains("/v1/geocode/search") -> """
            {
              "features": [
                {
                  "properties": {
                    "suburb": "Zamalek",
                    "city": "Cairo",
                    "country": "Egypt",
                    "country_code": "eg",
                    "result_type": "suburb",
                    "lat": 30.0609,
                    "lon": 31.2197
                  }
                }
              ]
            }
          """.trimIndent()
          else -> """
            {
              "type": "FeatureCollection",
              "features": [
                {
                  "type": "Feature",
                  "properties": {
                    "place_id": "p_call_$callCount",
                    "name": "Cairo Cafe $callCount",
                    "city": "Cairo",
                    "country": "Egypt",
                    "country_code": "eg",
                    "lat": 30.0615,
                    "lon": 31.2211,
                    "categories": ["catering.cafe"]
                  }
                }
              ]
            }
          """.trimIndent()
        }
        Response.Builder()
          .request(chain.request())
          .protocol(Protocol.HTTP_1_1)
          .code(200)
          .message("OK")
          .body(body.toResponseBody("application/json".toMediaType()))
          .build()
      }
      .build()

    val provider = GeoapifyRestaurantSearchProvider(
      apiKeyProvider = { "test-key" },
      httpClient = client
    )

    val zamalek = provider.forwardGeocodeArea("Zamalek, Cairo", "en")
    assertNotNull(zamalek)
    assertEquals(30.0609, zamalek!!.latitude, 0.0001)
    assertTrue(requestedUrls.last().contains("countrycode:eg"))
    assertTrue(requestedUrls.last().contains("rect:24.6,21.9,37.0,31.8"))

    val first = provider.searchNearby(30.0609, 31.2197, 5.0, "en", forceRefresh = false)
      as RestaurantProviderResult.Success
    assertTrue(requestedUrls.last().contains("countrycode:eg"))
    val cached = provider.searchNearby(30.0609, 31.2197, 5.0, "en", forceRefresh = false)
      as RestaurantProviderResult.Success
    val refreshed = provider.searchNearby(30.0609, 31.2197, 5.0, "en", forceRefresh = true)
      as RestaurantProviderResult.Success

    assertEquals(first.restaurants.first().id, cached.restaurants.first().id)
    assertFalse(first.restaurants.first().id == refreshed.restaurants.first().id)
  }

  @Test
  fun `Geoapify provider handles missing API key and HTTP 429 quota exceeded`() = runTest {
    val missingProvider = GeoapifyRestaurantSearchProvider(
      apiKeyProvider = { GeoapifyRestaurantSearchProvider.PLACEHOLDER_KEY }
    )
    assertFalse(missingProvider.hasConfiguredKey())
    val missingRes = missingProvider.searchNearby(30.2286, 31.4799, 5.0, "en")
    assertTrue(missingRes is RestaurantProviderResult.MissingApiKey)

    val quotaClient = OkHttpClient.Builder()
      .addInterceptor { chain ->
        Response.Builder()
          .request(chain.request())
          .protocol(Protocol.HTTP_1_1)
          .code(429)
          .message("Too Many Requests")
          .body("""{"message":"Daily limit exceeded"}""".toResponseBody("application/json".toMediaType()))
          .build()
      }
      .build()
    val quotaProvider = GeoapifyRestaurantSearchProvider(
      apiKeyProvider = { "test-key-value" },
      httpClient = quotaClient
    )
    assertTrue(quotaProvider.hasConfiguredKey())
    val quotaRes = quotaProvider.searchNearby(30.2286, 31.4799, 5.0, "en")
    assertTrue(quotaRes is RestaurantProviderResult.QuotaExceeded)
  }
}
