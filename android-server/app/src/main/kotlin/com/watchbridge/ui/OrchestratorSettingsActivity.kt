package com.watchbridge.ui

import android.os.Bundle
import android.view.View
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.google.android.material.appbar.MaterialToolbar
import com.google.android.material.button.MaterialButton
import com.google.android.material.slider.Slider
import com.google.android.material.switchmaterial.SwitchMaterial
import com.watchbridge.R
import com.watchbridge.llm.LlmProviderFactory
import com.watchbridge.settings.AppSettings
import com.watchbridge.settings.SettingsManager
import kotlinx.coroutines.launch

class OrchestratorSettingsActivity : AppCompatActivity() {

    private lateinit var settingsManager: SettingsManager
    private var currentSettings: AppSettings = AppSettings()

    // Provider & Model
    private lateinit var spinnerProvider: Spinner
    private lateinit var spinnerModel: Spinner
    private lateinit var btnRefreshModels: MaterialButton

    // LLM Params
    private lateinit var sliderTemperature: Slider
    private lateinit var sliderMaxTokens: Slider
    private lateinit var sliderTopP: Slider
    private lateinit var sliderTopK: Slider
    private lateinit var labelTemperature: TextView
    private lateinit var labelMaxTokens: TextView
    private lateinit var labelTopP: TextView
    private lateinit var labelTopK: TextView

    // Thinking & Reasoning
    private lateinit var switchThinkingEnabled: SwitchMaterial
    private lateinit var sliderThinkingBudget: Slider
    private lateinit var labelThinkingBudget: TextView
    private lateinit var spinnerReasoningEffort: Spinner

    private lateinit var btnSave: MaterialButton

    private val providerNames = arrayOf("gemini", "openrouter")
    private val providerDisplayNames = arrayOf("Google Gemini", "OpenRouter")
    private val reasoningEffortValues = arrayOf("none", "low", "medium", "high")
    private val reasoningEffortDisplayNames = arrayOf("None", "Low", "Medium", "High")

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_orchestrator_settings)

        settingsManager = SettingsManager(this)

        initViews()
        setupToolbar()
        setupSliderListeners()
        setupProviderSpinner()
        setupReasoningSpinner()
        setupThinkingControls()
        setupButtons()
        loadSettings()
    }

    private fun initViews() {
        spinnerProvider = findViewById(R.id.spinnerProvider)
        spinnerModel = findViewById(R.id.spinnerModel)
        btnRefreshModels = findViewById(R.id.btnRefreshModels)

        sliderTemperature = findViewById(R.id.sliderTemperature)
        sliderMaxTokens = findViewById(R.id.sliderMaxTokens)
        sliderTopP = findViewById(R.id.sliderTopP)
        sliderTopK = findViewById(R.id.sliderTopK)
        labelTemperature = findViewById(R.id.labelTemperature)
        labelMaxTokens = findViewById(R.id.labelMaxTokens)
        labelTopP = findViewById(R.id.labelTopP)
        labelTopK = findViewById(R.id.labelTopK)

        switchThinkingEnabled = findViewById(R.id.switchThinkingEnabled)
        sliderThinkingBudget = findViewById(R.id.sliderThinkingBudget)
        labelThinkingBudget = findViewById(R.id.labelThinkingBudget)
        spinnerReasoningEffort = findViewById(R.id.spinnerReasoningEffort)

        btnSave = findViewById(R.id.btnSave)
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

    private fun setupProviderSpinner() {
        val adapter = ArrayAdapter(this, android.R.layout.simple_spinner_item, providerDisplayNames).apply {
            setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
        }
        spinnerProvider.adapter = adapter
        spinnerProvider.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, pos: Int, id: Long) {}
            override fun onNothingSelected(parent: AdapterView<*>?) {}
        }
    }

    private fun setupReasoningSpinner() {
        val adapter = ArrayAdapter(this, android.R.layout.simple_spinner_item, reasoningEffortDisplayNames).apply {
            setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
        }
        spinnerReasoningEffort.adapter = adapter
    }

    private fun setupThinkingControls() {
        sliderThinkingBudget.addOnChangeListener { _, value, _ ->
            labelThinkingBudget.text = value.toInt().toString()
        }

        switchThinkingEnabled.setOnCheckedChangeListener { _, isChecked ->
            sliderThinkingBudget.isEnabled = isChecked
            if (isChecked) {
                labelThinkingBudget.text = sliderThinkingBudget.value.toInt().toString()
            } else {
                labelThinkingBudget.text = "Off"
            }
        }
    }

    private fun setupButtons() {
        btnRefreshModels.setOnClickListener { refreshModels() }
        btnSave.setOnClickListener { saveSettings() }
    }

    private fun loadSettings() {
        lifecycleScope.launch {
            currentSettings = settingsManager.getSettings()
            populateUI(currentSettings)
        }
    }

    private fun populateUI(settings: AppSettings) {
        // Provider
        val provIndex = providerNames.indexOf(settings.orchestratorProvider).coerceAtLeast(0)
        spinnerProvider.setSelection(provIndex)

        // Model
        setModelSpinner(settings.orchestratorModel)

        // LLM Params
        sliderTemperature.value = settings.orchTemperature
        labelTemperature.text = String.format("%.1f", settings.orchTemperature)
        sliderMaxTokens.value = settings.orchMaxOutputTokens.toFloat()
        labelMaxTokens.text = settings.orchMaxOutputTokens.toString()
        sliderTopP.value = settings.orchTopP
        labelTopP.text = String.format("%.2f", settings.orchTopP)
        sliderTopK.value = settings.orchTopK.toFloat()
        labelTopK.text = settings.orchTopK.toString()

        // Thinking Budget
        val budget = settings.orchThinkingBudget
        when {
            budget == 0 -> {
                switchThinkingEnabled.isChecked = false
                sliderThinkingBudget.isEnabled = false
                sliderThinkingBudget.value = 128f
                labelThinkingBudget.text = "Off"
            }
            budget == -1 -> {
                switchThinkingEnabled.isChecked = true
                sliderThinkingBudget.isEnabled = true
                // Default dynamic — place slider in a reasonable starting point
                sliderThinkingBudget.value = 1024f
                labelThinkingBudget.text = "Dynamic"
            }
            else -> {
                switchThinkingEnabled.isChecked = true
                sliderThinkingBudget.isEnabled = true
                sliderThinkingBudget.value = budget.toFloat().coerceIn(128f, 32768f)
                labelThinkingBudget.text = budget.toString()
            }
        }

        // Reasoning Effort
        val effortIndex = reasoningEffortValues.indexOf(settings.orchReasoningEffort).coerceAtLeast(0)
        spinnerReasoningEffort.setSelection(effortIndex)
    }

    private fun setModelSpinner(currentModel: String) {
        val adapter = ArrayAdapter(this, android.R.layout.simple_spinner_item, arrayOf(currentModel)).apply {
            setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
        }
        spinnerModel.adapter = adapter
        spinnerModel.setSelection(0)
    }

    private fun refreshModels() {
        val providerName = providerNames[spinnerProvider.selectedItemPosition]
        lifecycleScope.launch {
            try {
                val settings = settingsManager.getSettings()
                val apiKey = when (providerName) {
                    "gemini" -> settings.geminiApiKey
                    "openrouter" -> settings.openRouterApiKey
                    else -> ""
                }
                if (apiKey.isBlank()) {
                    runOnUiThread {
                        Toast.makeText(this@OrchestratorSettingsActivity, "Please enter an API key for $providerName in main Settings first", Toast.LENGTH_SHORT).show()
                    }
                    return@launch
                }

                val provider = LlmProviderFactory.create(providerName, apiKey)
                val models = provider.listModels()
                val modelNames = models.map { it.id }.toTypedArray()

                runOnUiThread {
                    val adapter = ArrayAdapter(this@OrchestratorSettingsActivity, android.R.layout.simple_spinner_item, modelNames).apply {
                        setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
                    }
                    spinnerModel.adapter = adapter
                    val index = modelNames.indexOf(currentSettings.orchestratorModel)
                    if (index >= 0) spinnerModel.setSelection(index)
                    Toast.makeText(this@OrchestratorSettingsActivity, "Loaded ${models.size} models", Toast.LENGTH_SHORT).show()
                }
            } catch (e: Exception) {
                runOnUiThread {
                    Toast.makeText(this@OrchestratorSettingsActivity, "Error loading models: ${e.message}", Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    private fun getThinkingBudget(): Int {
        return when {
            !switchThinkingEnabled.isChecked -> 0
            // If the slider value matches the "dynamic" starting point and was never moved
            // We treat -1 (dynamic) as the default state
            else -> {
                val sliderVal = sliderThinkingBudget.value.toInt()
                sliderVal
            }
        }
    }

    private fun saveSettings() {
        lifecycleScope.launch {
            val updated = currentSettings.copy(
                orchestratorProvider = providerNames[spinnerProvider.selectedItemPosition],
                orchestratorModel = spinnerModel.selectedItem?.toString() ?: "gemini-2.0-flash",
                orchTemperature = sliderTemperature.value,
                orchMaxOutputTokens = sliderMaxTokens.value.toInt(),
                orchTopP = sliderTopP.value,
                orchTopK = sliderTopK.value.toInt(),
                orchThinkingBudget = getThinkingBudget(),
                orchReasoningEffort = reasoningEffortValues[spinnerReasoningEffort.selectedItemPosition]
            )
            settingsManager.saveSettings(updated)
            currentSettings = updated
            runOnUiThread {
                Toast.makeText(this@OrchestratorSettingsActivity, "Orchestrator settings saved", Toast.LENGTH_SHORT).show()
            }
        }
    }
}
