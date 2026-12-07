package com.wolf.wallpaper

import android.app.WallpaperManager
import android.content.ComponentName
import android.content.Intent
import android.content.SharedPreferences
import android.os.Bundle
import android.view.View
import android.widget.Button
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updatePadding
import com.google.android.material.card.MaterialCardView
import com.google.android.material.materialswitch.MaterialSwitch
import com.wolf.wallpaper.core.ConfigManager

class WallpaperSettingsActivity : AppCompatActivity() {

    lateinit var configManager: ConfigManager
        private set

    private lateinit var themePreference: SettingsThemePreference
    private lateinit var tutorialPreference: TutorialPreference
    private val tutorialOverlay: TutorialOverlay by lazy { TutorialOverlay(this) }

    private var livePreview: LivePreviewController? = null
    private var previewUpdatePending = false

    private lateinit var textQuickEffectsValue: TextView
    private lateinit var textQuickBrightnessValue: TextView
    private lateinit var quickSwitchStormVariable: MaterialSwitch
    private lateinit var layoutQuickStormDuration: View
    private lateinit var textQuickStormDurationValue: TextView
    private lateinit var quickSwitchInteractiveLightning: MaterialSwitch
    private lateinit var quickSwitchGyro: MaterialSwitch

    private val bgBrightnessValues = intArrayOf(30, 60, 100)

    private val previewPrefsListener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ ->
        if (previewUpdatePending) return@OnSharedPreferenceChangeListener
        previewUpdatePending = true
        window.decorView.post {
            previewUpdatePending = false
            if (isDestroyed) return@post
            updateQuickControls()
            livePreview?.onSettingsChanged()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        // Must run before super.onCreate()/setContentView() so the chosen theme applies
        // to this Activity's very first layout pass.
        themePreference = SettingsThemePreference(this)
        AppCompatDelegate.setDefaultNightMode(nightModeFor(themePreference.getThemeMode()))

        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_settings)

        // Edge-to-Edge handling (TargetSdk 35+)
        val rootContent = findViewById<View>(R.id.settingsRootContent)
        val buttonContainer = findViewById<View>(R.id.buttonContainer)
        val basePaddingTopPx = rootContent.paddingTop
        val basePaddingBottomPx = buttonContainer.paddingBottom
        ViewCompat.setOnApplyWindowInsetsListener(rootContent) { view, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            view.updatePadding(top = basePaddingTopPx + bars.top)
            insets
        }
        ViewCompat.setOnApplyWindowInsetsListener(buttonContainer) { view, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            view.updatePadding(bottom = basePaddingBottomPx + bars.bottom)
            insets
        }

        supportActionBar?.hide()

        configManager = ConfigManager(this)
        tutorialPreference = TutorialPreference(this)

        setupThemeModeControl()
        setupLivePreview()

        findViewById<View>(R.id.buttonHeaderHelp)?.setOnClickListener {
            showHelpDialog()
        }

        // Load Storm settings directly
        if (savedInstanceState == null) {
            supportFragmentManager.beginTransaction()
                .replace(R.id.settings_fragment_container, StormSettingsFragment())
                .commit()
        }

        title = getString(R.string.settings_title_storm)

        if (!tutorialPreference.hasSeenTutorial()) {
            tutorialPreference.setSeenTutorial(true)
            supportFragmentManager.executePendingTransactions()
            findViewById<View>(R.id.settings_fragment_container).post {
                startTutorial()
            }
        }

        val buttonApply = findViewById<Button>(R.id.buttonApplyWallpaper)
        buttonApply.setOnClickListener {
            val intent = Intent(WallpaperManager.ACTION_CHANGE_LIVE_WALLPAPER).apply {
                putExtra(
                    WallpaperManager.EXTRA_LIVE_WALLPAPER_COMPONENT,
                    ComponentName(this@WallpaperSettingsActivity, DynamicWallpaperService::class.java)
                )
            }
            startActivity(intent)
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        tutorialOverlay.finish()
        getSharedPreferences(ConfigManager.PREFS_NAME, MODE_PRIVATE)
            .unregisterOnSharedPreferenceChangeListener(previewPrefsListener)
        if (::configManager.isInitialized) {
            configManager.release()
        }
    }

    private fun setupLivePreview() {
        val frame = findViewById<View>(R.id.previewFrame)
        val widthPx = resources.getDimensionPixelSize(R.dimen.settings_preview_width)
        frame.layoutParams = frame.layoutParams.apply {
            width = widthPx
            height = (widthPx * LivePreviewController.screenAspect(this@WallpaperSettingsActivity)).toInt()
        }
        livePreview = LivePreviewController(findViewById(R.id.previewSurface), configManager, this)
        setupQuickConfigControls()
        updateQuickControls()

        getSharedPreferences(ConfigManager.PREFS_NAME, MODE_PRIVATE)
            .registerOnSharedPreferenceChangeListener(previewPrefsListener)
    }

    private fun setupQuickConfigControls() {
        textQuickEffectsValue = findViewById(R.id.textQuickEffectsValue)
        textQuickBrightnessValue = findViewById(R.id.textQuickBrightnessValue)
        quickSwitchStormVariable = findViewById(R.id.quickSwitchStormVariable)
        layoutQuickStormDuration = findViewById(R.id.layoutQuickStormDuration)
        textQuickStormDurationValue = findViewById(R.id.textQuickStormDurationValue)
        quickSwitchInteractiveLightning = findViewById(R.id.quickSwitchInteractiveLightning)
        quickSwitchGyro = findViewById(R.id.quickSwitchGyro)

        listOf(quickSwitchStormVariable, quickSwitchInteractiveLightning, quickSwitchGyro).forEach { switch ->
            switch.showText = false
            switch.textOn = ""
            switch.textOff = ""
        }

        mapOf(
            R.id.rowQuickStormVariable to quickSwitchStormVariable,
            R.id.rowQuickInteractiveLightning to quickSwitchInteractiveLightning,
            R.id.rowQuickGyro to quickSwitchGyro
        ).forEach { (rowId, switch) ->
            findViewById<View>(rowId)?.setOnClickListener { switch.toggle() }
        }

        findViewById<View>(R.id.buttonQuickEffects)?.setOnClickListener {
            showQuickEffectsSheet()
        }

        findViewById<View>(R.id.buttonQuickBrightness)?.setOnClickListener {
            showQuickBrightnessSheet()
        }

        findViewById<View>(R.id.buttonQuickStormDuration)?.setOnClickListener {
            showQuickStormDurationSheet()
        }

        quickSwitchStormVariable.setOnCheckedChangeListener { _, isChecked ->
            if (isChecked == configManager.isStormVariableEnabled()) return@setOnCheckedChangeListener
            configManager.setStormVariableEnabled(isChecked)
            updateQuickControls()
        }

        quickSwitchInteractiveLightning.setOnCheckedChangeListener { _, isChecked ->
            if (isChecked == configManager.isInteractiveLightningEnabled()) return@setOnCheckedChangeListener
            configManager.setInteractiveLightningEnabled(isChecked)
        }

        quickSwitchGyro.setOnCheckedChangeListener { _, isChecked ->
            if (isChecked == configManager.isSunnyGyroEnabled()) return@setOnCheckedChangeListener
            configManager.setSunnyGyroEnabled(isChecked)
            livePreview?.onSettingsChanged()
        }
    }

    private fun updateQuickControls() {
        if (!::textQuickEffectsValue.isInitialized) return

        val tier = QuickConfigManager.evaluateEffectsTier(configManager)
        textQuickEffectsValue.setText(tier.getDisplayNameRes())

        val brightnessOptions = resources.getStringArray(R.array.bg_brightness_options)
        val brightnessIdx = SettingsCardSelectorHelper.closestValueIndex(
            bgBrightnessValues,
            configManager.getBgBrightness()
        )
        textQuickBrightnessValue.text = brightnessOptions.getOrNull(brightnessIdx) ?: ""

        val variableEnabled = configManager.isStormVariableEnabled()
        if (quickSwitchStormVariable.isChecked != variableEnabled) {
            quickSwitchStormVariable.isChecked = variableEnabled
        }
        layoutQuickStormDuration.visibility = if (variableEnabled) View.VISIBLE else View.GONE
        val durationOptions = resources.getStringArray(R.array.storm_phase_duration_options)
        val durationIdx = configManager.getStormVariableDuration().coerceIn(0, durationOptions.lastIndex)
        textQuickStormDurationValue.text = durationOptions.getOrNull(durationIdx) ?: ""

        val interactiveEnabled = configManager.isInteractiveLightningEnabled()
        if (quickSwitchInteractiveLightning.isChecked != interactiveEnabled) {
            quickSwitchInteractiveLightning.isChecked = interactiveEnabled
        }

        val gyroEnabled = configManager.isSunnyGyroEnabled()
        if (quickSwitchGyro.isChecked != gyroEnabled) {
            quickSwitchGyro.isChecked = gyroEnabled
        }
    }

    private fun showQuickEffectsSheet() {
        val tiers = arrayOf(
            QuickConfigManager.EffectsTier.MAXIMUM,
            QuickConfigManager.EffectsTier.HIGH,
            QuickConfigManager.EffectsTier.MEDIUM,
            QuickConfigManager.EffectsTier.LOW
        )
        val options = tiers.map { getString(it.getDisplayNameRes()) }.toTypedArray()
        val currentTier = QuickConfigManager.evaluateEffectsTier(configManager)
        val selectedIndex = tiers.indexOf(currentTier)

        SettingsBottomSheetHelper.showDynamicOptionPickerSheet(
            context = this,
            title = getString(R.string.quick_effects_title),
            subtitle = getString(R.string.quick_effects_subtitle),
            options = options,
            selectedIndex = selectedIndex
        ) { chosenIndex ->
            QuickConfigManager.applyEffectsTier(tiers[chosenIndex], configManager)
            updateQuickControls()
        }
    }

    private fun showQuickBrightnessSheet() {
        val options = resources.getStringArray(R.array.bg_brightness_options)
        val currentIdx = SettingsCardSelectorHelper.closestValueIndex(
            bgBrightnessValues,
            configManager.getBgBrightness()
        )
        SettingsBottomSheetHelper.showDynamicOptionPickerSheet(
            context = this,
            title = getString(R.string.storm_bg_brightness_title),
            subtitle = getString(R.string.storm_bg_brightness_desc),
            options = options,
            selectedIndex = currentIdx
        ) { chosenIndex ->
            configManager.setBgBrightness(bgBrightnessValues[chosenIndex])
            updateQuickControls()
        }
    }

    private fun showQuickStormDurationSheet() {
        val options = resources.getStringArray(R.array.storm_phase_duration_options)
        val currentIdx = configManager.getStormVariableDuration().coerceIn(0, options.lastIndex)
        SettingsBottomSheetHelper.showDynamicOptionPickerSheet(
            context = this,
            title = getString(R.string.storm_phase_duration_title),
            subtitle = getString(R.string.storm_phase_duration_desc),
            options = options,
            selectedIndex = currentIdx
        ) { chosenIndex ->
            configManager.setStormVariableDuration(chosenIndex)
            updateQuickControls()
        }
    }

    private fun showHelpDialog() {
        SettingsBottomSheetHelper.showHelpSheet(this, isStorm = true) {
            startTutorial()
        }
    }

    /** Wires the compact Auto/Claro/Oscuro selector shown near the screen title. */
    private fun setupThemeModeControl() {
        val cards = listOf(
            findViewById<MaterialCardView>(R.id.cardThemeAuto),
            findViewById<MaterialCardView>(R.id.cardThemeLight),
            findViewById<MaterialCardView>(R.id.cardThemeDark)
        )
        val texts = listOf(
            findViewById<TextView>(R.id.textThemeAuto),
            findViewById<TextView>(R.id.textThemeLight),
            findViewById<TextView>(R.id.textThemeDark)
        )

        val activeBg = ContextCompat.getColor(this, R.color.settings_chip_bg_active)
        val inactiveBg = ContextCompat.getColor(this, R.color.settings_chip_bg_inactive)
        val activeText = ContextCompat.getColor(this, R.color.settings_accent_text)
        val inactiveText = ContextCompat.getColor(this, R.color.settings_text_secondary)

        fun updateSelection(mode: Int) {
            cards.forEachIndexed { index, card ->
                val isSelected = index == mode
                card.setCardBackgroundColor(if (isSelected) activeBg else inactiveBg)
                texts[index].setTextColor(if (isSelected) activeText else inactiveText)
            }
        }

        updateSelection(themePreference.getThemeMode())

        cards.forEachIndexed { index, card ->
            card.setOnClickListener {
                if (themePreference.getThemeMode() == index) return@setOnClickListener
                themePreference.setThemeMode(index)
                AppCompatDelegate.setDefaultNightMode(nightModeFor(index))
                recreate()
            }
        }
    }

    private fun nightModeFor(mode: Int): Int = when (mode) {
        SettingsThemePreference.MODE_LIGHT -> AppCompatDelegate.MODE_NIGHT_NO
        SettingsThemePreference.MODE_DARK -> AppCompatDelegate.MODE_NIGHT_YES
        else -> AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM
    }

    fun startTutorial(tabIndex: Int = 0) {
        val steps = buildStormTutorialSteps()
        tutorialOverlay.start(steps)
    }

    private fun buildStormTutorialSteps(): List<TutorialStep> = listOf(
        TutorialStep(
            R.id.layoutThemeMode,
            "Tema de la app",
            "Cambia el tema visual de esta pantalla de ajustes (Auto/Claro/Oscuro). No afecta al fondo de pantalla animado."
        ),
        TutorialStep(
            R.id.cardLivePreview,
            "Vista Previa en Vivo",
            "Observa tus cambios en tiempo real dentro del marco del teléfono. Toca para invocar rayos o desliza para probar el efecto parallax."
        ),
        TutorialStep(
            R.id.layoutQuickConfigPanel,
            "Configuración Rápida",
            "Ajusta al instante la cantidad de efectos, el brillo global, la tormenta variable (ciclos automáticos), los rayos táctiles y el giroscopio 3D."
        ),
        TutorialStep(
            R.id.headerCloudsWind,
            "Nubes y Viento",
            "Despliega la densidad y velocidad de las nubes (escalonadas en capas con variación de formas), además de dirección, intensidad y líneas de viento."
        ),
        TutorialStep(
            R.id.headerRain,
            "Lluvia",
            "Controla la intensidad, velocidad y color de la lluvia, origen de caída (nubes o bordes) y las gotas sobre la pantalla con efecto lupa y refracción."
        ),
        TutorialStep(
            R.id.headerLightning,
            "Rayos",
            "Configura la frecuencia, duración y color de los rayos, destellos internos en nubes e interacción táctil para invocarlos al tocar la pantalla."
        ),
        TutorialStep(
            R.id.headerBackground,
            "Fondo",
            "Elige el modo de fondo: Puras Nubes (cielo dinámico sin siluetas, como en la app original), paisajes predeterminados o una imagen personalizada de tu galería."
        ),
        TutorialStep(
            R.id.buttonHeaderHelp,
            "Botón de Ayuda",
            "Toca este ícono en cualquier momento para ver un resumen de todas las secciones, o repetir este tutorial interactivo."
        ),
        TutorialStep(
            R.id.buttonApplyWallpaper,
            "Aplicar",
            "Cuando estés conforme con los ajustes, toca aquí para establecer esta escena como tu fondo de pantalla en vivo."
        )
    )
}
