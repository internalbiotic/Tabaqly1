package com.example.ui.components

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.text.TextPaint
import android.text.TextUtils
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.LocationOn
import androidx.compose.material.icons.outlined.MyLocation
import androidx.compose.material.icons.outlined.Remove
import androidx.compose.foundation.BorderStroke
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.R
import okhttp3.OkHttpClient
import org.maplibre.android.MapLibre
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style
import org.maplibre.android.module.http.HttpRequestUtil
import org.maplibre.android.style.expressions.Expression
import org.maplibre.android.style.layers.Property
import org.maplibre.android.style.layers.PropertyFactory
import org.maplibre.android.style.layers.SymbolLayer
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.geojson.Feature
import org.maplibre.geojson.FeatureCollection
import org.maplibre.geojson.Point
import java.util.concurrent.TimeUnit
import kotlin.math.roundToInt

/**
 * Pure map-display pin model, completely decoupled from restaurant repositories
 * and domain schemas so the underlying restaurant source can be swapped anytime.
 */
data class OsmMapPin(
    val id: String,
    val label: String,
    val subtitle: String,
    val latitude: Double,
    val longitude: Double,
    val isDemoPin: Boolean = true
)

/**
 * Abstracted raster tile provider settings so switching from OpenStreetMap's public
 * tile server to a hosted or self-hosted tile provider only requires updating this config.
 */
data class OsmTileConfig(
    val tileUrlTemplate: String = "https://tile.openstreetmap.org/{z}/{x}/{y}.png",
    val attribution: String = "© OpenStreetMap contributors",
    val tileSize: Int = 256,
    val maxZoom: Int = 19
) {
    fun buildStyleJson(): String = """
        {
          "version": 8,
          "sources": {
            "osm-raster-source": {
              "type": "raster",
              "tiles": ["$tileUrlTemplate"],
              "tileSize": $tileSize,
              "maxzoom": $maxZoom,
              "attribution": "$attribution"
            }
          },
          "layers": [
            {
              "id": "osm-raster-layer",
              "type": "raster",
              "source": "osm-raster-source",
              "minzoom": 0,
              "maxzoom": 22
            }
          ]
        }
    """.trimIndent()
}

private object MapLibreInitHelper {
    @Volatile
    private var initialized = false

    fun ensureInitialized(context: Context) {
        if (!initialized) {
            synchronized(this) {
                if (!initialized) {
                    val client = OkHttpClient.Builder()
                        .connectTimeout(12, TimeUnit.SECONDS)
                        .readTimeout(15, TimeUnit.SECONDS)
                        .addInterceptor { chain ->
                            val req = chain.request().newBuilder()
                                .header("User-Agent", "TabaqlyAndroidPrototype/1.0 (MapLibre OpenStreetMap Demo)")
                                .build()
                            chain.proceed(req)
                        }
                        .build()
                    HttpRequestUtil.setOkHttpClient(client)
                    MapLibre.getInstance(context.applicationContext)
                    initialized = true
                }
            }
        }
    }
}

private const val DEMO_PINS_SOURCE_ID = "tabaqly-demo-pins-source"
private const val DEMO_PINS_LAYER_ID = "tabaqly-demo-pins-layer"
private const val CENTER_PIN_SOURCE_ID = "tabaqly-search-center-source"
private const val CENTER_PIN_LAYER_ID = "tabaqly-search-center-layer"
private const val CENTER_ICON_ID = "tabaqly_search_center_icon"
private const val PROP_PIN_ID = "pin_id"
private const val PROP_ICON_ID = "icon_id"

fun zoomForRadiusKm(radiusKm: Double): Double = when {
    radiusKm <= 5.5 -> 13.2
    radiusKm <= 10.5 -> 12.2
    radiusKm <= 20.5 -> 11.1
    radiusKm <= 35.5 -> 10.2
    else -> 9.5
}

@Composable
fun TabaqlyOsmMap(
    pins: List<OsmMapPin>,
    selectedPinId: String?,
    centerLat: Double,
    centerLng: Double,
    radiusKm: Double = 5.0,
    isDemoMode: Boolean = false,
    usesGeoapifyAttribution: Boolean = false,
    isArabic: Boolean,
    onSelectPin: (String) -> Unit,
    modifier: Modifier = Modifier,
    tileConfig: OsmTileConfig = OsmTileConfig()
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val safePins = remember(pins) {
        pins.filter {
            it.latitude.isFinite() && it.longitude.isFinite() &&
                it.latitude in -90.0..90.0 && it.longitude in -180.0..180.0 &&
                !(it.latitude == 0.0 && it.longitude == 0.0)
        }
    }
    val currentPins by rememberUpdatedState(safePins)
    val currentSelectedId by rememberUpdatedState(selectedPinId)
    val currentCenterLat by rememberUpdatedState(centerLat)
    val currentCenterLng by rememberUpdatedState(centerLng)
    val currentRadiusKm by rememberUpdatedState(radiusKm)
    val currentOnSelect by rememberUpdatedState(onSelectPin)

    MapLibreInitHelper.ensureInitialized(context)

    val mapView = remember {
        MapView(context).apply {
            onCreate(null)
        }
    }

    var mapLibreMap by remember { mutableStateOf<MapLibreMap?>(null) }
    var loadedStyle by remember { mutableStateOf<Style?>(null) }
    var mapLoadWarning by remember { mutableStateOf(false) }

    // High-contrast pin colors so white label text stays crisp on the map
    val unselectedPinArgb = Color(0xFF374151).toArgb()
    val selectedPinArgb = Color(0xFF2563EB).toArgb()
    val demoPrefix = stringResource(R.string.map_demo_pin_prefix)

    DisposableEffect(lifecycleOwner, mapView) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> mapView.onStart()
                Lifecycle.Event.ON_RESUME -> mapView.onResume()
                Lifecycle.Event.ON_PAUSE -> mapView.onPause()
                Lifecycle.Event.ON_STOP -> mapView.onStop()
                Lifecycle.Event.ON_DESTROY -> mapView.onDestroy()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            mapView.onDestroy()
        }
    }

    // Update marker GeoJSON + center marker + bitmaps whenever filtered pins, center, or selection changes
    LaunchedEffect(safePins, selectedPinId, centerLat, centerLng, loadedStyle, isArabic) {
        val style = loadedStyle ?: return@LaunchedEffect
        updateSearchCenterLayer(
            context = context,
            style = style,
            centerLat = centerLat,
            centerLng = centerLng
        )
        updatePinLayer(
            context = context,
            style = style,
            pins = safePins,
            selectedPinId = selectedPinId,
            demoPrefix = demoPrefix,
            primaryColorArgb = unselectedPinArgb,
            selectedColorArgb = selectedPinArgb
        )
    }

    // Recenter camera smoothly when area search / device location / radius changes
    LaunchedEffect(centerLat, centerLng, radiusKm, mapLibreMap) {
        val map = mapLibreMap ?: return@LaunchedEffect
        map.animateCamera(
            CameraUpdateFactory.newLatLngZoom(LatLng(centerLat, centerLng), zoomForRadiusKm(radiusKm)),
            650
        )
    }

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(22.dp))
            .testTag("maplibre_osm_container")
    ) {
        AndroidView(
            factory = {
                mapView.addOnDidFailLoadingMapListener {
                    mapLoadWarning = true
                }
                mapView.getMapAsync { map ->
                    mapLibreMap = map
                    map.uiSettings.apply {
                        isAttributionEnabled = false // Rendered explicitly in Compose so "© OpenStreetMap contributors" stays legible & localized
                        isLogoEnabled = false
                        isCompassEnabled = true
                        isTiltGesturesEnabled = false
                    }
                    map.moveCamera(
                        CameraUpdateFactory.newLatLngZoom(
                            LatLng(currentCenterLat, currentCenterLng),
                            zoomForRadiusKm(currentRadiusKm)
                        )
                    )
                    map.setStyle(Style.Builder().fromJson(tileConfig.buildStyleJson())) { style ->
                        mapLoadWarning = false
                        loadedStyle = style
                        updateSearchCenterLayer(
                            context = context,
                            style = style,
                            centerLat = currentCenterLat,
                            centerLng = currentCenterLng
                        )
                        updatePinLayer(
                            context = context,
                            style = style,
                            pins = currentPins,
                            selectedPinId = currentSelectedId,
                            demoPrefix = demoPrefix,
                            primaryColorArgb = unselectedPinArgb,
                            selectedColorArgb = selectedPinArgb
                        )
                    }

                    map.addOnMapClickListener { point ->
                        val screenPoint = map.projection.toScreenLocation(point)
                        val touchPadPx = 42f * context.resources.displayMetrics.density
                        val hitBox = RectF(
                            screenPoint.x - touchPadPx,
                            screenPoint.y - touchPadPx,
                            screenPoint.x + touchPadPx,
                            screenPoint.y + touchPadPx
                        )
                        val features = map.queryRenderedFeatures(hitBox, DEMO_PINS_LAYER_ID)
                        val tappedId = features.firstOrNull()?.getStringProperty(PROP_PIN_ID)
                        if (!tappedId.isNullOrBlank()) {
                            currentOnSelect(tappedId)
                            true
                        } else {
                            false
                        }
                    }
                }
                mapView
            },
            modifier = Modifier.fillMaxSize()
        )

        // Top-start clearly labeled Demo Pins badge
        Surface(
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(10.dp),
            shape = RoundedCornerShape(12.dp),
            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.95f),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Icon(
                    imageVector = Icons.Outlined.LocationOn,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.tertiary,
                    modifier = Modifier.size(15.dp)
                )
                Text(
                    text = stringResource(
                        if (isDemoMode || safePins.any { it.isDemoPin }) {
                            R.string.map_demo_pins_badge
                        } else {
                            R.string.map_live_pins_badge
                        }
                    ),
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
        }

        // Top-end Zoom & Recenter controls (48dp touch targets)
        Surface(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(10.dp),
            shape = RoundedCornerShape(14.dp),
            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.95f),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
        ) {
            Column {
                IconButton(
                    onClick = {
                        mapLibreMap?.let { map ->
                            val currentZoom = map.cameraPosition.zoom
                            map.animateCamera(CameraUpdateFactory.zoomTo((currentZoom + 1.2).coerceAtMost(18.0)))
                        }
                    },
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("map_zoom_in")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Add,
                        contentDescription = stringResource(R.string.map_zoom_in_cd),
                        tint = MaterialTheme.colorScheme.onSurface
                    )
                }
                IconButton(
                    onClick = {
                        mapLibreMap?.let { map ->
                            val currentZoom = map.cameraPosition.zoom
                            map.animateCamera(CameraUpdateFactory.zoomTo((currentZoom - 1.2).coerceAtLeast(5.0)))
                        }
                    },
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("map_zoom_out")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Remove,
                        contentDescription = stringResource(R.string.map_zoom_out_cd),
                        tint = MaterialTheme.colorScheme.onSurface
                    )
                }
                IconButton(
                    onClick = {
                        mapLibreMap?.animateCamera(
                            CameraUpdateFactory.newLatLngZoom(
                                LatLng(centerLat, centerLng),
                                zoomForRadiusKm(radiusKm)
                            ),
                            500
                        )
                    },
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("map_recenter")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.MyLocation,
                        contentDescription = stringResource(R.string.map_recenter_cd),
                        tint = MaterialTheme.colorScheme.tertiary
                    )
                }
            }
        }

        // Optional offline tile load warning
        if (mapLoadWarning) {
            Surface(
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(horizontal = 24.dp),
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.95f),
                shadowElevation = 4.dp
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Info,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.tertiary,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = stringResource(R.string.map_tile_offline_notice),
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        }

        // Required OpenStreetMap (+ Geoapify when active) attribution overlay (bottom-end)
        Surface(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(10.dp)
                .testTag("osm_attribution_badge"),
            shape = RoundedCornerShape(10.dp),
            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.94f),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
        ) {
            Text(
                text = stringResource(
                    if (usesGeoapifyAttribution) {
                        R.string.geoapify_osm_attribution_text
                    } else {
                        R.string.osm_attribution_text
                    }
                ),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
            )
        }
    }
}

private fun updateSearchCenterLayer(
    context: Context,
    style: Style,
    centerLat: Double,
    centerLng: Double
) {
    if (!centerLat.isFinite() || !centerLng.isFinite()) return
    if (style.getImage(CENTER_ICON_ID) == null) {
        style.addImage(CENTER_ICON_ID, createSearchCenterBitmap(context))
    }
    val feature = Feature.fromGeometry(Point.fromLngLat(centerLng, centerLat))
    val collection = FeatureCollection.fromFeatures(arrayOf(feature))
    val existingSource = style.getSourceAs<GeoJsonSource>(CENTER_PIN_SOURCE_ID)
    if (existingSource != null) {
        existingSource.setGeoJson(collection)
    } else {
        style.addSource(GeoJsonSource(CENTER_PIN_SOURCE_ID, collection))
    }
    if (style.getLayer(CENTER_PIN_LAYER_ID) == null) {
        val layer = SymbolLayer(CENTER_PIN_LAYER_ID, CENTER_PIN_SOURCE_ID).withProperties(
            PropertyFactory.iconImage(CENTER_ICON_ID),
            PropertyFactory.iconAllowOverlap(true),
            PropertyFactory.iconIgnorePlacement(true),
            PropertyFactory.iconAnchor(Property.ICON_ANCHOR_CENTER)
        )
        style.addLayer(layer)
    }
}

private fun createSearchCenterBitmap(context: Context): Bitmap {
    val density = context.resources.displayMetrics.density
    val sizePx = (24f * density).roundToInt().coerceAtLeast(16)
    val bitmap = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    val cx = sizePx / 2f
    val cy = sizePx / 2f

    val haloPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = android.graphics.Color.argb(64, 37, 99, 235)
    }
    val whitePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = android.graphics.Color.WHITE
    }
    val corePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = android.graphics.Color.rgb(37, 99, 235)
    }

    canvas.drawCircle(cx, cy, sizePx * 0.48f, haloPaint)
    canvas.drawCircle(cx, cy, sizePx * 0.30f, whitePaint)
    canvas.drawCircle(cx, cy, sizePx * 0.21f, corePaint)
    return bitmap
}

private fun updatePinLayer(
    context: Context,
    style: Style,
    pins: List<OsmMapPin>,
    selectedPinId: String?,
    demoPrefix: String,
    primaryColorArgb: Int,
    selectedColorArgb: Int
) {
    val features = pins.map { pin ->
        val isSelected = pin.id == selectedPinId
        val iconId = "tabaqly_pin_${pin.id}_${if (isSelected) "sel" else "std"}"
        val bitmap = createDemoPinBitmap(
            context = context,
            label = if (pin.isDemoPin) "$demoPrefix · ${pin.label}" else pin.label,
            backgroundColorArgb = if (isSelected) selectedColorArgb else primaryColorArgb,
            isSelected = isSelected
        )
        style.addImage(iconId, bitmap)
        Feature.fromGeometry(Point.fromLngLat(pin.longitude, pin.latitude)).apply {
            addStringProperty(PROP_PIN_ID, pin.id)
            addStringProperty(PROP_ICON_ID, iconId)
        }
    }

    val featureCollection = FeatureCollection.fromFeatures(features)
    val existingSource = style.getSourceAs<GeoJsonSource>(DEMO_PINS_SOURCE_ID)
    if (existingSource != null) {
        existingSource.setGeoJson(featureCollection)
    } else {
        style.addSource(GeoJsonSource(DEMO_PINS_SOURCE_ID, featureCollection))
    }

    if (style.getLayer(DEMO_PINS_LAYER_ID) == null) {
        val symbolLayer = SymbolLayer(DEMO_PINS_LAYER_ID, DEMO_PINS_SOURCE_ID).withProperties(
            PropertyFactory.iconImage(Expression.get(PROP_ICON_ID)),
            PropertyFactory.iconAllowOverlap(true),
            PropertyFactory.iconIgnorePlacement(true),
            PropertyFactory.iconAnchor(Property.ICON_ANCHOR_BOTTOM)
        )
        style.addLayer(symbolLayer)
    }
}

private fun createDemoPinBitmap(
    context: Context,
    label: String,
    backgroundColorArgb: Int,
    isSelected: Boolean
): Bitmap {
    val density = context.resources.displayMetrics.density
    val textPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.White.toArgb()
        textSize = (if (isSelected) 12.5f else 11.5f) * density
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
    }

    val maxTextWidth = 155f * density
    val ellipsized = TextUtils.ellipsize(label, textPaint, maxTextWidth, TextUtils.TruncateAt.END).toString()
    val textWidth = textPaint.measureText(ellipsized)
    val horizontalPad = 10f * density
    val pillWidth = (textWidth + horizontalPad * 2).coerceAtLeast(52f * density)
    val pillHeight = 26f * density
    val stemHeight = 8f * density
    val borderStroke = 2f * density

    val bmpWidth = (pillWidth + borderStroke * 2).roundToInt().coerceAtLeast(1)
    val bmpHeight = (pillHeight + stemHeight + borderStroke * 2).roundToInt().coerceAtLeast(1)
    val bitmap = Bitmap.createBitmap(bmpWidth, bmpHeight, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)

    val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = backgroundColorArgb
    }
    val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = borderStroke
        color = Color.White.toArgb()
    }

    val rect = RectF(
        borderStroke,
        borderStroke,
        borderStroke + pillWidth,
        borderStroke + pillHeight
    )
    val radius = pillHeight / 2f
    canvas.drawRoundRect(rect, radius, radius, fillPaint)
    canvas.drawRoundRect(rect, radius, radius, borderPaint)

    // Bottom pointer triangle
    val centerX = borderStroke + pillWidth / 2f
    val pointerPath = Path().apply {
        moveTo(centerX - 6f * density, rect.bottom - 1f)
        lineTo(centerX, rect.bottom + stemHeight)
        lineTo(centerX + 6f * density, rect.bottom - 1f)
        close()
    }
    canvas.drawPath(pointerPath, fillPaint)

    val fontMetrics = textPaint.fontMetrics
    val textBaseline = rect.centerY() - (fontMetrics.ascent + fontMetrics.descent) / 2f
    canvas.drawText(ellipsized, centerX - textWidth / 2f, textBaseline, textPaint)

    return bitmap
}
