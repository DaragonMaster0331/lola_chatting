package com.lolaspeak.tutor.ui.settings

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.ViewModel
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.viewModelScope
import com.google.android.material.button.MaterialButton
import com.google.android.material.button.MaterialButtonToggleGroup
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.lolaspeak.engine.model.CefrLevel
import com.lolaspeak.engine.model.ConversationDifficulty
import com.lolaspeak.engine.model.CorrectionFrequency
import com.lolaspeak.engine.model.ResponseComplexity
import com.lolaspeak.tutor.BuildConfig
import com.lolaspeak.tutor.R
import com.lolaspeak.tutor.data.engine.EngineProvider
import com.lolaspeak.tutor.data.engine.UnderstandingMode
import com.lolaspeak.tutor.data.repository.ProfileRepository
import com.lolaspeak.tutor.data.settings.AppSettings
import com.lolaspeak.tutor.data.settings.SettingsRepository
import com.lolaspeak.tutor.databinding.FragmentSettingsBinding
import com.lolaspeak.tutor.domain.ResetProgressUseCase
import com.lolaspeak.tutor.ui.common.toast
import dagger.hilt.android.AndroidEntryPoint
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val settings: SettingsRepository,
    private val profiles: ProfileRepository,
    private val engines: EngineProvider,
    private val resetProgress: ResetProgressUseCase,
) : ViewModel() {
    suspend fun current(): AppSettings = settings.current()
    suspend fun name(): String? = profiles.ensure().name
    fun update(transform: (AppSettings) -> AppSettings) = viewModelScope.launch { settings.update(transform) }
    fun setLevel(level: CefrLevel) = viewModelScope.launch { profiles.setLevel(level) }
    fun setName(name: String) = viewModelScope.launch { profiles.setName(name) }
    suspend fun reset() = resetProgress()
    suspend fun diagnostics(): String {
        val rt = engines.get()
        val mode = if (rt.mode == UnderstandingMode.SEMANTIC_MODEL) "semantic model" else "lexical fallback"
        val grammar = rt.grammarModel?.let { "grammar model $it" } ?: "grammar rules only"
        return "Engine: ${rt.implementation} (libengine.so) · understanding: $mode · $grammar · loaded in ${rt.loadMillis} ms · ${rt.precomputedVectors + rt.computedVectors} cached vectors"
    }
}

@AndroidEntryPoint
class SettingsFragment : Fragment() {
    private var _binding: FragmentSettingsBinding? = null
    private val binding get() = _binding!!
    private val vm: SettingsViewModel by viewModels()

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentSettingsBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        viewLifecycleOwner.lifecycleScope.launch {
            val s = vm.current()
            binding.name.setText(vm.name().orEmpty())
            binding.name.setOnFocusChangeListener { _, focused -> if (!focused) vm.setName(binding.name.text?.toString().orEmpty()) }

            toggles(binding.levelGroup, CefrLevel.entries.map { it.name }, s.level.ordinal) { vm.setLevel(CefrLevel.entries[it]) }
            toggles(binding.correctionGroup, resources.getStringArray(R.array.correction_options).toList(), s.corrections.ordinal) { i ->
                vm.update { it.copy(corrections = CorrectionFrequency.entries[i]) }
            }
            toggles(binding.complexityGroup, resources.getStringArray(R.array.complexity_options).toList(), s.complexity.ordinal) { i ->
                vm.update { it.copy(complexity = ResponseComplexity.entries[i]) }
            }
            toggles(binding.difficultyGroup, resources.getStringArray(R.array.difficulty_options).toList(), s.difficulty.ordinal) { i ->
                vm.update { it.copy(difficulty = ConversationDifficulty.entries[i]) }
            }
            binding.lengthSlider.value = s.sessionLength.coerceIn(8, 30).let { it - it % 2 }.toFloat()
            binding.lengthLabel.text = "${getString(R.string.settings_length)}: ${s.sessionLength}"
            binding.lengthSlider.addOnChangeListener { _, value, fromUser ->
                if (!fromUser) return@addOnChangeListener
                binding.lengthLabel.text = "${getString(R.string.settings_length)}: ${value.toInt()}"
                vm.update { it.copy(sessionLength = value.toInt()) }
            }
            binding.minorSwitch.isChecked = s.showMinorCorrections
            binding.minorSwitch.setOnCheckedChangeListener { _, c -> vm.update { it.copy(showMinorCorrections = c) } }
            binding.aiGrammarSwitch.isChecked = s.aiGrammar
            binding.aiGrammarSwitch.setOnCheckedChangeListener { _, c -> vm.update { it.copy(aiGrammar = c) } }
            binding.ttsSwitch.isChecked = s.ttsEnabled
            binding.ttsSwitch.setOnCheckedChangeListener { _, c -> vm.update { it.copy(ttsEnabled = c) } }
            binding.rateSlider.value = (Math.round(s.speechRate * 10) / 10f).coerceIn(0.5f, 1.5f)
            binding.rateSlider.addOnChangeListener { _, value, fromUser -> if (fromUser) vm.update { it.copy(speechRate = value) } }
            binding.about.text = getString(R.string.settings_about, BuildConfig.VERSION_NAME) + "\n" + runCatching { vm.diagnostics() }.getOrDefault("")
        }
        binding.resetButton.setOnClickListener {
            MaterialAlertDialogBuilder(requireContext())
                .setMessage(R.string.settings_reset_confirm)
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.delete) { _, _ ->
                    viewLifecycleOwner.lifecycleScope.launch { vm.reset(); toast("Progress reset") }
                }
                .show()
        }
    }

    override fun onPause() {
        super.onPause()
        _binding?.let { vm.setName(it.name.text?.toString().orEmpty()) }
    }

    private fun toggles(group: MaterialButtonToggleGroup, labels: List<String>, selected: Int, onSelect: (Int) -> Unit) {
        group.removeAllViews()
        labels.forEachIndexed { i, label ->
            val button = MaterialButton(requireContext(), null, com.google.android.material.R.attr.materialButtonOutlinedStyle).apply {
                id = View.generateViewId()
                text = label
                isAllCaps = false
                minWidth = 0
                minimumWidth = 0
                setPadding(8, paddingTop, 8, paddingBottom)
            }
            group.addView(button, android.widget.LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            if (i == selected) group.check(button.id)
        }
        group.addOnButtonCheckedListener { _, checkedId, isChecked ->
            if (!isChecked) return@addOnButtonCheckedListener
            val index = (0 until group.childCount).firstOrNull { group.getChildAt(it).id == checkedId } ?: return@addOnButtonCheckedListener
            onSelect(index)
        }
    }

    override fun onDestroyView() { super.onDestroyView(); _binding = null }
}
