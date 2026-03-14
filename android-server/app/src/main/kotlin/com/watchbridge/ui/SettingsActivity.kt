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
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import com.google.android.material.appbar.MaterialToolbar
import com.google.android.material.button.MaterialButton
import com.google.android.material.switchmaterial.SwitchMaterial
import com.google.android.material.textfield.TextInputEditText
import com.watchbridge.R
import com.watchbridge.settings.AppSettings
import com.watchbridge.settings.SettingsManager
import com.watchbridge.util.VendorBatteryHelper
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

    // Deep Research Provider
    private lateinit var spinnerDeepResearchProvider: Spinner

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
    private lateinit var btnOrchestratorSettings: MaterialButton
    private lateinit var btnWorkerSettings: MaterialButton
    private lateinit var btnMemoryInspector: MaterialButton
    private lateinit var btnSave: MaterialButton
    private lateinit var btnBatteryOptimization: MaterialButton
    private lateinit var btnVendorBattery: MaterialButton
    private lateinit var btnOverlayPermission: MaterialButton
    private lateinit var btnBackgroundLocation: MaterialButton
    private lateinit var btnExportSettings: MaterialButton
    private lateinit var btnImportSettings: MaterialButton

    private val deepResearchProviderNames = arrayOf("perplexity", "jina")
    private val deepResearchProviderDisplayNames = arrayOf("Perplexity Sonar", "Jina DeepSearch")

    // Permission Launchers
    private val requestPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { permissions ->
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
        setupDeepResearchSpinner()
        setupButtons()
        setupToolToggles()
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

        // Deep Research
        spinnerDeepResearchProvider = findViewById(R.id.spinnerDeepResearchProvider)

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
        btnOrchestratorSettings = findViewById(R.id.btnOrchestratorSettings)
        btnWorkerSettings = findViewById(R.id.btnWorkerSettings)
        btnMemoryInspector = findViewById(R.id.btnMemoryInspector)
        btnSave = findViewById(R.id.btnSave)
        btnBatteryOptimization = findViewById(R.id.btnBatteryOptimization)
        btnVendorBattery = findViewById(R.id.btnVendorBattery)
        btnOverlayPermission = findViewById(R.id.btnOverlayPermission)
        btnBackgroundLocation = findViewById(R.id.btnBackgroundLocation)
        btnExportSettings = findViewById(R.id.btnExportSettings)
        btnImportSettings = findViewById(R.id.btnImportSettings)
    }

    private fun setupToolbar() {
        val toolbar = findViewById<MaterialToolbar>(R.id.toolbar)
        toolbar.setNavigationOnClickListener { finish() }
    }

    private fun setupDeepResearchSpinner() {
        val adapter = ArrayAdapter(
            this,
            android.R.layout.simple_spinner_item,
            deepResearchProviderDisplayNames
        ).apply {
            setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
        }
        spinnerDeepResearchProvider.adapter = adapter
    }

    private fun setupButtons() {
        btnOrchestratorSettings.setOnClickListener {
            startActivity(Intent(this, OrchestratorSettingsActivity::class.java))
        }

        btnWorkerSettings.setOnClickListener {
            startActivity(Intent(this, WorkerSettingsActivity::class.java))
        }

        btnMemoryInspector.setOnClickListener {
            startActivity(Intent(this, MemoryInspectorActivity::class.java))
        }

        btnSave.setOnClickListener {
            saveSettings()
        }

        btnBatteryOptimization.setOnClickListener {
            openBatteryOptimizationSettings()
        }

        btnVendorBattery.setOnClickListener {
            showVendorBatteryDialog()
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

        // Navigation
        switchNavigation.setOnCheckedChangeListener { buttonView, isChecked ->
            if (isChecked) {
                if (!hasPermissions(Manifest.permission.ACCESS_FINE_LOCATION)) {
                    buttonView.isChecked = false
                    requestPermissionLauncher.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
                    return@setOnCheckedChangeListener
                }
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

        // Deep Research provider selection
        val drIndex = deepResearchProviderNames.indexOf(settings.deepResearchProvider).coerceAtLeast(0)
        spinnerDeepResearchProvider.setSelection(drIndex)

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

    private fun getSettingsFromUI(): AppSettings {
        return currentSettings.copy(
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

            deepResearchProvider = deepResearchProviderNames[spinnerDeepResearchProvider.selectedItemPosition],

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

    override fun onResume() {
        super.onResume()
        // Reload when returning from sub-activities to pick up changes
        loadSettings()
    }

    private fun openBatteryOptimizationSettings() {
        val intent = Intent(android.provider.Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
        startActivity(intent)
    }

    private fun showVendorBatteryDialog() {
        val vendorInfo = VendorBatteryHelper.getVendorInfo()
        if (vendorInfo == null) {
            Toast.makeText(
                this,
                "Twój producent (${android.os.Build.MANUFACTURER}) nie wymaga dodatkowych ustawień.",
                Toast.LENGTH_LONG
            ).show()
            return
        }

        val dialog = androidx.appcompat.app.AlertDialog.Builder(this)
            .setTitle(vendorInfo.vendorName)
            .setMessage(vendorInfo.instructions)
            .setPositiveButton("Otwórz ustawienia") { _, _ ->
                if (!VendorBatteryHelper.tryOpenVendorBatterySettings(this)) {
                    Toast.makeText(
                        this,
                        "Nie udało się otworzyć ustawień producenta. Otwórz ręcznie.",
                        Toast.LENGTH_LONG
                    ).show()
                }
            }
            .setNegativeButton("Zamknij", null)
            .create()
        dialog.show()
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
