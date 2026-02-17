package com.watchbridge.ui

import android.Manifest
import android.app.AlarmManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.View
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import com.google.android.material.appbar.MaterialToolbar
import com.google.android.material.button.MaterialButton
import com.google.android.material.slider.Slider
import com.google.android.material.switchmaterial.SwitchMaterial
import com.google.android.material.textfield.TextInputEditText
import com.watchbridge.R
import com.watchbridge.llm.LlmProviderFactory
import com.watchbridge.settings.AppSettings
import com.watchbridge.settings.SettingsManager
import kotlinx.coroutines.launch

class SettingsActivity : AppCompatActivity() {

    private lateinit var settingsManager: SettingsManager
    private var currentSettings: AppSettings = AppSettings()

    // API Keys
    private lateinit var editGeminiKey: TextInputEditText
    private lateinit var editOpenRouterKey: TextInputEditText
    private lateinit var editPerplexityKey: TextInputEditText
    private lateinit var editJinaKey: TextInputEditText
    private lateinit var editDirectionsKey: TextInputEditText
    private lateinit var editNotionKey: TextInputEditText
    private lateinit var editNotionParentPageId: TextInputEditText
    private lateinit var editSerperKey: TextInputEditText
    private lateinit var editFirecrawlKey: TextInputEditText
    private lateinit var editAzureKey: TextInputEditText
    private lateinit var editAzureRegion: TextInputEditText

    // Provider & Model
    private lateinit var spinnerOrchestratorProvider: Spinner
    private lateinit var spinnerOrchestratorModel: Spinner
    private lateinit var spinnerWorkerProvider: Spinner
    private lateinit var spinnerWorkerModel: Spinner
    private lateinit var spinnerDeepResearchProvider: Spinner

    // LLM Params
    private lateinit var sliderTemperature: Slider
    private lateinit var sliderMaxTokens: Slider
    private lateinit var sliderTopP: Slider
    private lateinit var sliderTopK: Slider
    private lateinit var labelTemperature: TextView
    private lateinit var labelMaxTokens: TextView
    private lateinit var labelTopP: TextView
    private lateinit var labelTopK: TextView

    // Tool Toggles
    private lateinit var switchSms: SwitchMaterial
    private lateinit var switchAlarm: SwitchMaterial
    private lateinit var switchCalendar: SwitchMaterial
    private lateinit var switchTodo: SwitchMaterial
    private lateinit var switchShopping: SwitchMaterial
    private lateinit var switchPlaces: SwitchMaterial
    private lateinit var switchNavigation: SwitchMaterial
    private lateinit var switchTransport: SwitchMaterial
    private lateinit var switchWeather: SwitchMaterial
    private lateinit var switchCalculator: SwitchMaterial
    private lateinit var switchWorkerQueue: SwitchMaterial
    private lateinit var switchDeepResearch: SwitchMaterial

    // Buttons
    private lateinit var btnRefreshOrchestratorModels: MaterialButton
    private lateinit var btnRefreshWorkerModels: MaterialButton
    private lateinit var btnSave: MaterialButton
    private lateinit var btnBatteryOptimization: MaterialButton
    private lateinit var btnOverlayPermission: MaterialButton
    private lateinit var btnBackgroundLocation: MaterialButton
    private lateinit var btnExportSettings: MaterialButton
    private lateinit var btnImportSettings: MaterialButton

    private val providerNames = arrayOf("gemini", "openrouter")
    private val providerDisplayNames = arrayOf("Google Gemini", "OpenRouter")

    private val deepResearchProviderNames = arrayOf("perplexity", "jina")
    private val deepResearchProviderDisplayNames = arrayOf("Perplexity Sonar", "Jina DeepSearch")

    // Permission Launchers
    private val requestPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { permissions ->
        // Handle logic if needed, simplify by letting user re-toggle
        val granted = permissions.entries.all { it.value }
        if (granted) {
            Toast.makeText(this, "Uprawnienia przyznane. Włącz usługę ponownie.", Toast.LENGTH_SHORT).show()
        } else {
            Toast.makeText(this, "Odmówiono uprawnień. Usługa pozostaje wyłączona.", Toast.LENGTH_SHORT).show()
        }
    }

    private val importResultsLauncher = registerForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        uri?.let { importSettingsFile(it) }
    }

    private val exportResultsLauncher = registerForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri: Uri? ->
        uri?.let { exportSettingsFile(it) }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_settings)

        settingsManager = SettingsManager(this)

        initViews()
        setupToolbar()
        setupSliderListeners()
        setupProviderSpinners()
        setupButtons()
        setupToolToggles() // New method for permissions
        loadSettings()
    }

    private fun initViews() {
        // API Keys
        editGeminiKey = findViewById(R.id.editGeminiKey)
        editOpenRouterKey = findViewById(R.id.editOpenRouterKey)
        editPerplexityKey = findViewById(R.id.editPerplexityKey)
        editJinaKey = findViewById(R.id.editJinaKey)
        editDirectionsKey = findViewById(R.id.editDirectionsKey)
        editNotionKey = findViewById(R.id.editNotionKey)
        editNotionParentPageId = findViewById(R.id.editNotionParentPageId)
        editSerperKey = findViewById(R.id.editSerperKey)
        editFirecrawlKey = findViewById(R.id.editFirecrawlKey)
        editAzureKey = findViewById(R.id.editAzureKey)
        editAzureRegion = findViewById(R.id.editAzureRegion)

        // Provider & Model
        spinnerOrchestratorProvider = findViewById(R.id.spinnerOrchestratorProvider)
        spinnerOrchestratorModel = findViewById(R.id.spinnerOrchestratorModel)
        spinnerWorkerProvider = findViewById(R.id.spinnerWorkerProvider)
        spinnerWorkerModel = findViewById(R.id.spinnerWorkerModel)
        spinnerDeepResearchProvider = findViewById(R.id.spinnerDeepResearchProvider)

        // LLM Params
        sliderTemperature = findViewById(R.id.sliderTemperature)
        sliderMaxTokens = findViewById(R.id.sliderMaxTokens)
        sliderTopP = findViewById(R.id.sliderTopP)
        sliderTopK = findViewById(R.id.sliderTopK)
        labelTemperature = findViewById(R.id.labelTemperature)
        labelMaxTokens = findViewById(R.id.labelMaxTokens)
        labelTopP = findViewById(R.id.labelTopP)
        labelTopK = findViewById(R.id.labelTopK)

        // Tool Toggles
        switchSms = findViewById(R.id.switchSms)
        switchAlarm = findViewById(R.id.switchAlarm)
        switchCalendar = findViewById(R.id.switchCalendar)
        switchTodo = findViewById(R.id.switchTodo)
        switchShopping = findViewById(R.id.switchShopping)
        switchPlaces = findViewById(R.id.switchPlaces)
        switchNavigation = findViewById(R.id.switchNavigation)
        switchTransport = findViewById(R.id.switchTransport)
        switchWeather = findViewById(R.id.switchWeather)
        switchCalculator = findViewById(R.id.switchCalculator)
        switchWorkerQueue = findViewById(R.id.switchWorkerQueue)
        switchDeepResearch = findViewById(R.id.switchDeepResearch)

        // Buttons
        btnRefreshOrchestratorModels = findViewById(R.id.btnRefreshOrchestratorModels)
        btnRefreshWorkerModels = findViewById(R.id.btnRefreshWorkerModels)
        btnSave = findViewById(R.id.btnSave)
        btnBatteryOptimization = findViewById(R.id.btnBatteryOptimization)
        btnOverlayPermission = findViewById(R.id.btnOverlayPermission)
        btnBackgroundLocation = findViewById(R.id.btnBackgroundLocation)
        btnExportSettings = findViewById(R.id.btnExportSettings)
        btnImportSettings = findViewById(R.id.btnImportSettings)
    }

    private fun setupToolbar() {
        val toolbar = findViewById<MaterialToolbar>(R.id.toolbar)
        toolbar.setNavigationOnClickListener { finish() }
    }

    private fun setupSliderListeners() {
        sliderTemperature.addOnChangeListener { _, value, _ ->
            labelTemperature.text = String.format("%.1f", value)
        }
        sliderMaxTokens.addOnChangeListener { _, value, _ ->
            labelMaxTokens.text = value.toInt().toString()
        }
        sliderTopP.addOnChangeListener { _, value, _ ->
            labelTopP.text = String.format("%.2f", value)
        }
        sliderTopK.addOnChangeListener { _, value, _ ->
            labelTopK.text = value.toInt().toString()
        }
    }

    private fun setupProviderSpinners() {
        val providerAdapter = ArrayAdapter(
            this,
            android.R.layout.simple_spinner_item,
            providerDisplayNames
        ).apply {
            setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
        }

        spinnerOrchestratorProvider.adapter = providerAdapter
        spinnerWorkerProvider.adapter = providerAdapter

        spinnerOrchestratorProvider.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, pos: Int, id: Long) {}
            override fun onNothingSelected(parent: AdapterView<*>?) {}
        }

        spinnerWorkerProvider.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, pos: Int, id: Long) {}
            override fun onNothingSelected(parent: AdapterView<*>?) {}
        }

        // Deep Research Provider spinner
        val deepResearchAdapter = ArrayAdapter(
            this,
            android.R.layout.simple_spinner_item,
            deepResearchProviderDisplayNames
        ).apply {
            setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
        }
        spinnerDeepResearchProvider.adapter = deepResearchAdapter
    }

    private fun setupButtons() {
        btnRefreshOrchestratorModels.setOnClickListener {
            refreshModels("orchestrator")
        }

        btnRefreshWorkerModels.setOnClickListener {
            refreshModels("worker")
        }

        btnSave.setOnClickListener {
            saveSettings()
        }

        btnBatteryOptimization.setOnClickListener {
            openBatteryOptimizationSettings()
        }

        btnOverlayPermission.setOnClickListener {
            openOverlaySettings()
        }

        btnBackgroundLocation.setOnClickListener {
            openBackgroundLocationSettings()
        }

        btnExportSettings.setOnClickListener {
            exportResultsLauncher.launch("personal_ai_settings.json")
        }

        btnImportSettings.setOnClickListener {
            importResultsLauncher.launch("application/json")
        }
    }

    private fun setupToolToggles() {
        // SMS
        switchSms.setOnCheckedChangeListener { buttonView, isChecked ->
            if (isChecked && !hasPermissions(Manifest.permission.SEND_SMS, Manifest.permission.READ_CONTACTS)) {
                buttonView.isChecked = false
                requestPermissionLauncher.launch(arrayOf(Manifest.permission.SEND_SMS, Manifest.permission.READ_CONTACTS))
            }
        }

        // Calendar
        switchCalendar.setOnCheckedChangeListener { buttonView, isChecked ->
            if (isChecked && !hasPermissions(Manifest.permission.READ_CALENDAR, Manifest.permission.WRITE_CALENDAR)) {
                buttonView.isChecked = false
                requestPermissionLauncher.launch(arrayOf(Manifest.permission.READ_CALENDAR, Manifest.permission.WRITE_CALENDAR))
            }
        }

        // Alarm (Schedule Exact Alarm)
        switchAlarm.setOnCheckedChangeListener { buttonView, isChecked ->
            if (isChecked) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    val alarmManager = getSystemService(Context.ALARM_SERVICE) as AlarmManager
                    if (!alarmManager.canScheduleExactAlarms()) {
                        buttonView.isChecked = false
                        Toast.makeText(this, "Przełącznik otworzy ustawienia alarmów. Zezwól na alarmy.", Toast.LENGTH_LONG).show()
                        val intent = Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM)
                        startActivity(intent)
                    }
                }
            }
        }

        // Location Services
        val locationSwitches = listOf(switchPlaces, switchTransport, switchWeather)
        locationSwitches.forEach { switch ->
            switch.setOnCheckedChangeListener { buttonView, isChecked ->
                if (isChecked && !hasPermissions(Manifest.permission.ACCESS_FINE_LOCATION)) {
                    buttonView.isChecked = false
                    requestPermissionLauncher.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
                }
            }
        }

        // Navigation - wymaga dodatkowo uprawnienia SYSTEM_ALERT_WINDOW (dla Android 10+)
        switchNavigation.setOnCheckedChangeListener { buttonView, isChecked ->
            if (isChecked) {
                // Sprawdź lokalizację
                if (!hasPermissions(Manifest.permission.ACCESS_FINE_LOCATION)) {
                    buttonView.isChecked = false
                    requestPermissionLauncher.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
                    return@setOnCheckedChangeListener
                }
                
                // Sprawdź uprawnienie do nakładek (wymagane dla nawigacji z tła na Android 10+)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                    if (!Settings.canDrawOverlays(this)) {
                        buttonView.isChecked = false
                        Toast.makeText(this, "Nawigacja wymaga uprawnienia 'Wyświetlanie nad innymi aplikacjami'. Kliknij przycisk poniżej, aby je włączyć.", Toast.LENGTH_LONG).show()
                        openOverlaySettings()
                    }
                }
            }
        }
    }

    private fun hasPermissions(vararg permissions: String): Boolean {
        return permissions.all {
            ContextCompat.checkSelfPermission(this, it) == PackageManager.PERMISSION_GRANTED
        }
    }

    private fun loadSettings() {
        lifecycleScope.launch {
            currentSettings = settingsManager.getSettings()
            populateUI(currentSettings)
        }
    }

    private fun populateUI(settings: AppSettings) {
        // API Keys
        editGeminiKey.setText(settings.geminiApiKey)
        editOpenRouterKey.setText(settings.openRouterApiKey)
        editPerplexityKey.setText(settings.perplexityApiKey)
        editJinaKey.setText(settings.jinaApiKey)
        editDirectionsKey.setText(settings.googleDirectionsApiKey)
        editNotionKey.setText(settings.notionApiKey)
        editNotionParentPageId.setText(settings.notionParentPageId)
        editSerperKey.setText(settings.serperApiKey)
        editFirecrawlKey.setText(settings.firecrawlApiKey)
        editAzureKey.setText(settings.azureTtsApiKey)
        editAzureRegion.setText(settings.azureTtsRegion)

        // Provider selection
        val orchIndex = providerNames.indexOf(settings.orchestratorProvider).coerceAtLeast(0)
        spinnerOrchestratorProvider.setSelection(orchIndex)
        val workerIndex = providerNames.indexOf(settings.workerProvider).coerceAtLeast(0)
        spinnerWorkerProvider.setSelection(workerIndex)

        // Deep Research provider selection
        val drIndex = deepResearchProviderNames.indexOf(settings.deepResearchProvider).coerceAtLeast(0)
        spinnerDeepResearchProvider.setSelection(drIndex)

        // Set model spinners with current model as single item
        setModelSpinner(spinnerOrchestratorModel, settings.orchestratorModel)
        setModelSpinner(spinnerWorkerModel, settings.workerModel)

        // LLM Params
        sliderTemperature.value = settings.temperature
        labelTemperature.text = String.format("%.1f", settings.temperature)
        sliderMaxTokens.value = settings.maxOutputTokens.toFloat()
        labelMaxTokens.text = settings.maxOutputTokens.toString()
        sliderTopP.value = settings.topP
        labelTopP.text = String.format("%.2f", settings.topP)
        sliderTopK.value = settings.topK.toFloat()
        labelTopK.text = settings.topK.toString()

        // Tool Toggles
        switchSms.isChecked = settings.toolSmsEnabled
        switchAlarm.isChecked = settings.toolAlarmEnabled
        switchCalendar.isChecked = settings.toolCalendarEnabled
        switchTodo.isChecked = settings.toolTodoEnabled
        switchShopping.isChecked = settings.toolShoppingEnabled
        switchPlaces.isChecked = settings.toolPlacesEnabled
        switchNavigation.isChecked = settings.toolNavigationEnabled
        switchTransport.isChecked = settings.toolTransportEnabled
        switchWeather.isChecked = settings.toolWeatherEnabled
        switchCalculator.isChecked = settings.toolCalculatorEnabled
        switchWorkerQueue.isChecked = settings.toolWorkerQueueEnabled
        switchDeepResearch.isChecked = settings.toolDeepResearchEnabled
    }

    private fun setModelSpinner(spinner: Spinner, currentModel: String) {
        val adapter = ArrayAdapter(
            this,
            android.R.layout.simple_spinner_item,
            arrayOf(currentModel)
        ).apply {
            setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
        }
        spinner.adapter = adapter
        spinner.setSelection(0)
    }

    private fun refreshModels(target: String) {
        val providerSpinner = if (target == "orchestrator") spinnerOrchestratorProvider else spinnerWorkerProvider
        val modelSpinner = if (target == "orchestrator") spinnerOrchestratorModel else spinnerWorkerModel
        val providerName = providerNames[providerSpinner.selectedItemPosition]

        val apiKey = when (providerName) {
            "gemini" -> editGeminiKey.text.toString()
            "openrouter" -> editOpenRouterKey.text.toString()
            else -> ""
        }

        if (apiKey.isBlank()) {
            Toast.makeText(this, "Please enter an API key for $providerName first", Toast.LENGTH_SHORT).show()
            return
        }

        lifecycleScope.launch {
            try {
                val provider = LlmProviderFactory.create(providerName, apiKey)
                val models = provider.listModels()
                val modelNames = models.map { it.id }.toTypedArray()

                runOnUiThread {
                    val adapter = ArrayAdapter(
                        this@SettingsActivity,
                        android.R.layout.simple_spinner_item,
                        modelNames
                    ).apply {
                        setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
                    }
                    modelSpinner.adapter = adapter

                    // Try to select the current model
                    val currentModel = if (target == "orchestrator") currentSettings.orchestratorModel else currentSettings.workerModel
                    val index = modelNames.indexOf(currentModel)
                    if (index >= 0) modelSpinner.setSelection(index)

                    Toast.makeText(this@SettingsActivity, "Loaded ${models.size} models", Toast.LENGTH_SHORT).show()
                }
            } catch (e: Exception) {
                runOnUiThread {
                    Toast.makeText(this@SettingsActivity, "Error loading models: ${e.message}", Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    private fun getSettingsFromUI(): AppSettings {
        return AppSettings(
            geminiApiKey = editGeminiKey.text.toString().trim(),
            openRouterApiKey = editOpenRouterKey.text.toString().trim(),
            perplexityApiKey = editPerplexityKey.text.toString().trim(),
            jinaApiKey = editJinaKey.text.toString().trim(),
            googleDirectionsApiKey = editDirectionsKey.text.toString().trim(),
            notionApiKey = editNotionKey.text.toString().trim(),

            notionParentPageId = editNotionParentPageId.text.toString().trim(),
            serperApiKey = editSerperKey.text.toString().trim(),
            firecrawlApiKey = editFirecrawlKey.text.toString().trim(),
            azureTtsApiKey = editAzureKey.text.toString().trim(),
            azureTtsRegion = editAzureRegion.text.toString().trim(),

            orchestratorProvider = providerNames[spinnerOrchestratorProvider.selectedItemPosition],
            orchestratorModel = spinnerOrchestratorModel.selectedItem?.toString() ?: "gemini-2.0-flash",
            workerProvider = providerNames[spinnerWorkerProvider.selectedItemPosition],
            workerModel = spinnerWorkerModel.selectedItem?.toString() ?: "gemini-2.0-flash",

            deepResearchProvider = deepResearchProviderNames[spinnerDeepResearchProvider.selectedItemPosition],

            temperature = sliderTemperature.value,
            maxOutputTokens = sliderMaxTokens.value.toInt(),
            topP = sliderTopP.value,
            topK = sliderTopK.value.toInt(),

            toolSmsEnabled = switchSms.isChecked,
            toolAlarmEnabled = switchAlarm.isChecked,
            toolCalendarEnabled = switchCalendar.isChecked,
            toolTodoEnabled = switchTodo.isChecked,
            toolShoppingEnabled = switchShopping.isChecked,
            toolPlacesEnabled = switchPlaces.isChecked,
            toolNavigationEnabled = switchNavigation.isChecked,
            toolTransportEnabled = switchTransport.isChecked,
            toolWeatherEnabled = switchWeather.isChecked,
            toolCalculatorEnabled = switchCalculator.isChecked,
            toolWorkerQueueEnabled = switchWorkerQueue.isChecked,
            toolDeepResearchEnabled = switchDeepResearch.isChecked
        )
    }

    private fun saveSettings() {
        val settings = getSettingsFromUI()

        lifecycleScope.launch {
            settingsManager.saveSettings(settings)
            currentSettings = settings
            runOnUiThread {
                Toast.makeText(this@SettingsActivity, "Settings saved", Toast.LENGTH_SHORT).show()
            }
        }
    }
    private fun openBatteryOptimizationSettings() {
        val intent = Intent(android.provider.Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
        startActivity(intent)
    }

    private fun openOverlaySettings() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            val intent = Intent(
                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                Uri.parse("package:$packageName")
            )
            startActivity(intent)
        } else {
            Toast.makeText(this, "Twoja wersja Androida nie wymaga ręcznej aktywacji nakładek.", Toast.LENGTH_SHORT).show()
        }
    }

    private fun openBackgroundLocationSettings() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            // Background location must be requested via standard permission UI
            // but for Android 11+ it must be "One time" -> "Allow in settings" flow
            Toast.makeText(this, "Wybierz 'Zezwalaj zawsze' w ustawieniach lokalizacji.", Toast.LENGTH_LONG).show()
            val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                data = Uri.fromParts("package", packageName, null)
            }
            startActivity(intent)
        } else {
            Toast.makeText(this, "Twoja wersja Androida nie wymaga osobnego ustawienia dla tła.", Toast.LENGTH_SHORT).show()
        }
    }


    private fun exportSettingsFile(uri: Uri) {
        try {
            val settings = getSettingsFromUI()
            val json = settingsManager.exportSettingsToJson(settings)
            contentResolver.openOutputStream(uri)?.use { stream ->
                stream.write(json.toByteArray())
            }
            Toast.makeText(this, "Settings exported successfully", Toast.LENGTH_SHORT).show()
        } catch (e: Exception) {
            Toast.makeText(this, "Export failed: ${e.message}", Toast.LENGTH_LONG).show()
        }
    }

    private fun importSettingsFile(uri: Uri) {
        try {
            val json = contentResolver.openInputStream(uri)?.use { stream ->
                stream.bufferedReader().use { it.readText() }
            } ?: throw Exception("Could not read file")

            val newSettings = settingsManager.importSettingsFromJson(json)
            
            lifecycleScope.launch {
                settingsManager.saveSettings(newSettings)
                currentSettings = newSettings
                runOnUiThread {
                    populateUI(newSettings)
                    Toast.makeText(this@SettingsActivity, "Settings imported successfully", Toast.LENGTH_SHORT).show()
                }
            }
        } catch (e: Exception) {
            Toast.makeText(this, "Import failed: ${e.message}", Toast.LENGTH_LONG).show()
        }
    }
}
