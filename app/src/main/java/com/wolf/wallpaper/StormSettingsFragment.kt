package com.wolf.wallpaper

import android.content.Context
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.LinearGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.os.PowerManager
import android.os.Handler
import android.os.Looper
import android.text.Html
import android.util.LruCache
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.AutoCompleteTextView
import android.widget.Button
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import com.google.android.material.card.MaterialCardView
import com.google.android.material.materialswitch.MaterialSwitch
import com.wolf.wallpaper.core.ConfigManager
import com.wolf.wallpaper.core.CustomColor
import com.wolf.wallpaper.core.DevicePerformance
import com.wolf.wallpaper.core.StormLimits
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.Executors

class StormSettingsFragment : Fragment() {

    private lateinit var configManager: ConfigManager
    private val backgroundBitmapCache = object : LruCache<String, Bitmap>(
        (Runtime.getRuntime().maxMemory() / 1024 / 16).toInt().coerceIn(2048, 8192)
    ) {
        override fun sizeOf(key: String, value: Bitmap): Int =
            (value.allocationByteCount / 1024).coerceAtLeast(1)
    }
    private val bgSaveExecutor = Executors.newSingleThreadExecutor()
    private val mainHandler = Handler(Looper.getMainLooper())
    private var prefsRefreshPending = false

    // The previews are small dark screens in both themes, so white rain and lightning stay visible
    private val previewContext: Context by lazy {
        val config = Configuration(resources.configuration)
        config.uiMode = (config.uiMode and Configuration.UI_MODE_NIGHT_MASK.inv()) or Configuration.UI_MODE_NIGHT_YES
        requireContext().createConfigurationContext(config)
    }
    private val prefsChangeListener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, _ ->
        val currentView = view ?: return@OnSharedPreferenceChangeListener
        if (prefsRefreshPending) return@OnSharedPreferenceChangeListener
        prefsRefreshPending = true
        currentView.post {
            prefsRefreshPending = false
            if (!isAdded || view == null) return@post
            bindQuickSyncedControls(currentView)
            refreshStormCardPreviews(currentView)
            updateSummaries(currentView)
        }
    }

    // The phone was measured: offer only what it can draw
    private val tierListener: () -> Unit = {
        mainHandler.post {
            val currentView = view
            if (isAdded && currentView != null) {
                bindQuickSyncedControls(currentView)
                bindFrameRate(currentView)
                refreshStormCardPreviews(currentView)
                updateSummaries(currentView)
            }
        }
    }

    private val pickImageLauncher = registerForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.GetContent()
    ) { uri: android.net.Uri? ->
        if (uri != null) {
            saveCustomBackground(uri)
        }
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View? {
        return inflater.inflate(R.layout.fragment_storm_settings, container, false)
    }

    override fun onDestroyView() {
        super.onDestroyView()
        DevicePerformance.removeListener(tierListener)
        context?.getSharedPreferences(ConfigManager.PREFS_NAME, Context.MODE_PRIVATE)
            ?.unregisterOnSharedPreferenceChangeListener(prefsChangeListener)
        backgroundBitmapCache.evictAll()
    }

    override fun onDestroy() {
        super.onDestroy()
        bgSaveExecutor.shutdownNow()
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        configManager = (requireActivity() as WallpaperSettingsActivity).configManager

        // 1. Setup Accordions
        SettingsAccordionHelper.setupAccordionGroup(
            view,
            SettingsAccordionHelper.AccordionSpec(R.id.headerCloudsWind, R.id.contentCloudsWind, R.id.dividerCloudsWind, R.id.arrowCloudsWind),
            SettingsAccordionHelper.AccordionSpec(R.id.headerRain, R.id.contentRain, R.id.dividerRain, R.id.arrowRain),
            SettingsAccordionHelper.AccordionSpec(R.id.headerLightning, R.id.contentLightning, R.id.dividerLightning, R.id.arrowLightning),
            SettingsAccordionHelper.AccordionSpec(R.id.headerBackground, R.id.contentBackground, R.id.dividerBackground, R.id.arrowBackground),
            SettingsAccordionHelper.AccordionSpec(R.id.headerPerformance, R.id.contentPerformance, R.id.dividerPerformance, R.id.arrowPerformance)
        )

        // 2. Setup Nubes y Viento Controls
        bindQuickSyncedControls(view)

        val cloudDynamicsOptions = resources.getStringArray(R.array.cloud_dynamics_options)
        val cloudDynamicsValues = intArrayOf(0, 25, 50, 75, 100)
        val initialCloudDynamicsIndex = SettingsCardSelectorHelper.closestValueIndex(cloudDynamicsValues, configManager.getCloudDynamicsSpeed())
        setupDropdown(view, R.id.spinnerCloudDynamicsSpeed, cloudDynamicsOptions, initialCloudDynamicsIndex) { position ->
            configManager.setCloudDynamicsSpeed(cloudDynamicsValues[position])
            updateSummaries(view)
        }

        val dropletsSizeOptions = resources.getStringArray(R.array.droplets_size_options)
        val dropletsSizeValues = intArrayOf(10, 55, 100, 150, 200)
        val initialDropletsSizeIndex = SettingsCardSelectorHelper.closestValueIndex(dropletsSizeValues, configManager.getScreenDropletsSize())
        setupDropdown(view, R.id.spinnerScreenDropletsSize, dropletsSizeOptions, initialDropletsSizeIndex) { position ->
            configManager.setScreenDropletsSize(dropletsSizeValues[position])
            updateSummaries(view)
        }

        val lightningDurationOptions = resources.getStringArray(R.array.lightning_duration_options)
        val lightningDurationValues = intArrayOf(0, 25, 50, 75, 100)
        val initialLightningDurationIndex = SettingsCardSelectorHelper.closestValueIndex(lightningDurationValues, configManager.getLightningDuration())
        setupDropdown(view, R.id.spinnerLightningDuration, lightningDurationOptions, initialLightningDurationIndex) { position ->
            configManager.setLightningDuration(lightningDurationValues[position])
            updateSummaries(view)
        }

        bindBackgroundMode(view)

        view.findViewById<Button>(R.id.btnSelectCustomBg)?.setOnClickListener {
            pickImageLauncher.launch("image/*")
        }

        bindFrameRate(view)
        view.findViewById<TextView>(R.id.tvPowerSaveNotice)?.visibility =
            if (isPowerSaveMode()) View.VISIBLE else View.GONE

        updateCustomBackgroundViewsVisibility(view, configManager.getBackgroundIndex())
        refreshStormCardPreviews(view)
        updateSummaries(view)

        requireContext().getSharedPreferences(ConfigManager.PREFS_NAME, Context.MODE_PRIVATE)
            .registerOnSharedPreferenceChangeListener(prefsChangeListener)
        DevicePerformance.addListener(tierListener)
    }

    private fun bindBackgroundMode(view: View) {
        val container = view.findViewById<LinearLayout>(R.id.spinnerBackgroundMode) ?: return
        val selector = SettingsCardSelectorHelper.populate(
            context = requireContext(),
            container = container,
            options = resources.getStringArray(R.array.background_modes),
            selectedIndex = configManager.getBackgroundIndex(),
            widePreview = true,
            previewFactory = { index ->
                ImageView(requireContext()).also { if (index != CUSTOM_BACKGROUND_INDEX) loadBackgroundPreview(it, index) }
            }
        ) { position ->
            configManager.setBackgroundIndex(position)
            updateCustomBackgroundViewsVisibility(view, position)
            updateSummaries(view)
        }
        // The photo can change while its card stays the same
        (selector.previews[CUSTOM_BACKGROUND_INDEX] as ImageView).let { loadBackgroundPreview(it, CUSTOM_BACKGROUND_INDEX) }
    }

    private fun offeredFps(): List<Int> = ConfigManager.FPS_OPTIONS.filter { it <= DevicePerformance.spec.maxFps }

    // Frame rate capped at 60 FPS, or less on slower phones; battery saver forces 30 FPS.
    private fun bindFrameRate(view: View) {
        val names = resources.getStringArray(R.array.frame_rate_options)
        val values = offeredFps()
        val options = values.map { names[ConfigManager.FPS_OPTIONS.indexOf(it)] }.toTypedArray()
        setupDropdown(view, R.id.spinnerFrameRate, options, values.indexOf(configManager.getTargetFps())) { position ->
            configManager.setTargetFps(values[position])
            updateSummaries(view)
        }
    }

    /**
     * Binds/refreshes all controls that can be modified from the Quick Config panel
     * (QuickConfigManager profiles and quick toggles) so the detailed section stays in sync.
     */
    private fun bindQuickSyncedControls(view: View) {
        val cloudCounts = intArrayOf(0, 1, 2, 4, 6, 8, 10)
        val offeredClouds = cloudCounts.count { it <= configManager.getMaxClouds() }
        val cloudOptions = resources.getStringArray(R.array.cloud_options).copyOf(offeredClouds).requireNoNulls()
        val initialCloudIndex = getClosestCloudOptionIndex(configManager.getCloudDensity())


        setupDropdown(view, R.id.spinnerCloudDensity, cloudOptions, initialCloudIndex) { position ->
            val count = cloudCounts[position]
            configManager.setCloudDensity(count)
            updateSummaries(view)
        }

        val rowWindLines = view.findViewById<View>(R.id.rowWindLines)
        val switchWindLines = view.findViewById<MaterialSwitch>(R.id.switchWindLines)
        val statusWindLines = view.findViewById<TextView>(R.id.statusWindLines)
        val iconWindLines = view.findViewById<ImageView>(R.id.iconWindLines)
        val cardIconWindLines = view.findViewById<com.google.android.material.card.MaterialCardView>(R.id.cardIconWindLines)
        val layoutWindLinesIntensity = view.findViewById<View>(R.id.layoutWindLinesIntensity)
        if (rowWindLines != null || switchWindLines != null) {
            val isEnabled = configManager.isWindLinesEnabled()
            layoutWindLinesIntensity?.visibility = if (isEnabled) View.VISIBLE else View.GONE
            SettingsSwitchHelper.bind(
                row = rowWindLines ?: switchWindLines!!,
                switch = switchWindLines,
                isChecked = isEnabled,
                statusView = statusWindLines,
                iconView = iconWindLines,
                iconCard = cardIconWindLines
            ) { isChecked ->
                configManager.setWindLinesEnabled(isChecked)
                layoutWindLinesIntensity?.visibility = if (isChecked) View.VISIBLE else View.GONE
                updateSummaries(view)
            }
        }

        val windLinesOptions = resources.getStringArray(R.array.wind_lines_options)
        val windLinesValues = intArrayOf(0, 25, 50, 75, 100)
        val initialWindLinesIndex = SettingsCardSelectorHelper.closestValueIndex(windLinesValues, configManager.getWindLinesIntensity())
        setupDropdown(view, R.id.spinnerWindLinesIntensity, windLinesOptions, initialWindLinesIndex) { position ->
            configManager.setWindLinesIntensity(windLinesValues[position])
            updateSummaries(view)
        }

        val rowScreenDroplets = view.findViewById<View>(R.id.rowScreenDroplets)
        val switchScreenDroplets = view.findViewById<MaterialSwitch>(R.id.switchScreenDroplets)
        val statusScreenDroplets = view.findViewById<TextView>(R.id.statusScreenDroplets)
        val iconScreenDroplets = view.findViewById<ImageView>(R.id.iconScreenDroplets)
        val cardIconScreenDroplets = view.findViewById<com.google.android.material.card.MaterialCardView>(R.id.cardIconScreenDroplets)
        val layoutScreenDropletsSize = view.findViewById<View>(R.id.layoutScreenDropletsSize)
        if (rowScreenDroplets != null || switchScreenDroplets != null) {
            val isEnabled = configManager.isScreenDropletsEnabled()
            layoutScreenDropletsSize?.visibility = if (isEnabled) View.VISIBLE else View.GONE
            SettingsSwitchHelper.bind(
                row = rowScreenDroplets ?: switchScreenDroplets!!,
                switch = switchScreenDroplets,
                isChecked = isEnabled,
                statusView = statusScreenDroplets,
                iconView = iconScreenDroplets,
                iconCard = cardIconScreenDroplets
            ) { isChecked ->
                configManager.setScreenDropletsEnabled(isChecked)
                layoutScreenDropletsSize?.visibility = if (isChecked) View.VISIBLE else View.GONE
                updateSummaries(view)
            }
        }

        val freqOptions = resources.getStringArray(R.array.frequency_options)
        val freqValues = intArrayOf(12, 31, 62, 87, 100)

        val initialLightningFreqIndex = getClosestFrequencyOptionIndex(configManager.getLightningFrequency())

        setupDropdown(view, R.id.spinnerLightningFrequency, freqOptions, initialLightningFreqIndex) { position ->
            val value = freqValues[position]
            configManager.setLightningFrequency(value)
            updateSummaries(view)
        }

        val initialCloudFlashIndex = getClosestFrequencyOptionIndex(configManager.getCloudFlashFrequency())

        setupDropdown(view, R.id.spinnerCloudFlashFrequency, freqOptions, initialCloudFlashIndex) { position ->
            val value = freqValues[position]
            configManager.setCloudFlashFrequency(value)
            updateSummaries(view)
        }

        val rowCloudFlash = view.findViewById<View>(R.id.rowCloudFlash)
        val switchCloudFlash = view.findViewById<MaterialSwitch>(R.id.switchCloudFlash)
        val statusCloudFlash = view.findViewById<TextView>(R.id.statusCloudFlash)
        val iconCloudFlash = view.findViewById<ImageView>(R.id.iconCloudFlash)
        val cardIconCloudFlash = view.findViewById<com.google.android.material.card.MaterialCardView>(R.id.cardIconCloudFlash)
        if (rowCloudFlash != null || switchCloudFlash != null) {
            SettingsSwitchHelper.bind(
                row = rowCloudFlash ?: switchCloudFlash!!,
                switch = switchCloudFlash,
                isChecked = configManager.isCloudFlashEnabled(),
                statusView = statusCloudFlash,
                iconView = iconCloudFlash,
                iconCard = cardIconCloudFlash
            ) { isChecked ->
                configManager.setCloudFlashEnabled(isChecked)
                updateSummaries(view)
            }
        }

        val rowLightningFlash = view.findViewById<View>(R.id.rowLightningFlash)
        val switchLightningFlash = view.findViewById<MaterialSwitch>(R.id.switchLightningFlash)
        val statusLightningFlash = view.findViewById<TextView>(R.id.statusLightningFlash)
        val iconLightningFlash = view.findViewById<ImageView>(R.id.iconLightningFlash)
        val cardIconLightningFlash = view.findViewById<com.google.android.material.card.MaterialCardView>(R.id.cardIconLightningFlash)
        if (rowLightningFlash != null || switchLightningFlash != null) {
            SettingsSwitchHelper.bind(
                row = rowLightningFlash ?: switchLightningFlash!!,
                switch = switchLightningFlash,
                isChecked = configManager.isLightningFlashEnabled(),
                statusView = statusLightningFlash,
                iconView = iconLightningFlash,
                iconCard = cardIconLightningFlash
            ) { isChecked ->
                configManager.setLightningFlashEnabled(isChecked)
                updateSummaries(view)
            }
        }

        val rowInteractiveLightning = view.findViewById<View>(R.id.rowInteractiveLightning)
        val switchInteractiveLightning = view.findViewById<MaterialSwitch>(R.id.switchInteractiveLightning)
        val statusInteractiveLightning = view.findViewById<TextView>(R.id.statusInteractiveLightning)
        val iconInteractiveLightning = view.findViewById<ImageView>(R.id.iconInteractiveLightning)
        val cardIconInteractiveLightning = view.findViewById<com.google.android.material.card.MaterialCardView>(R.id.cardIconInteractiveLightning)
        if (rowInteractiveLightning != null || switchInteractiveLightning != null) {
            SettingsSwitchHelper.bind(
                row = rowInteractiveLightning ?: switchInteractiveLightning!!,
                switch = switchInteractiveLightning,
                isChecked = configManager.isInteractiveLightningEnabled(),
                statusView = statusInteractiveLightning,
                iconView = iconInteractiveLightning,
                iconCard = cardIconInteractiveLightning
            ) { isChecked ->
                configManager.setInteractiveLightningEnabled(isChecked)
                updateSummaries(view)
            }
        }
    }

    private fun showHelpDialog() {
        SettingsBottomSheetHelper.showHelpSheet(requireContext(), isStorm = true) {
            (requireActivity() as? WallpaperSettingsActivity)?.startTutorial(0)
        }
    }

    private fun getClosestCloudOptionIndex(density: Int): Int {
        val targets = intArrayOf(0, 1, 2, 4, 6, 8, 10)
        val actualClouds = StormLimits.cloudCount(density)
        var closestIndex = 0
        var minDiff = Int.MAX_VALUE
        for (i in targets.indices) {
            val diff = kotlin.math.abs(actualClouds - targets[i])
            if (diff < minDiff) {
                minDiff = diff
                closestIndex = i
            }
        }
        return closestIndex
    }

    private fun getClosestFrequencyOptionIndex(value: Int): Int {
        return when {
            value <= 21 -> 0 // Muy raro (12)
            value <= 46 -> 1 // Raro (31)
            value <= 74 -> 2 // Medio (62)
            value <= 93 -> 3 // Frecuente (87)
            else -> 4        // Muy frecuente (100)
        }
    }

    private fun setupDropdown(parent: View, viewId: Int, options: Array<String>, initialIndex: Int, onSelected: (Int) -> Unit) {
        val view = parent.findViewById<View>(viewId)
        if (view is LinearLayout) {
            populateCardSelector(parent, view, options, initialIndex, onSelected)
        } else if (view is AutoCompleteTextView) {
            val adapter = ArrayAdapter(requireContext(), R.layout.spinner_dropdown_item, options)
            view.setAdapter(adapter)
            view.setText(options.getOrNull(initialIndex), false)
            view.setOnItemClickListener { _, _, position, _ ->
                onSelected(position)
                updateSummaries(parent)
            }
        }
    }

    private fun rainColorInt(value: Int): Int =
        if (CustomColor.isCustom(value)) opaque(CustomColor.rgb(value)) else Color.parseColor(rainColorHex(value))

    private fun lightningColorInt(value: Int): Int =
        if (CustomColor.isCustom(value)) opaque(CustomColor.rgb(value)) else Color.parseColor(lightningColorHex(value))

    private fun opaque(rgb: Int): Int = rgb or 0xFF000000.toInt()

    /** The stored custom color, or null when the choice is one of the listed colors. */
    private fun customRgb(value: Int): Int? = if (CustomColor.isCustom(value)) CustomColor.rgb(value) else null

    private fun rainColorHex(colorIndex: Int): String = when (colorIndex) {
        0 -> "#1E90FF"
        1 -> "#FFFFFF"
        2 -> "#FF3030"
        3 -> "#00FF7F"
        4 -> "#FFD700"
        5 -> "#8A2BE2"
        else -> "#1E90FF"
    }

    private fun lightningColorHex(colorIndex: Int): String = when (colorIndex) {
        0 -> "#FFFFFF"
        1 -> "#6699FF"
        2 -> "#FFE533"
        3 -> "#FF3333"
        4 -> "#33FF33"
        5 -> "#CC4DFF"
        6 -> "#FFE533"
        else -> "#FFFFFF"
    }

    /** Shows the thumbnail of a background, decoded off the main thread the first time. */
    private fun loadBackgroundPreview(preview: ImageView, optionIndex: Int) {
        val appContext = requireContext().applicationContext
        val photo = File(appContext.filesDir, "custom_background.png")
        if (optionIndex == CUSTOM_BACKGROUND_INDEX && !photo.exists()) {
            preview.scaleType = ImageView.ScaleType.CENTER
            preview.setImageResource(R.drawable.ic_background)
            return
        }
        val path = when (optionIndex) {
            0 -> "background/cloud_bg_01.jpg"
            1 -> "background/background.jpg"
            CUSTOM_BACKGROUND_INDEX -> photo.absolutePath
            else -> "background/background_0$optionIndex.webp"
        }
        val cacheKey = if (optionIndex == CUSTOM_BACKGROUND_INDEX) "${path}_${photo.lastModified()}" else path
        fun show(bitmap: Bitmap) {
            preview.scaleType = ImageView.ScaleType.CENTER_CROP
            preview.setImageBitmap(bitmap)
        }

        preview.tag = cacheKey
        backgroundBitmapCache.get(cacheKey)?.let { show(it); return }
        val width = 100.dpToPx()
        val height = 72.dpToPx()
        bgSaveExecutor.execute {
            val bitmap = loadThumbnailFromAsset(appContext, path, width, height) ?: return@execute
            mainHandler.post {
                if (view == null) return@post
                backgroundBitmapCache.put(cacheKey, bitmap)
                if (preview.tag == cacheKey) show(bitmap)
            }
        }
    }

    private fun populateCardSelector(parent: View, container: LinearLayout, options: Array<String>, initialIndex: Int, onSelected: (Int) -> Unit) {
        val activeRainColor = rainColorInt(configManager.getRainColorIndex())
        val activeLightningColor = lightningColorInt(configManager.getLightningColorIndex())
        val activeFlashColor = lightningColorInt(configManager.getCloudFlashColorIndex())
        val activeWindDir = configManager.getWindDirection()

        val selector = SettingsCardSelectorHelper.populate(
            context = requireContext(),
            container = container,
            options = options,
            selectedIndex = initialIndex,
            previewFactory = { index ->
                StormCardPreviewView(previewContext, container.id, index, activeRainColor, activeWindDir, activeLightningColor, activeFlashColor)
            }
        ) { position ->
            onSelected(position)
            updateSummaries(parent)
        }
        for (preview in selector.previews) {
            (preview as? StormCardPreviewView)?.updateConfig(activeRainColor, activeWindDir, activeLightningColor, activeFlashColor)
        }
    }

    private fun refreshStormCardPreviews(view: View) {
        val windDirections = resources.getStringArray(R.array.wind_directions)
        val initialWindDirIndex = if (configManager.getWindDirection() == 2) 1 else 0
        setupDropdown(view, R.id.spinnerWindDirection, windDirections, initialWindDirIndex) { position ->
            val dir = if (position == 1) 2 else 0
            configManager.setWindDirection(dir)
            refreshStormCardPreviews(view)
        }

        val windIntensities = resources.getStringArray(R.array.wind_intensities)
        val currentWindIntensity = configManager.getWindIntensity()
        val initialWindIntensityIndex = when (currentWindIntensity) {
            0 -> 0
            25 -> 1
            50 -> 2
            75 -> 3
            100 -> 4
            else -> {
                when {
                    currentWindIntensity < 12 -> 0
                    currentWindIntensity < 37 -> 1
                    currentWindIntensity < 62 -> 2
                    currentWindIntensity < 87 -> 3
                    else -> 4
                }
            }
        }
        setupDropdown(view, R.id.spinnerWindIntensity, windIntensities, initialWindIntensityIndex) { position ->
            val selectedIntensity = when (position) {
                0 -> 0
                1 -> 25
                2 -> 50
                3 -> 75
                4 -> 100
                else -> 50
            }
            configManager.setWindIntensity(selectedIntensity)
            refreshStormCardPreviews(view)
        }

        val rainIntensities = resources.getStringArray(R.array.rain_intensities)
            .copyOf(configManager.getMaxRainIntensity() / 25 + 1).requireNoNulls()
        val initialRainValue = configManager.getRainIntensity()
        val initialRainProgress = (initialRainValue / 25).coerceIn(0, 4)
        setupDropdown(view, R.id.spinnerRainIntensity, rainIntensities, initialRainProgress) { position ->
            configManager.setRainIntensity(position * 25)
        }

        val rainSpeeds = resources.getStringArray(R.array.rain_speeds)
        val currentSpeed = configManager.getRainSpeed()
        val initialSpeedIndex = when (currentSpeed) {
            0 -> 0
            25 -> 1
            50 -> 2
            else -> {
                when {
                    currentSpeed < 12 -> 0
                    currentSpeed < 37 -> 1
                    else -> 2
                }
            }
        }
        setupDropdown(view, R.id.spinnerRainSpeed, rainSpeeds, initialSpeedIndex) { position ->
            val selectedSpeed = when (position) {
                0 -> 0
                1 -> 25
                2 -> 50
                else -> 25
            }
            configManager.setRainSpeed(selectedSpeed)
            refreshStormCardPreviews(view)
        }

        val rainSpawnModes = resources.getStringArray(R.array.rain_spawn_modes)
        setupDropdown(view, R.id.spinnerRainSpawnMode, rainSpawnModes, configManager.getRainSpawnMode()) { position ->
            configManager.setRainSpawnMode(position)
        }

        val lightningSpawnModes = resources.getStringArray(R.array.lightning_spawn_modes)
        setupDropdown(view, R.id.spinnerLightningSpawnMode, lightningSpawnModes, configManager.getLightningSpawnMode()) { position ->
            configManager.setLightningSpawnMode(position)
        }

        setupColorPickerRows(view)

        updateControlsLockState(view, configManager.isStormVariableEnabled())
    }

    private fun saveCustomBackground(uri: android.net.Uri) {
        val appContext = context?.applicationContext ?: return
        bgSaveExecutor.execute {
            var bitmap: Bitmap? = null
            try {
                // 1. Get EXIF orientation
                var orientation = android.media.ExifInterface.ORIENTATION_NORMAL
                try {
                    appContext.contentResolver.openInputStream(uri)?.use { stream ->
                        val exif = android.media.ExifInterface(stream)
                        orientation = exif.getAttributeInt(
                            android.media.ExifInterface.TAG_ORIENTATION,
                            android.media.ExifInterface.ORIENTATION_NORMAL
                        )
                    }
                } catch (e: Exception) {
                    e.printStackTrace()
                }

                // 2. Determine scale/sample size against the largest dimension to avoid OOM
                val boundsOpts = BitmapFactory.Options().apply {
                    inJustDecodeBounds = true
                    inScaled = false
                }
                appContext.contentResolver.openInputStream(uri)?.use { stream ->
                    BitmapFactory.decodeStream(stream, null, boundsOpts)
                }
                val origW = boundsOpts.outWidth
                val origH = boundsOpts.outHeight
                if (origW <= 0 || origH <= 0) return@execute

                val maxSize = 2048
                val maxOrigDim = maxOf(origW, origH)
                var sampleSize = 1
                while (maxOrigDim / (sampleSize * 2) >= maxSize) {
                    sampleSize *= 2
                }

                val decodeOpts = BitmapFactory.Options().apply {
                    inScaled = false
                    inSampleSize = sampleSize
                }

                // 3. Decode the bitmap safely (with one OOM retry at double sampleSize)
                bitmap = try {
                    appContext.contentResolver.openInputStream(uri)?.use { stream ->
                        BitmapFactory.decodeStream(stream, null, decodeOpts)
                    }
                } catch (oom: OutOfMemoryError) {
                    decodeOpts.inSampleSize = sampleSize * 2
                    appContext.contentResolver.openInputStream(uri)?.use { stream ->
                        BitmapFactory.decodeStream(stream, null, decodeOpts)
                    }
                } ?: return@execute

                // 4. Scale exactly to maxSize if it's still larger on either dimension
                val currentBmp = bitmap!!
                val maxDim = maxOf(currentBmp.width, currentBmp.height)
                if (maxDim > maxSize) {
                    val scale = maxSize.toFloat() / maxDim
                    val newW = (currentBmp.width * scale).toInt().coerceAtLeast(1)
                    val newH = (currentBmp.height * scale).toInt().coerceAtLeast(1)
                    val scaled = Bitmap.createScaledBitmap(currentBmp, newW, newH, true)
                    if (scaled != currentBmp) {
                        currentBmp.recycle()
                        bitmap = scaled
                    }
                }

                // 5. Rotate based on EXIF orientation
                val rotationDegrees = when (orientation) {
                    android.media.ExifInterface.ORIENTATION_ROTATE_90 -> 90
                    android.media.ExifInterface.ORIENTATION_ROTATE_180 -> 180
                    android.media.ExifInterface.ORIENTATION_ROTATE_270 -> 270
                    else -> 0
                }

                if (rotationDegrees != 0) {
                    val preRotate = bitmap!!
                    val matrix = android.graphics.Matrix().apply { postRotate(rotationDegrees.toFloat()) }
                    val rotatedBitmap = Bitmap.createBitmap(preRotate, 0, 0, preRotate.width, preRotate.height, matrix, true)
                    if (rotatedBitmap != preRotate) {
                        preRotate.recycle()
                        bitmap = rotatedBitmap
                    }
                }

                // 6. Save atomically as PNG to internal storage
                val tempFile = File(appContext.filesDir, "custom_background.png.tmp")
                val outputFile = File(appContext.filesDir, "custom_background.png")
                FileOutputStream(tempFile).use { output ->
                    bitmap!!.compress(Bitmap.CompressFormat.PNG, 90, output)
                }
                if (outputFile.exists()) {
                    outputFile.delete()
                }
                tempFile.renameTo(outputFile)

                mainHandler.post {
                    if (!isAdded) return@post
                    configManager.bumpCustomBgVersion()
                    configManager.setBackgroundIndex(8)
                    view?.let {
                        updateCustomBackgroundViewsVisibility(it, 8)
                        bindBackgroundMode(it)
                        refreshStormCardPreviews(it)
                        updateSummaries(it)
                    }
                }
            } catch (e: Exception) {
                e.printStackTrace()
            } catch (e: OutOfMemoryError) {
                e.printStackTrace()
            } finally {
                bitmap?.let { if (!it.isRecycled) it.recycle() }
            }
        }
    }

    private fun updateCustomBackgroundViewsVisibility(parent: View, position: Int) {
        val isCustom = position == CUSTOM_BACKGROUND_INDEX
        val hasPhoto = File(requireContext().filesDir, "custom_background.png").exists()
        parent.findViewById<View>(R.id.btnSelectCustomBg)?.visibility = if (isCustom) View.VISIBLE else View.GONE
        // Only while there is no photo yet
        parent.findViewById<View>(R.id.tvCustomBgStatus)?.visibility =
            if (isCustom && !hasPhoto) View.VISIBLE else View.GONE
    }

    private fun updateSummaries(parent: View) {
        val summaryCloudsWind = parent.findViewById<TextView>(R.id.summaryCloudsWind) ?: return
        val summaryRain = parent.findViewById<TextView>(R.id.summaryRain) ?: return
        val summaryLightning = parent.findViewById<TextView>(R.id.summaryLightning) ?: return
        val summaryBackground = parent.findViewById<TextView>(R.id.summaryBackground) ?: return

        val accentColor = String.format(
            "#%06X",
            0xFFFFFF and ContextCompat.getColor(requireContext(), R.color.settings_accent_text)
        )

        // Preload arrays for summaries
        val freqOptions = resources.getStringArray(R.array.frequency_options)
        val rainColors = resources.getStringArray(R.array.rain_colors)
        val rainSpeeds = resources.getStringArray(R.array.rain_speeds)
        val backgroundModes = resources.getStringArray(R.array.background_modes)

        val density = configManager.getCloudDensity()
        val densityText = if (density <= 15) {
            when (density) {
                0 -> getString(R.string.summary_cloud_clear)
                1 -> getString(R.string.summary_cloud_one_cloud)
                else -> getString(R.string.summary_cloud_n_clouds, density)
            }
        } else {
            when {
                density <= 0 -> getString(R.string.summary_cloud_clear)
                density <= 25 -> getString(R.string.summary_cloud_few)
                density <= 50 -> getString(R.string.summary_cloud_cloudy)
                density <= 75 -> getString(R.string.summary_cloud_very_cloudy)
                else -> getString(R.string.summary_cloud_overcast)
            }
        }
        val windDir = when (configManager.getWindDirection()) {
            0 -> getString(R.string.summary_wind_left)
            2 -> getString(R.string.summary_wind_right)
            else -> getString(R.string.summary_wind_calm)
        }
        val windSpeed = configManager.getWindIntensity()
        val isVariable = configManager.isStormVariableEnabled()
        
        val windSpeedText = when (windSpeed) {
            0 -> getString(R.string.summary_wind_none)
            25 -> getString(R.string.summary_wind_slow)
            50 -> getString(R.string.summary_wind_medium)
            75 -> getString(R.string.summary_wind_fast)
            100 -> getString(R.string.summary_wind_very_fast)
            else -> {
                when {
                    windSpeed < 12 -> getString(R.string.summary_wind_none)
                    windSpeed < 37 -> getString(R.string.summary_wind_slow)
                    windSpeed < 62 -> getString(R.string.summary_wind_medium)
                    windSpeed < 87 -> getString(R.string.summary_wind_fast)
                    else -> getString(R.string.summary_wind_very_fast)
                }
            }
        }

        summaryCloudsWind.text = Html.fromHtml(
            if (isVariable) {
                getString(R.string.summary_clouds_wind_auto, accentColor)
            } else {
                getString(R.string.summary_clouds_wind_format, accentColor, densityText, windDir, windSpeedText)
            },
            Html.FROM_HTML_MODE_LEGACY
        )

        val rainIntensity = configManager.getRainIntensity()
        val rainText = when {
            rainIntensity <= 0 -> getString(R.string.summary_rain_none)
            rainIntensity <= 25 -> getString(R.string.summary_rain_drizzle)
            rainIntensity <= 50 -> getString(R.string.summary_rain_medium)
            rainIntensity <= 75 -> getString(R.string.summary_rain_heavy)
            else -> getString(R.string.summary_rain_torrential)
        }
        val rainColorValue = configManager.getRainColorIndex()
        val rainColorText = if (CustomColor.isCustom(rainColorValue)) {
            getString(R.string.color_custom)
        } else {
            rainColors.getOrNull(rainColorValue) ?: (rainColors.getOrNull(0) ?: "")
        }
        val rainSpeedVal = configManager.getRainSpeed()
        val rainSpeedIndex = when {
            rainSpeedVal < 12 -> 0
            rainSpeedVal < 37 -> 1
            else -> 2
        }
        val rainSpeedText = rainSpeeds.getOrNull(rainSpeedIndex) ?: ""

        val rainLabel = if (isVariable) getString(R.string.summary_active_cycle) else rainText
        val rainSpeedLabel = if (isVariable) getString(R.string.summary_active_cycle) else rainSpeedText

        summaryRain.text = Html.fromHtml(
            getString(R.string.summary_rain_format, accentColor, rainLabel, rainSpeedLabel, rainColorText),
            Html.FROM_HTML_MODE_LEGACY
        )

        val lightningFreq = configManager.getLightningFrequency()
        val lightningText = when {
            lightningFreq <= 21 -> freqOptions.getOrNull(0) ?: ""
            lightningFreq <= 46 -> freqOptions.getOrNull(1) ?: ""
            lightningFreq <= 74 -> freqOptions.getOrNull(2) ?: ""
            lightningFreq <= 93 -> freqOptions.getOrNull(3) ?: ""
            else -> freqOptions.getOrNull(4) ?: ""
        }
        val flashStatus = if (configManager.isCloudFlashEnabled()) {
            val cloudFreq = configManager.getCloudFlashFrequency()
            val cloudFreqText = when {
                cloudFreq <= 21 -> freqOptions.getOrNull(0) ?: ""
                cloudFreq <= 46 -> freqOptions.getOrNull(1) ?: ""
                cloudFreq <= 74 -> freqOptions.getOrNull(2) ?: ""
                cloudFreq <= 93 -> freqOptions.getOrNull(3) ?: ""
                else -> freqOptions.getOrNull(4) ?: ""
            }
            if (isVariable) getString(R.string.summary_active_cycle) else getString(R.string.summary_active_with_val, cloudFreqText)
        } else {
            getString(R.string.summary_inactive)
        }
        val lightningLabel = if (isVariable) getString(R.string.summary_active_cycle) else lightningText
        summaryLightning.text = Html.fromHtml(
            getString(R.string.summary_lightning_format, accentColor, lightningLabel, flashStatus),
            Html.FROM_HTML_MODE_LEGACY
        )

        val bgIndex = configManager.getBackgroundIndex()
        val bgText = backgroundModes.getOrNull(bgIndex) ?: ""
        summaryBackground.text = Html.fromHtml(
            getString(R.string.summary_background_format, accentColor, bgText),
            Html.FROM_HTML_MODE_LEGACY
        )

        parent.findViewById<TextView>(R.id.summaryPerformance)?.let { summaryPerformance ->
            val selectedFps = configManager.getTargetFps()
            val fpsText = if (isPowerSaveMode() && selectedFps > ConfigManager.POWER_SAVE_FPS) {
                getString(R.string.summary_fps_power_save)
            } else {
                resources.getStringArray(R.array.frame_rate_options)
                    .getOrNull(ConfigManager.FPS_OPTIONS.indexOf(selectedFps)) ?: ""
            }
            summaryPerformance.text = Html.fromHtml(
                getString(R.string.summary_performance_format, accentColor, fpsText),
                Html.FROM_HTML_MODE_LEGACY
            )
        }
    }

    private fun isPowerSaveMode(): Boolean =
        requireContext().getSystemService(PowerManager::class.java)?.isPowerSaveMode == true

    private fun setupColorPickerRows(view: View) {
        val rainColors = resources.getStringArray(R.array.rain_colors)
        val rainOptions = rainColors.mapIndexed { i, name ->
            val hex = rainColorHex(i)
            SettingsBottomSheetHelper.DynamicColorOption(
                name = name,
                colorInt = Color.parseColor(hex),
                isRainbow = false
            )
        }

        val lightningColors = resources.getStringArray(R.array.lightning_colors)
        val lightningOptions = lightningColors.mapIndexed { i, name ->
            val hex = lightningColorHex(i)
            SettingsBottomSheetHelper.DynamicColorOption(
                name = name,
                colorInt = Color.parseColor(hex),
                isRainbow = (i == 6)
            )
        }

        fun optionFor(
            value: Int,
            options: List<SettingsBottomSheetHelper.DynamicColorOption>
        ): SettingsBottomSheetHelper.DynamicColorOption =
            customRgb(value)?.let {
                SettingsBottomSheetHelper.DynamicColorOption(getString(R.string.color_custom), opaque(it))
            } ?: options[value.coerceIn(0, options.size - 1)]

        fun updateRainRow() {
            val opt = optionFor(configManager.getRainColorIndex(), rainOptions)
            view.findViewById<TextView>(R.id.textViewRainColorValue)?.text = opt.name
            view.findViewById<View>(R.id.viewRainColorSwatch)?.setBackgroundColor(opt.colorInt)
        }

        fun updateLightningRow() {
            val opt = optionFor(configManager.getLightningColorIndex(), lightningOptions)
            view.findViewById<TextView>(R.id.textViewLightningColorValue)?.text = opt.name
            val swatch = view.findViewById<View>(R.id.viewLightningColorSwatch)
            if (opt.isRainbow) {
                swatch?.background = GradientDrawable(
                    GradientDrawable.Orientation.LEFT_RIGHT,
                    intArrayOf(Color.RED, Color.YELLOW, Color.GREEN, Color.CYAN, Color.BLUE, Color.MAGENTA)
                )
            } else {
                swatch?.background = null
                swatch?.setBackgroundColor(opt.colorInt)
            }
        }

        fun updateCloudFlashRow() {
            val opt = optionFor(configManager.getCloudFlashColorIndex(), lightningOptions)
            view.findViewById<TextView>(R.id.textViewCloudFlashColorValue)?.text = opt.name
            val swatch = view.findViewById<View>(R.id.viewCloudFlashColorSwatch)
            if (opt.isRainbow) {
                swatch?.background = GradientDrawable(
                    GradientDrawable.Orientation.LEFT_RIGHT,
                    intArrayOf(Color.RED, Color.YELLOW, Color.GREEN, Color.CYAN, Color.BLUE, Color.MAGENTA)
                )
            } else {
                swatch?.background = null
                swatch?.setBackgroundColor(opt.colorInt)
            }
        }

        updateRainRow()
        updateLightningRow()
        updateCloudFlashRow()

        view.findViewById<View>(R.id.cardRainColorSelector)?.setOnClickListener {
            fun applyColor(value: Int) {
                configManager.setRainColorIndex(value)
                updateRainRow()
                refreshStormCardPreviews(view)
                updateSummaries(view)
            }
            SettingsBottomSheetHelper.showDynamicColorPickerSheet(
                context = requireContext(),
                title = getString(R.string.rain_color_label),
                subtitle = getString(R.string.storm_elige_la_tonalidad_cromtica_de_las),
                elementType = SettingsBottomSheetHelper.ElementType.RAIN,
                options = rainOptions,
                selectedIndex = configManager.getRainColorIndex(),
                customColor = customRgb(configManager.getRainColorIndex()),
                onCustomColorSelected = { rgb -> applyColor(CustomColor.encode(rgb)) }
            ) { selectedPosition -> applyColor(selectedPosition) }
        }

        view.findViewById<View>(R.id.cardLightningColorSelector)?.setOnClickListener {
            fun applyColor(value: Int) {
                configManager.setLightningColorIndex(value)
                updateLightningRow()
                refreshStormCardPreviews(view)
                updateSummaries(view)
            }
            SettingsBottomSheetHelper.showDynamicColorPickerSheet(
                context = requireContext(),
                title = getString(R.string.lightning_color_label),
                subtitle = getString(R.string.storm_configura_el_tono_cromtico_de_los_d),
                elementType = SettingsBottomSheetHelper.ElementType.LIGHTNING,
                options = lightningOptions,
                selectedIndex = configManager.getLightningColorIndex(),
                customColor = customRgb(configManager.getLightningColorIndex()),
                onCustomColorSelected = { rgb -> applyColor(CustomColor.encode(rgb)) }
            ) { selectedPosition -> applyColor(selectedPosition) }
        }

        view.findViewById<View>(R.id.cardCloudFlashColorSelector)?.setOnClickListener {
            fun applyColor(value: Int) {
                configManager.setCloudFlashColorIndex(value)
                updateCloudFlashRow()
                refreshStormCardPreviews(view)
                updateSummaries(view)
            }
            SettingsBottomSheetHelper.showDynamicColorPickerSheet(
                context = requireContext(),
                title = getString(R.string.storm_color_de_destellos_en_nubes),
                subtitle = getString(R.string.storm_configura_el_tono_cromtico_de_los_d_1),
                elementType = SettingsBottomSheetHelper.ElementType.CLOUD_FLASH,
                options = lightningOptions,
                selectedIndex = configManager.getCloudFlashColorIndex(),
                customColor = customRgb(configManager.getCloudFlashColorIndex()),
                onCustomColorSelected = { rgb -> applyColor(CustomColor.encode(rgb)) }
            ) { selectedPosition -> applyColor(selectedPosition) }
        }
    }

    private fun Int.dpToPx(): Int {
        val density = resources.displayMetrics.density
        return Math.round(this * density)
    }

    private fun Float.dpToPx(): Float {
        val density = resources.displayMetrics.density
        return this * density
    }

    private fun loadThumbnailFromAsset(context: Context, path: String, reqWidth: Int, reqHeight: Int): Bitmap? {
        val isCustom = path.contains("/") && !path.startsWith("background/")
        try {
            val options = BitmapFactory.Options().apply {
                inJustDecodeBounds = true
            }
            if (isCustom) {
                BitmapFactory.decodeFile(path, options)
            } else {
                context.assets.open(path).use { inputStream ->
                    BitmapFactory.decodeStream(inputStream, null, options)
                }
            }
            if (options.outWidth <= 0 || options.outHeight <= 0) return null

            options.inSampleSize = calculateInSampleSize(options, reqWidth, reqHeight)
            options.inJustDecodeBounds = false

            return try {
                if (isCustom) {
                    BitmapFactory.decodeFile(path, options)
                } else {
                    context.assets.open(path).use { inputStream ->
                        BitmapFactory.decodeStream(inputStream, null, options)
                    }
                }
            } catch (oom: OutOfMemoryError) {
                options.inSampleSize *= 2
                if (isCustom) {
                    BitmapFactory.decodeFile(path, options)
                } else {
                    context.assets.open(path).use { inputStream ->
                        BitmapFactory.decodeStream(inputStream, null, options)
                    }
                }
            }
        } catch (e: Exception) {
            e.printStackTrace()
            return null
        } catch (e: OutOfMemoryError) {
            e.printStackTrace()
            return null
        }
    }

    private fun calculateInSampleSize(options: BitmapFactory.Options, reqWidth: Int, reqHeight: Int): Int {
        val height = options.outHeight
        val width = options.outWidth
        if (height <= 0 || width <= 0) return 1
        val targetMax = maxOf(reqWidth, reqHeight).coerceAtLeast(1)
        val sourceMax = maxOf(width, height)
        var inSampleSize = 1
        while ((sourceMax / (inSampleSize * 2)) >= targetMax) {
            inSampleSize *= 2
        }
        return inSampleSize
    }

    private fun updateControlsLockState(view: View, isVariableEnabled: Boolean) {
        val lockedByWind = !isVariableEnabled && configManager.getWindIntensity() == 0

        for (id in STORM_VARIABLE_CONTROLS) {
            val control = view.findViewById<View>(id) ?: continue
            val enabled = !isVariableEnabled && !(id == R.id.spinnerWindDirection && lockedByWind)
            // Dimmed only here: the alpha of nested views multiplies and would hide the text
            control.alpha = if (enabled) 1.0f else LOCKED_ALPHA
            setEnabledDeep(control, enabled)
        }

        for (id in STORM_VARIABLE_NOTICES) {
            view.findViewById<View>(id)?.visibility = if (isVariableEnabled) View.VISIBLE else View.GONE
        }
        view.findViewById<View>(R.id.tvWindDirectionLocked)?.visibility =
            if (lockedByWind) View.VISIBLE else View.GONE
    }

    private fun setEnabledDeep(view: View, enabled: Boolean) {
        view.isEnabled = enabled
        if (view is ViewGroup) {
            for (i in 0 until view.childCount) setEnabledDeep(view.getChildAt(i), enabled)
        }
    }

    private companion object {
        const val LOCKED_ALPHA = 0.6f
        const val CUSTOM_BACKGROUND_INDEX = 8

        /** Settings that the variable storm changes by itself. */
        val STORM_VARIABLE_CONTROLS = intArrayOf(
            R.id.spinnerCloudDensity,
            R.id.spinnerWindDirection,
            R.id.spinnerWindIntensity,
            R.id.spinnerCloudDynamicsSpeed,
            R.id.spinnerRainIntensity,
            R.id.spinnerRainSpeed,
            R.id.spinnerLightningFrequency,
            R.id.spinnerCloudFlashFrequency
        )
        val STORM_VARIABLE_NOTICES = intArrayOf(
            R.id.tvLockedClouds,
            R.id.tvLockedRain,
            R.id.tvLockedLightning
        )
    }

    private inner class StormCardPreviewView(
        context: Context,
        val containerId: Int,
        val optionIndex: Int,
        var activeRainColor: Int,
        var activeWindDir: Int,
        var activeLightningColor: Int,
        var activeFlashColor: Int
    ) : View(context) {

        fun updateConfig(rainColor: Int, windDir: Int, lightningColor: Int, flashColor: Int) {
            this.activeRainColor = rainColor
            this.activeWindDir = windDir
            this.activeLightningColor = lightningColor
            this.activeFlashColor = flashColor
            invalidate()
        }

        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val path = Path()

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val w = width.toFloat()
            val h = height.toFloat()
            if (w <= 0 || h <= 0) return

            when (containerId) {
                R.id.spinnerCloudDensity -> {
                    val cloudCounts = intArrayOf(0, 1, 2, 4, 6, 8, 10)
                    val count = cloudCounts.getOrElse(optionIndex) { 0 }
                    if (count > 0) {
                        drawStylizedClouds(canvas, w, h, count)
                    } else {
                        paint.color = ContextCompat.getColor(context, R.color.settings_text_secondary)
                        paint.style = Paint.Style.STROKE
                        paint.strokeWidth = 1.dpToPx().toFloat()
                        canvas.drawCircle(w * 0.5f, h * 0.5f, 10.dpToPx().toFloat(), paint)
                    }
                }

                R.id.spinnerWindDirection -> {
                    paint.color = Color.parseColor("#B388FF")
                    paint.strokeWidth = 2.dpToPx().toFloat()
                    paint.style = Paint.Style.STROKE
                    paint.strokeCap = Paint.Cap.ROUND

                    when (optionIndex) {
                        0 -> { // Left
                            drawWindLine(canvas, w * 0.8f, h * 0.3f, w * 0.2f, h * 0.3f)
                            drawWindLine(canvas, w * 0.9f, h * 0.5f, w * 0.1f, h * 0.5f)
                            drawWindLine(canvas, w * 0.7f, h * 0.7f, w * 0.3f, h * 0.7f)
                        }
                        1 -> { // Right
                            drawWindLine(canvas, w * 0.2f, h * 0.3f, w * 0.8f, h * 0.3f)
                            drawWindLine(canvas, w * 0.1f, h * 0.5f, w * 0.9f, h * 0.5f)
                            drawWindLine(canvas, w * 0.3f, h * 0.7f, w * 0.7f, h * 0.7f)
                        }
                    }
                }

                R.id.spinnerWindIntensity -> {
                    paint.color = Color.parseColor("#B388FF")
                    paint.strokeWidth = 2.dpToPx().toFloat()
                    paint.style = Paint.Style.STROKE
                    paint.strokeCap = Paint.Cap.ROUND

                    val dirFactor = if (activeWindDir == 0) -1 else 1
                    when (optionIndex) {
                        0 -> {
                            // Sin viento: draw a small center circle
                            paint.style = Paint.Style.FILL
                            canvas.drawCircle(w * 0.5f, h * 0.5f, 4.dpToPx().toFloat(), paint)
                        }
                        1 -> {
                            // Lento: draw 1 wind line
                            if (dirFactor < 0) {
                                drawWindLine(canvas, w * 0.8f, h * 0.5f, w * 0.2f, h * 0.5f)
                            } else {
                                drawWindLine(canvas, w * 0.2f, h * 0.5f, w * 0.8f, h * 0.5f)
                            }
                        }
                        2 -> {
                            // Medio: draw 2 wind lines
                            if (dirFactor < 0) {
                                drawWindLine(canvas, w * 0.8f, h * 0.3f, w * 0.3f, h * 0.3f)
                                drawWindLine(canvas, w * 0.7f, h * 0.7f, w * 0.2f, h * 0.7f)
                            } else {
                                drawWindLine(canvas, w * 0.2f, h * 0.3f, w * 0.7f, h * 0.3f)
                                drawWindLine(canvas, w * 0.3f, h * 0.7f, w * 0.8f, h * 0.7f)
                            }
                        }
                        3 -> {
                            // Rápido: draw 3 wind lines
                            if (dirFactor < 0) {
                                drawWindLine(canvas, w * 0.8f, h * 0.3f, w * 0.2f, h * 0.3f)
                                drawWindLine(canvas, w * 0.9f, h * 0.5f, w * 0.1f, h * 0.5f)
                                drawWindLine(canvas, w * 0.7f, h * 0.7f, w * 0.3f, h * 0.7f)
                            } else {
                                drawWindLine(canvas, w * 0.2f, h * 0.3f, w * 0.8f, h * 0.3f)
                                drawWindLine(canvas, w * 0.1f, h * 0.5f, w * 0.9f, h * 0.5f)
                                drawWindLine(canvas, w * 0.3f, h * 0.7f, w * 0.7f, h * 0.7f)
                            }
                        }
                        4 -> {
                            // Muy rápido: draw 4 wind lines
                            if (dirFactor < 0) {
                                drawWindLine(canvas, w * 0.8f, h * 0.2f, w * 0.2f, h * 0.2f)
                                drawWindLine(canvas, w * 0.9f, h * 0.4f, w * 0.1f, h * 0.4f)
                                drawWindLine(canvas, w * 0.7f, h * 0.6f, w * 0.3f, h * 0.6f)
                                drawWindLine(canvas, w * 0.8f, h * 0.8f, w * 0.2f, h * 0.8f)
                            } else {
                                drawWindLine(canvas, w * 0.2f, h * 0.2f, w * 0.8f, h * 0.2f)
                                drawWindLine(canvas, w * 0.1f, h * 0.4f, w * 0.9f, h * 0.4f)
                                drawWindLine(canvas, w * 0.3f, h * 0.6f, w * 0.7f, h * 0.6f)
                                drawWindLine(canvas, w * 0.2f, h * 0.8f, w * 0.8f, h * 0.8f)
                            }
                        }
                    }
                }

                R.id.spinnerRainSpeed -> {
                    val speedCount = 12
                    drawRaindropsForSpeed(canvas, w, h, speedCount, activeRainColor, activeWindDir, optionIndex)
                }

                R.id.spinnerRainIntensity -> {
                    val density = when (optionIndex) {
                        0 -> 0
                        1 -> 4
                        2 -> 9
                        3 -> 16
                        4 -> 25
                        else -> 0
                    }
                    if (density > 0) {
                        drawRaindrops(canvas, w, h, density, activeRainColor, activeWindDir)
                    }
                    
                    if (optionIndex == 4) {
                        drawLightningBolt(canvas, w, h, activeLightningColor)
                    } else if (optionIndex == 0) {
                        paint.color = Color.parseColor("#FFD700")
                        paint.style = Paint.Style.FILL
                        canvas.drawCircle(w * 0.5f, h * 0.5f, 10.dpToPx().toFloat(), paint)
                    }
                }


                R.id.spinnerRainSpawnMode -> {
                    if (optionIndex == 1 || optionIndex == 2) {
                        drawCloudShape(canvas, w, h)
                    }
                    
                    paint.color = activeRainColor
                    paint.strokeWidth = 1.5f.dpToPx().toFloat()
                    paint.style = Paint.Style.STROKE
                    paint.strokeCap = Paint.Cap.ROUND
                    
                    val dx = when (activeWindDir) {
                        0 -> -4.dpToPx().toFloat()
                        2 -> 4.dpToPx().toFloat()
                        else -> 0f
                    }
                    
                    when (optionIndex) {
                        0 -> {
                            for (i in 0..4) {
                                val rx = w * 0.15f + w * 0.17f * i
                                canvas.drawLine(rx, 4.dpToPx().toFloat(), rx + dx, 24.dpToPx().toFloat(), paint)
                            }
                        }
                        1 -> {
                            for (i in 0..3) {
                                val rx = w * 0.25f + w * 0.16f * i
                                canvas.drawLine(rx, 15.dpToPx().toFloat(), rx + dx, 35.dpToPx().toFloat(), paint)
                            }
                        }
                        2 -> {
                            for (i in 0..4) {
                                val rx = w * 0.15f + w * 0.17f * i
                                val startY = if (i % 2 == 0) 4.dpToPx().toFloat() else 15.dpToPx().toFloat()
                                canvas.drawLine(rx, startY, rx + dx, startY + 20.dpToPx(), paint)
                            }
                        }
                    }
                }


                R.id.spinnerLightningSpawnMode -> {
                    when (optionIndex) {
                        0 -> {
                            paint.color = activeLightningColor
                            paint.style = Paint.Style.STROKE
                            paint.strokeWidth = 2.dpToPx().toFloat()
                            paint.strokeJoin = Paint.Join.ROUND
                            paint.strokeCap = Paint.Cap.ROUND
                            val lPath = Path().apply {
                                moveTo(w * 0.5f, 4.dpToPx().toFloat())
                                lineTo(w * 0.45f, h * 0.45f)
                                lineTo(w * 0.55f, h * 0.45f)
                                lineTo(w * 0.48f, h * 0.85f)
                            }
                            canvas.drawPath(lPath, paint)
                        }
                        1 -> {
                            drawCloudShape(canvas, w, h)
                            paint.color = activeLightningColor
                            paint.style = Paint.Style.STROKE
                            paint.strokeWidth = 1.5f.dpToPx().toFloat()
                            paint.strokeJoin = Paint.Join.ROUND
                            paint.strokeCap = Paint.Cap.ROUND
                            val lPath = Path().apply {
                                moveTo(w * 0.5f, 12.dpToPx().toFloat())
                                lineTo(w * 0.45f, h * 0.5f)
                                lineTo(w * 0.55f, h * 0.5f)
                                lineTo(w * 0.48f, h * 0.85f)
                            }
                            canvas.drawPath(lPath, paint)
                        }
                        2 -> {
                            drawCloudShape(canvas, w, h)
                            paint.color = activeLightningColor
                            paint.style = Paint.Style.STROKE
                            paint.strokeWidth = 1.5f.dpToPx().toFloat()
                            paint.strokeJoin = Paint.Join.ROUND
                            paint.strokeCap = Paint.Cap.ROUND
                            val path1 = Path().apply {
                                moveTo(w * 0.5f, 12.dpToPx().toFloat())
                                lineTo(w * 0.46f, h * 0.45f)
                                lineTo(w * 0.54f, h * 0.45f)
                                lineTo(w * 0.48f, h * 0.8f)
                            }
                            canvas.drawPath(path1, paint)
                            val path2 = Path().apply {
                                moveTo(w * 0.8f, 4.dpToPx().toFloat())
                                lineTo(w * 0.74f, h * 0.35f)
                                lineTo(w * 0.82f, h * 0.35f)
                                lineTo(w * 0.76f, h * 0.7f)
                            }
                            canvas.drawPath(path2, paint)
                        }
                    }
                }

                R.id.spinnerWindLinesIntensity -> {
                    val lineColor = Color.parseColor("#B388FF")
                    paint.style = Paint.Style.STROKE
                    paint.strokeCap = Paint.Cap.ROUND
                    if (optionIndex == 0) {
                        paint.color = ContextCompat.getColor(context, R.color.settings_text_secondary)
                        paint.strokeWidth = 1.dpToPx().toFloat()
                        canvas.drawCircle(w * 0.5f, h * 0.5f, 10.dpToPx().toFloat(), paint)
                    } else {
                        val alphas = floatArrayOf(0f, 0.35f, 0.55f, 0.8f, 1.0f)
                        val widths = floatArrayOf(1f, 1f, 1f, 1.5f, 2f)
                        paint.color = adjustAlpha(lineColor, alphas[optionIndex])
                        paint.strokeWidth = widths[optionIndex].dpToPx()
                        val ys = when (optionIndex) {
                            1 -> floatArrayOf(0.5f)
                            2 -> floatArrayOf(0.35f, 0.65f)
                            3 -> floatArrayOf(0.25f, 0.5f, 0.75f)
                            else -> floatArrayOf(0.15f, 0.35f, 0.55f, 0.75f, 0.9f)
                        }
                        for (yFrac in ys) {
                            canvas.drawLine(w * 0.85f, h * yFrac, w * 0.15f, h * yFrac, paint)
                        }
                    }
                }

                R.id.spinnerCloudDynamicsSpeed -> {
                    drawCloudShapeCentered(canvas, w, h)
                    val ringCount = intArrayOf(0, 1, 2, 3, 4).getOrElse(optionIndex) { 0 }
                    if (ringCount > 0) {
                        paint.style = Paint.Style.STROKE
                        paint.strokeWidth = 1.dpToPx().toFloat()
                        paint.color = adjustAlpha(ContextCompat.getColor(context, R.color.settings_text_primary), 0.4f)
                        val baseRadius = 11.dpToPx()
                        val gap = 3.5f.dpToPx()
                        for (i in 1..ringCount) {
                            canvas.drawCircle(w * 0.5f, h * 0.5f, baseRadius + gap * i, paint)
                        }
                    }
                }

                R.id.spinnerScreenDropletsSize -> {
                    val radii = floatArrayOf(2f, 3.5f, 5f, 7f, 9f)
                    val r = radii.getOrElse(optionIndex) { 5f }.dpToPx()
                    paint.style = Paint.Style.FILL
                    paint.color = adjustAlpha(activeRainColor, 0.55f)
                    canvas.drawCircle(w * 0.5f, h * 0.55f, r, paint)
                    paint.color = adjustAlpha(Color.WHITE, 0.8f)
                    canvas.drawCircle(w * 0.5f - r * 0.3f, h * 0.55f - r * 0.3f, (r * 0.25f).coerceAtLeast(1.dpToPx().toFloat()), paint)
                }

                R.id.spinnerLightningFrequency -> {
                    // More bolts: they fall more often
                    paint.style = Paint.Style.STROKE
                    paint.strokeWidth = 1.5f.dpToPx()
                    paint.strokeJoin = Paint.Join.ROUND
                    paint.strokeCap = Paint.Cap.ROUND
                    paint.color = activeLightningColor
                    val count = optionIndex + 1
                    val step = w / (count + 1)
                    for (i in 1..count) {
                        val x = step * i
                        val top = if (i % 2 == 1) h * 0.18f else h * 0.32f
                        path.reset()
                        path.moveTo(x + w * 0.03f, top)
                        path.lineTo(x - w * 0.05f, top + h * 0.24f)
                        path.lineTo(x + w * 0.05f, top + h * 0.24f)
                        path.lineTo(x - w * 0.03f, top + h * 0.5f)
                        canvas.drawPath(path, paint)
                    }
                }

                R.id.spinnerCloudFlashFrequency -> {
                    // A lit cloud, with one light per step
                    paint.style = Paint.Style.FILL
                    paint.shader = RadialGradient(
                        w * 0.5f, h * 0.38f, w * 0.48f,
                        adjustAlpha(activeFlashColor, 0.25f + 0.15f * optionIndex), adjustAlpha(activeFlashColor, 0f),
                        Shader.TileMode.CLAMP
                    )
                    canvas.drawCircle(w * 0.5f, h * 0.38f, w * 0.48f, paint)
                    paint.shader = null
                    canvas.save()
                    canvas.translate(0f, h * 0.38f - h / 2f - 3.dpToPx())
                    drawCloudShapeCentered(canvas, w, h)
                    canvas.restore()
                    paint.color = activeFlashColor
                    val count = optionIndex + 1
                    val gap = 7.dpToPx().toFloat()
                    for (i in 0 until count) {
                        canvas.drawCircle(w * 0.5f + (i - (count - 1) / 2f) * gap, h * 0.8f, 2.dpToPx().toFloat(), paint)
                    }
                }

                R.id.spinnerFrameRate -> {
                    // A gauge: high for the smooth option, low for the saver
                    val r = w * 0.32f
                    val cy = h * 0.58f
                    paint.style = Paint.Style.STROKE
                    paint.strokeWidth = 2.dpToPx().toFloat()
                    paint.strokeCap = Paint.Cap.ROUND
                    paint.color = ContextCompat.getColor(context, R.color.settings_text_secondary)
                    canvas.drawArc(w * 0.5f - r, cy - r, w * 0.5f + r, cy + r, 160f, 220f, false, paint)
                    paint.color = ContextCompat.getColor(context, R.color.settings_accent)
                    val angle = Math.toRadians(if (offeredFps().getOrElse(optionIndex) { 30 } > 30) -40.0 else -140.0)
                    canvas.drawLine(
                        w * 0.5f, cy,
                        w * 0.5f + r * 0.7f * Math.cos(angle).toFloat(), cy + r * 0.7f * Math.sin(angle).toFloat(), paint
                    )
                }

                R.id.spinnerLightningDuration -> {
                    val haloAlphas = floatArrayOf(0f, 0.15f, 0.30f, 0.45f, 0.60f)
                    val haloAlpha = haloAlphas.getOrElse(optionIndex) { 0f }
                    if (haloAlpha > 0f) {
                        val glowColor2 = adjustAlpha(activeLightningColor, haloAlpha)
                        val glowColors = intArrayOf(glowColor2, adjustAlpha(activeLightningColor, 0f))
                        val glowRadius2 = w * 0.45f
                        paint.shader = RadialGradient(w / 2f, h / 2f, glowRadius2, glowColors, null, Shader.TileMode.CLAMP)
                        paint.style = Paint.Style.FILL
                        canvas.drawCircle(w / 2f, h / 2f, glowRadius2, paint)
                        paint.shader = null
                    }
                    drawStylizedLightning(canvas, w, h, activeLightningColor, isRainbow = false)
                }
            }
        }

        private fun drawWindLine(canvas: Canvas, sx: Float, sy: Float, ex: Float, ey: Float) {
            canvas.drawLine(sx, sy, ex, ey, paint)
            val angle = Math.atan2((ey - sy).toDouble(), (ex - sx).toDouble())
            val arrowSize = 4.dpToPx()
            val path = Path().apply {
                moveTo(ex, ey)
                lineTo(
                    (ex - arrowSize * Math.cos(angle - Math.PI / 6)).toFloat(),
                    (ey - arrowSize * Math.sin(angle - Math.PI / 6)).toFloat()
                )
                moveTo(ex, ey)
                lineTo(
                    (ex - arrowSize * Math.cos(angle + Math.PI / 6)).toFloat(),
                    (ey - arrowSize * Math.sin(angle + Math.PI / 6)).toFloat()
                )
            }
            canvas.drawPath(path, paint)
        }

        private fun drawRaindrops(canvas: Canvas, w: Float, h: Float, count: Int, color: Int, windDir: Int) {
            paint.color = color
            paint.strokeWidth = 1.5f.dpToPx().toFloat()
            paint.style = Paint.Style.STROKE
            paint.strokeCap = Paint.Cap.ROUND

            val random = java.util.Random(optionIndex * 100L + 42)
            val dx = when (windDir) {
                0 -> -6.dpToPx().toFloat()
                2 -> 6.dpToPx().toFloat()
                else -> 0f
            }

            for (i in 0 until count) {
                val rx = random.nextFloat() * (w + Math.abs(dx)) - (if (dx > 0) dx else 0f)
                val ry = random.nextFloat() * (h - 14.dpToPx())
                val length = 8.dpToPx() + random.nextFloat() * 8.dpToPx()
                canvas.drawLine(rx, ry, rx + dx * (length / h), ry + length, paint)
            }
        }

        private fun drawRaindropsForSpeed(canvas: Canvas, w: Float, h: Float, count: Int, color: Int, windDir: Int, speedIndex: Int) {
            paint.color = color
            paint.strokeWidth = 1.5f.dpToPx().toFloat()
            paint.style = Paint.Style.STROKE
            paint.strokeCap = Paint.Cap.ROUND

            val random = java.util.Random(optionIndex * 100L + 42)
            val dx = when (windDir) {
                0 -> -6.dpToPx().toFloat()
                2 -> 6.dpToPx().toFloat()
                else -> 0f
            }

            val lengthFactor = when (speedIndex) {
                0 -> 0.5f
                1 -> 1.0f
                2 -> 1.8f
                else -> 1.0f
            }

            for (i in 0 until count) {
                val rx = random.nextFloat() * (w + Math.abs(dx)) - (if (dx > 0) dx else 0f)
                val ry = random.nextFloat() * (h - 14.dpToPx())
                val length = (8.dpToPx() + random.nextFloat() * 8.dpToPx()) * lengthFactor
                canvas.drawLine(rx, ry, rx + dx * (length / h), ry + length, paint)
            }
        }

        private fun drawLightningBolt(canvas: Canvas, w: Float, h: Float, color: Int) {
            paint.color = color
            paint.style = Paint.Style.FILL
            paint.strokeCap = Paint.Cap.ROUND
            
            val lPath = Path().apply {
                val cx = w * 0.75f
                val cy = h * 0.15f
                moveTo(cx + 2.dpToPx(), cy)
                lineTo(cx - 3.dpToPx(), cy + 6.dpToPx())
                lineTo(cx, cy + 6.dpToPx())
                lineTo(cx - 2.dpToPx(), cy + 12.dpToPx())
                lineTo(cx + 3.dpToPx(), cy + 4.dpToPx())
                lineTo(cx - 1.dpToPx(), cy + 4.dpToPx())
                close()
            }
            canvas.drawPath(lPath, paint)
        }

        private fun drawStylizedLightning(canvas: Canvas, w: Float, h: Float, color: Int, isRainbow: Boolean) {
            if (isRainbow) {
                val shader = LinearGradient(0f, 0f, 0f, h, 
                    intArrayOf(Color.RED, Color.YELLOW, Color.GREEN, Color.CYAN, Color.BLUE, Color.MAGENTA),
                    null, Shader.TileMode.CLAMP
                )
                paint.shader = shader
            } else {
                paint.color = color
            }
            
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = 2.dpToPx().toFloat()
            paint.strokeJoin = Paint.Join.ROUND
            paint.strokeCap = Paint.Cap.ROUND

            val lPath = Path().apply {
                moveTo(w * 0.5f, h * 0.1f)
                lineTo(w * 0.35f, h * 0.45f)
                lineTo(w * 0.6f, h * 0.45f)
                lineTo(w * 0.4f, h * 0.9f)
            }
            
            if (!isRainbow) {
                paint.color = adjustAlpha(color, 0.3f)
                paint.strokeWidth = 5.dpToPx().toFloat()
                canvas.drawPath(lPath, paint)
                
                paint.color = color
                paint.strokeWidth = 2.dpToPx().toFloat()
            }
            
            canvas.drawPath(lPath, paint)
            paint.shader = null
        }

        private fun drawCloudShape(canvas: Canvas, w: Float, h: Float) {
            paint.color = ContextCompat.getColor(context, R.color.settings_text_secondary)
            paint.style = Paint.Style.FILL
            
            canvas.drawCircle(w * 0.35f, 10.dpToPx().toFloat(), 8.dpToPx().toFloat(), paint)
            canvas.drawCircle(w * 0.65f, 10.dpToPx().toFloat(), 8.dpToPx().toFloat(), paint)
            canvas.drawCircle(w * 0.5f, 8.dpToPx().toFloat(), 10.dpToPx().toFloat(), paint)
            canvas.drawRect(w * 0.25f, 10.dpToPx().toFloat(), w * 0.75f, 16.dpToPx().toFloat(), paint)
        }

        private fun drawCloudShapeCentered(canvas: Canvas, w: Float, h: Float) {
            paint.color = ContextCompat.getColor(context, R.color.settings_text_primary)
            paint.style = Paint.Style.FILL
            
            val cy = h / 2f
            canvas.drawCircle(w * 0.35f, cy + 2.dpToPx(), 7.dpToPx().toFloat(), paint)
            canvas.drawCircle(w * 0.65f, cy + 2.dpToPx(), 7.dpToPx().toFloat(), paint)
            canvas.drawCircle(w * 0.5f, cy - 1.dpToPx(), 9.dpToPx().toFloat(), paint)
            canvas.drawRect(w * 0.3f, cy + 1.dpToPx(), w * 0.7f, cy + 9.dpToPx(), paint)
        }

        private fun drawStylizedClouds(canvas: Canvas, w: Float, h: Float, count: Int) {
            paint.color = ContextCompat.getColor(context, R.color.settings_text_secondary)
            paint.style = Paint.Style.FILL
            
            // Spread in staggered rows, smaller when there are more, so each count looks different
            val columns = if (count <= 2) 1 else 2
            val rows = (count + columns - 1) / columns
            val r = (h / (rows * 2.6f)).coerceAtMost(w / (columns * 3.9f))
            for (i in 0 until count) {
                val row = i / columns
                val shift = if (columns == 1) 0f else if (row % 2 == 0) -0.02f else 0.02f
                val cx = w * ((i % columns + 0.5f) / columns + shift)
                val cy = h * (row + 0.5f) / rows
                canvas.drawCircle(cx, cy, r, paint)
                canvas.drawCircle(cx - r * 0.8f, cy + r * 0.25f, r * 0.7f, paint)
                canvas.drawCircle(cx + r * 0.8f, cy + r * 0.25f, r * 0.7f, paint)
                canvas.drawRect(cx - r * 0.8f, cy + r * 0.25f, cx + r * 0.8f, cy + r * 0.95f, paint)
            }
        }

        private fun adjustAlpha(color: Int, factor: Float): Int {
            val alpha = Math.round(Color.alpha(color) * factor)
            val red = Color.red(color)
            val green = Color.green(color)
            val blue = Color.blue(color)
            return Color.argb(alpha, red, green, blue)
        }

        private fun getRealStormBackgroundBitmap(reqWidth: Int, reqHeight: Int): Bitmap? {
            val bgIndex = configManager.getBackgroundIndex()
            val bgPath = when (bgIndex) {
                0 -> "background/cloud_bg_01.jpg"
                1 -> "background/background.jpg"
                2 -> "background/background_02.webp"
                3 -> "background/background_03.webp"
                4 -> "background/background_04.webp"
                5 -> "background/background_05.webp"
                6 -> "background/background_06.webp"
                7 -> "background/background_07.webp"
                8 -> "custom"
                else -> "background/background.jpg"
            }

            val customFile = if (bgPath == "custom") File(requireContext().filesDir, "custom_background.png") else null
            val cacheKey = if (customFile != null) {
                "real_preview_bg_${bgPath}_${customFile.lastModified()}_${reqWidth}_${reqHeight}"
            } else {
                "real_preview_bg_${bgPath}_${reqWidth}_${reqHeight}"
            }
            backgroundBitmapCache.get(cacheKey)?.let { return it }

            val bitmap: Bitmap? = if (customFile != null) {
                if (customFile.exists()) {
                    loadThumbnailFromAsset(requireContext(), customFile.absolutePath, reqWidth, reqHeight)
                } else {
                    loadThumbnailFromAsset(requireContext(), "background/background.jpg", reqWidth, reqHeight)
                }
            } else {
                loadThumbnailFromAsset(requireContext(), bgPath, reqWidth, reqHeight)
            }

            if (bitmap != null) {
                backgroundBitmapCache.put(cacheKey, bitmap)
            }
            return bitmap
        }

        private fun drawRealStaticStormScene(canvas: Canvas, w: Float, h: Float, optionIndex: Int) {
            val brightnessMultiplier = when (optionIndex) {
                0 -> 0.30f  // Muy oscuro (30%)
                1 -> 0.60f  // Oscuro (60%)
                2 -> 1.00f  // Normal (100%)
                3 -> 1.50f  // Brillante (150%)
                else -> 1.0f
            }

            val cornerRadius = 8.dpToPx().toFloat()
            val rect = RectF(0f, 0f, w, h)

            val saveCount = canvas.save()
            val clipPath = Path().apply {
                addRoundRect(rect, cornerRadius, cornerRadius, Path.Direction.CW)
            }
            canvas.clipPath(clipPath)

            // 1. Fondo real de tormenta modulado por el brillo exacto
            val bgBitmap = getRealStormBackgroundBitmap(w.toInt().coerceAtLeast(100), h.toInt().coerceAtLeast(100))
            if (bgBitmap != null && !bgBitmap.isRecycled) {
                val bW = bgBitmap.width.toFloat()
                val bH = bgBitmap.height.toFloat()
                val scale = maxOf(w / bW, h / bH)
                val scaledW = bW * scale
                val scaledH = bH * scale
                val left = (w - scaledW) / 2f
                val top = (h - scaledH) / 2f
                val dst = RectF(left, top, left + scaledW, top + scaledH)

                val cm = ColorMatrix(floatArrayOf(
                    brightnessMultiplier, 0f, 0f, 0f, 0f,
                    0f, brightnessMultiplier, 0f, 0f, 0f,
                    0f, 0f, brightnessMultiplier, 0f, 0f,
                    0f, 0f, 0f, 1f, 0f
                ))
                paint.colorFilter = ColorMatrixColorFilter(cm)
                paint.style = Paint.Style.FILL
                canvas.drawBitmap(bgBitmap, null, dst, paint)
                paint.colorFilter = null
            } else {
                val topColor = Color.argb(
                    255,
                    (15 * brightnessMultiplier).toInt().coerceIn(5, 60),
                    (20 * brightnessMultiplier).toInt().coerceIn(8, 75),
                    (35 * brightnessMultiplier).toInt().coerceIn(15, 110)
                )
                val bottomColor = Color.argb(
                    255,
                    (35 * brightnessMultiplier).toInt().coerceIn(10, 100),
                    (40 * brightnessMultiplier).toInt().coerceIn(12, 115),
                    (55 * brightnessMultiplier).toInt().coerceIn(18, 140)
                )
                paint.shader = LinearGradient(0f, 0f, 0f, h, topColor, bottomColor, Shader.TileMode.CLAMP)
                paint.style = Paint.Style.FILL
                canvas.drawRect(rect, paint)
                paint.shader = null
            }

            // 2. Nubes tormentosas en la parte superior moduladas por brillo
            val cloudColor = Color.argb(
                220,
                (40 * brightnessMultiplier).toInt().coerceIn(12, 110),
                (45 * brightnessMultiplier).toInt().coerceIn(15, 120),
                (60 * brightnessMultiplier).toInt().coerceIn(20, 150)
            )
            paint.color = cloudColor
            paint.style = Paint.Style.FILL
            canvas.drawCircle(w * 0.15f, h * 0.05f, w * 0.32f, paint)
            canvas.drawCircle(w * 0.45f, h * 0.02f, w * 0.38f, paint)
            canvas.drawCircle(w * 0.75f, h * 0.06f, w * 0.34f, paint)
            canvas.drawCircle(w * 1.02f, h * 0.03f, w * 0.36f, paint)

            // 3. Relámpago estático que ilumina la escena
            val boltAlpha = (240 * brightnessMultiplier.coerceIn(0.6f, 1.3f)).toInt().coerceIn(150, 255)
            val boltColor = Color.argb(
                boltAlpha,
                Color.red(activeLightningColor),
                Color.green(activeLightningColor),
                Color.blue(activeLightningColor)
            )
            paint.color = Color.argb(50, Color.red(boltColor), Color.green(boltColor), Color.blue(boltColor))
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = 4.dpToPx().toFloat()
            drawCustomLightningPath(canvas, w * 0.55f, h * 0.12f, w * 0.52f, h * 0.88f)

            paint.color = boltColor
            paint.strokeWidth = 1.8f.dpToPx().toFloat()
            drawCustomLightningPath(canvas, w * 0.55f, h * 0.12f, w * 0.52f, h * 0.88f)

            // 4. Trazos estáticos de lluvia atravesando la escena según la dirección del viento
            val rainAlpha = (190 * brightnessMultiplier.coerceIn(0.5f, 1.2f)).toInt().coerceIn(90, 240)
            val streakColor = Color.argb(
                rainAlpha,
                Color.red(activeRainColor),
                Color.green(activeRainColor),
                Color.blue(activeRainColor)
            )
            paint.color = streakColor
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = 1.2f.dpToPx().toFloat()
            paint.strokeCap = Paint.Cap.ROUND

            val windDx = when (activeWindDir) {
                0 -> -w * 0.07f
                2 -> w * 0.07f
                else -> 0f
            }
            val streakLen = h * 0.16f

            for (i in 0 until 24) {
                val sx = (w * ((i * 41 + 17) % 100) / 100f)
                val sy = (h * ((i * 59 + 23) % 100) / 100f)
                canvas.drawLine(sx, sy, sx + windDx, sy + streakLen, paint)
            }

            // 5. Borde sutil
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = 1.dpToPx().toFloat()
            paint.color = ContextCompat.getColor(context, R.color.settings_stroke)
            canvas.drawRoundRect(rect, cornerRadius, cornerRadius, paint)

            canvas.restoreToCount(saveCount)
        }

        private fun drawCustomLightningPath(canvas: Canvas, startX: Float, startY: Float, endX: Float, endY: Float) {
            val boltPath = Path().apply {
                moveTo(startX, startY)
                val midY1 = startY + (endY - startY) * 0.28f
                val midY2 = startY + (endY - startY) * 0.52f
                val midY3 = startY + (endY - startY) * 0.76f
                lineTo(startX - 6.dpToPx(), midY1)
                lineTo(startX + 4.dpToPx(), midY1 + 2.dpToPx())
                lineTo(startX - 2.dpToPx(), midY2)
                lineTo(startX + 8.dpToPx(), midY2 + 3.dpToPx())
                lineTo(endX - 3.dpToPx(), midY3)
                lineTo(endX, endY)
            }
            canvas.drawPath(boltPath, paint)
        }
    }
}
