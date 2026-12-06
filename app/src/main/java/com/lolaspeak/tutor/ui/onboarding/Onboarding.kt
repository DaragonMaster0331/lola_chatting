package com.lolaspeak.tutor.ui.onboarding

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.os.bundleOf
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.ViewModel
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.viewModelScope
import androidx.navigation.fragment.findNavController
import androidx.recyclerview.widget.LinearLayoutManager
import com.lolaspeak.engine.model.CefrLevel
import com.lolaspeak.tutor.R
import com.lolaspeak.tutor.data.repository.ProfileRepository
import com.lolaspeak.tutor.data.settings.SettingsRepository
import com.lolaspeak.tutor.databinding.FragmentLevelBinding
import com.lolaspeak.tutor.databinding.FragmentWelcomeBinding
import com.lolaspeak.tutor.databinding.ItemLevelBinding
import com.lolaspeak.tutor.domain.CompleteOnboardingUseCase
import com.lolaspeak.tutor.domain.PrepareTutorUseCase
import com.lolaspeak.tutor.ui.common.BindingAdapter
import dagger.hilt.android.AndroidEntryPoint
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class OnboardingViewModel @Inject constructor(
    private val completeOnboarding: CompleteOnboardingUseCase,
    private val prepare: PrepareTutorUseCase,
    private val profiles: ProfileRepository,
    private val settings: SettingsRepository,
) : ViewModel() {
    val selected = MutableStateFlow<CefrLevel?>(null)

    /** Start loading the model while the learner reads the welcome screen. */
    fun warmUp() { viewModelScope.launch { runCatching { prepare() } } }

    suspend fun currentLevel(): CefrLevel = settings.current().level

    suspend fun finish(name: String?, fromSettings: Boolean) {
        val level = selected.value ?: return
        if (fromSettings) profiles.setLevel(level) else completeOnboarding(name, level)
    }
}

@AndroidEntryPoint
class WelcomeFragment : Fragment() {
    private var _binding: FragmentWelcomeBinding? = null
    private val binding get() = _binding!!
    private val vm: OnboardingViewModel by viewModels()

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentWelcomeBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        vm.warmUp()
        binding.startButton.setOnClickListener {
            val name = binding.nameInput.text?.toString()?.trim()?.takeIf { it.isNotEmpty() }
            findNavController().navigate(R.id.action_welcome_to_level, bundleOf("userName" to name))
        }
    }

    override fun onDestroyView() { super.onDestroyView(); _binding = null }
}

@AndroidEntryPoint
class LevelFragment : Fragment() {
    private var _binding: FragmentLevelBinding? = null
    private val binding get() = _binding!!
    private val vm: OnboardingViewModel by viewModels()

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentLevelBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val fromSettings = arguments?.getBoolean("fromSettings") == true
        val adapter = BindingAdapter<CefrLevel, ItemLevelBinding>(ItemLevelBinding::inflate, { it.name }) { b, level, _ ->
            b.code.text = level.name
            b.title.text = level.title
            b.description.text = level.description
            b.card.isChecked = vm.selected.value == level
            b.card.setOnClickListener {
                vm.selected.value = level
                binding.continueButton.isEnabled = true
                binding.levelList.adapter?.notifyDataSetChanged()
            }
        }
        binding.levelList.layoutManager = LinearLayoutManager(requireContext())
        binding.levelList.adapter = adapter
        adapter.submitList(CefrLevel.entries.toList())
        if (fromSettings) viewLifecycleOwner.lifecycleScope.launch {
            vm.selected.value = vm.currentLevel(); binding.continueButton.isEnabled = true; adapter.notifyDataSetChanged()
        }
        binding.continueButton.setOnClickListener {
            viewLifecycleOwner.lifecycleScope.launch {
                vm.finish(arguments?.getString("userName"), fromSettings)
                if (fromSettings) findNavController().popBackStack() else findNavController().navigate(R.id.action_level_to_topics)
            }
        }
    }

    override fun onDestroyView() { super.onDestroyView(); _binding = null }
}
