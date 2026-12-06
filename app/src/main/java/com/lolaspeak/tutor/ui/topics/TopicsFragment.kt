package com.lolaspeak.tutor.ui.topics

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.os.bundleOf
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.ViewModel
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.viewModelScope
import androidx.navigation.fragment.findNavController
import androidx.recyclerview.widget.GridLayoutManager
import com.lolaspeak.tutor.R
import com.lolaspeak.tutor.data.db.ConversationEntity
import com.lolaspeak.tutor.data.db.TopicEntity
import com.lolaspeak.tutor.data.repository.ConversationRepository
import com.lolaspeak.tutor.data.repository.ProfileRepository
import com.lolaspeak.tutor.data.repository.TopicRepository
import com.lolaspeak.tutor.data.repository.VocabularyRepository
import com.lolaspeak.tutor.data.settings.SettingsRepository
import com.lolaspeak.tutor.databinding.FragmentTopicsBinding
import com.lolaspeak.tutor.databinding.ItemTopicBinding
import com.lolaspeak.tutor.domain.PrepareTutorUseCase
import com.lolaspeak.tutor.domain.StartConversationUseCase
import com.lolaspeak.tutor.ui.common.BindingAdapter
import com.lolaspeak.tutor.ui.common.TopicIcons
import com.lolaspeak.tutor.ui.common.collectWhileStarted
import com.lolaspeak.tutor.ui.common.toast
import dagger.hilt.android.AndroidEntryPoint
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class TopicsViewModel @Inject constructor(
    topics: TopicRepository,
    vocabulary: VocabularyRepository,
    private val conversations: ConversationRepository,
    private val profiles: ProfileRepository,
    private val settings: SettingsRepository,
    private val prepare: PrepareTutorUseCase,
    private val start: StartConversationUseCase,
) : ViewModel() {
    val topics: Flow<List<TopicEntity>> = topics.observeTopics()
    val dueCount: Flow<Int> = vocabulary.observeDueCount()
    val openConversation: Flow<ConversationEntity?> = conversations.observeOpenConversation()
    val profile = profiles.observe()
    val selected = MutableStateFlow<Set<String>>(emptySet())

    init {
        // Seeds the topic table on first launch and warms up the engine.
        viewModelScope.launch {
            runCatching { prepare() }
            if (selected.value.isEmpty()) selected.value = settings.current().lastTopics.toSet()
        }
    }

    suspend fun needsOnboarding(): Boolean = !profiles.ensure().onboardingDone

    fun toggle(id: String) {
        val s = selected.value
        selected.value = when {
            id == "free" -> if ("free" in s) emptySet() else setOf("free")
            id in s -> s - id
            else -> (s - "free") + id
        }
    }

    suspend fun startConversation(): Long = start(selected.value.toList().ifEmpty { listOf("free") })
}

@AndroidEntryPoint
class TopicsFragment : Fragment() {
    private var _binding: FragmentTopicsBinding? = null
    private val binding get() = _binding!!
    private val vm: TopicsViewModel by viewModels()

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentTopicsBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        viewLifecycleOwner.lifecycleScope.launch {
            if (vm.needsOnboarding()) findNavController().navigate(R.id.action_topics_to_welcome)
        }
        val adapter = BindingAdapter<TopicEntity, ItemTopicBinding>(ItemTopicBinding::inflate, { it.id }) { b, t, _ ->
            b.icon.text = TopicIcons.emoji(t.icon)
            b.name.text = t.name
            b.card.isChecked = t.id in vm.selected.value
            b.card.setOnClickListener { vm.toggle(t.id) }
        }
        binding.topicList.layoutManager = GridLayoutManager(requireContext(), 3)
        binding.topicList.adapter = adapter
        collectWhileStarted(vm.topics) { adapter.submitList(it) }
        collectWhileStarted(vm.selected) { adapter.notifyDataSetChanged() }
        collectWhileStarted(vm.profile) { p ->
            binding.greeting.text = p?.name?.let { "Hi $it! " + getString(R.string.topics_title) } ?: getString(R.string.topics_title)
        }
        collectWhileStarted(vm.openConversation) { open ->
            binding.continueButton.isVisible = open != null
            binding.continueButton.text = open?.let { getString(R.string.topics_continue_last) + " · " + it.title } ?: ""
            binding.continueButton.setOnClickListener {
                open?.let { findNavController().navigate(R.id.action_topics_to_conversation, bundleOf("conversationId" to it.id)) }
            }
        }
        collectWhileStarted(vm.dueCount) { n ->
            binding.reviewButton.isVisible = n > 0
            binding.reviewButton.text = getString(R.string.topics_review_due, n)
        }
        binding.reviewButton.setOnClickListener { findNavController().navigate(R.id.vocabularyFragment) }
        binding.startButton.setOnClickListener {
            binding.startButton.isEnabled = false
            viewLifecycleOwner.lifecycleScope.launch {
                runCatching { vm.startConversation() }
                    .onSuccess { findNavController().navigate(R.id.action_topics_to_conversation, bundleOf("conversationId" to it)) }
                    .onFailure { toast(it.message ?: "Could not start") }
                _binding?.startButton?.isEnabled = true
            }
        }
    }

    override fun onDestroyView() { super.onDestroyView(); _binding = null }
}
