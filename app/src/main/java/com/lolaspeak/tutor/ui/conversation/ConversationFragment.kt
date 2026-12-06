package com.lolaspeak.tutor.ui.conversation

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Typeface
import android.os.Bundle
import android.speech.SpeechRecognizer
import android.text.SpannableString
import android.text.Spanned
import android.text.style.BackgroundColorSpan
import android.text.style.StyleSpan
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.chip.Chip
import com.lolaspeak.tutor.R
import com.lolaspeak.tutor.data.engine.UnderstandingMode
import com.lolaspeak.tutor.data.repository.ChatMessage
import com.lolaspeak.tutor.data.repository.ConversationRepository
import com.lolaspeak.tutor.data.settings.AppSettings
import com.lolaspeak.tutor.data.settings.SettingsRepository
import com.lolaspeak.tutor.databinding.FragmentConversationBinding
import com.lolaspeak.tutor.databinding.ItemMessageBotBinding
import com.lolaspeak.tutor.databinding.ItemMessageUserBinding
import com.lolaspeak.tutor.domain.EndConversationUseCase
import com.lolaspeak.tutor.domain.PrepareTutorUseCase
import com.lolaspeak.tutor.domain.SendMessageUseCase
import com.lolaspeak.tutor.domain.StartConversationUseCase
import com.lolaspeak.tutor.ui.common.collectWhileStarted
import com.lolaspeak.tutor.ui.common.toast
import dagger.hilt.android.AndroidEntryPoint
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.launch
import javax.inject.Inject

data class ConversationUiState(
    val loading: Boolean = true,
    val conversationId: Long? = null,
    val sending: Boolean = false,
    val ended: Boolean = false,
    val summary: String? = null,
    val suggestions: List<String> = emptyList(),
    val semanticMode: Boolean = true,
    val error: String? = null,
)

@HiltViewModel
@OptIn(ExperimentalCoroutinesApi::class)
class ConversationViewModel @Inject constructor(
    savedState: SavedStateHandle,
    private val repository: ConversationRepository,
    private val prepare: PrepareTutorUseCase,
    private val startConversation: StartConversationUseCase,
    private val sendMessage: SendMessageUseCase,
    private val endConversation: EndConversationUseCase,
    settings: SettingsRepository,
) : ViewModel() {
    private val _state = MutableStateFlow(ConversationUiState())
    val state: StateFlow<ConversationUiState> = _state.asStateFlow()
    val settings: Flow<AppSettings> = settings.settings
    /** Tutor messages to read aloud (when TTS is on). */
    val spoken = MutableSharedFlow<String>(extraBufferCapacity = 4)

    private val conversationId = MutableStateFlow<Long?>(null)
    val messages: Flow<List<ChatMessage>> = conversationId.filterNotNull().flatMapLatest { repository.observeMessages(it) }

    init {
        val requested = savedState.get<Long>("conversationId") ?: -1L
        viewModelScope.launch {
            runCatching {
                val rt = prepare()
                val id = if (requested > 0) requested else repository.openConversation()?.id ?: startConversation(emptyList())
                val conv = repository.conversation(id)
                conversationId.value = id
                _state.value = _state.value.copy(
                    loading = false, conversationId = id, ended = conv?.ended == true,
                    summary = conv?.takeIf { it.ended }?.let { "${it.learnerTurns}|${it.corrections}|${it.newWords}" },
                    suggestions = if (conv?.ended == true) emptyList() else repository.currentQuestionSuggestions(id),
                    semanticMode = rt.mode == UnderstandingMode.SEMANTIC_MODEL,
                )
            }.onFailure { _state.value = _state.value.copy(loading = false, error = it.message) }
        }
    }

    fun send(text: String) {
        val id = _state.value.conversationId ?: return
        if (_state.value.sending || _state.value.ended || text.isBlank()) return
        _state.value = _state.value.copy(sending = true, suggestions = emptyList())
        viewModelScope.launch {
            runCatching { sendMessage(id, text) }
                .onSuccess { r ->
                    if (r == null) { _state.value = _state.value.copy(sending = false); return@onSuccess }
                    spoken.tryEmit(r.message.text)
                    _state.value = _state.value.copy(
                        sending = false, ended = r.ended, suggestions = if (r.ended) emptyList() else r.suggestions,
                        summary = r.summary?.let { "${it.learnerTurns}|${it.corrections}|${it.newWords}" },
                    )
                }
                .onFailure { _state.value = _state.value.copy(sending = false, error = it.message) }
        }
    }

    fun end() {
        val id = _state.value.conversationId ?: return
        viewModelScope.launch {
            val r = runCatching { endConversation(id) }.getOrNull() ?: return@launch
            spoken.tryEmit(r.message.text)
            _state.value = _state.value.copy(ended = true, suggestions = emptyList(),
                summary = r.summary?.let { "${it.learnerTurns}|${it.corrections}|${it.newWords}" })
        }
    }

    fun newConversation() {
        _state.value = ConversationUiState(loading = true)
        viewModelScope.launch {
            runCatching { startConversation(emptyList()) }.onSuccess { id ->
                conversationId.value = id
                _state.value = ConversationUiState(loading = false, conversationId = id, suggestions = repository.currentQuestionSuggestions(id),
                    semanticMode = runCatching { prepare().mode == UnderstandingMode.SEMANTIC_MODEL }.getOrDefault(true))
            }.onFailure { _state.value = _state.value.copy(loading = false, error = it.message) }
        }
    }

    fun consumeError() { _state.value = _state.value.copy(error = null) }
}

@AndroidEntryPoint
class ConversationFragment : Fragment() {
    companion object { private const val MENU_END = 4242 }
    private var _binding: FragmentConversationBinding? = null
    private val binding get() = _binding!!
    private val vm: ConversationViewModel by viewModels()
    private var speechIn: SpeechInput? = null
    private var speechOut: SpeechOutput? = null
    private var settings = AppSettings()
    private val adapter = MessageAdapter(onSpeak = { speechOut?.speak(it, settings.speechRate) })

    private val micPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) speechIn?.start() else toast(getString(R.string.chat_mic_denied))
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentConversationBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        binding.messageList.layoutManager = LinearLayoutManager(requireContext()).apply { stackFromEnd = true }
        binding.messageList.adapter = adapter
        speechOut = SpeechOutput(requireContext())
        speechIn = SpeechInput(
            requireContext(),
            onPartial = { binding.input.setText(it) },
            onResult = { text -> binding.input.setText(text); binding.input.setSelection(text.length) },
            onState = { listening -> binding.micButton.alpha = if (listening) 0.4f else 1f },
            onError = { code ->
                if (code == SpeechRecognizer.ERROR_CLIENT && speechIn?.isAvailable == false) toast(getString(R.string.chat_speech_unavailable))
            },
        )

        binding.sendButton.setOnClickListener { submit() }
        binding.input.setOnEditorActionListener { _, actionId, _ -> if (actionId == EditorInfo.IME_ACTION_SEND) { submit(); true } else false }
        binding.micButton.setOnClickListener {
            if (ContextCompat.checkSelfPermission(requireContext(), Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) speechIn?.start()
            else micPermission.launch(Manifest.permission.RECORD_AUDIO)
        }
        binding.newButton.setOnClickListener { vm.newConversation() }
        requireActivity().addMenuProvider(object : androidx.core.view.MenuProvider {
            override fun onCreateMenu(menu: android.view.Menu, menuInflater: android.view.MenuInflater) {
                menu.add(0, MENU_END, 100, R.string.chat_end).setShowAsAction(android.view.MenuItem.SHOW_AS_ACTION_IF_ROOM)
            }
            override fun onPrepareMenu(menu: android.view.Menu) {
                menu.findItem(MENU_END)?.isVisible = !vm.state.value.ended && !vm.state.value.loading
            }
            override fun onMenuItemSelected(menuItem: android.view.MenuItem): Boolean =
                if (menuItem.itemId == MENU_END) { vm.end(); true } else false
        }, viewLifecycleOwner, androidx.lifecycle.Lifecycle.State.RESUMED)

        collectWhileStarted(vm.settings) { settings = it }
        collectWhileStarted(vm.messages) { list ->
            adapter.submitList(list) { if (list.isNotEmpty()) _binding?.messageList?.scrollToPosition(list.size - 1) }
        }
        collectWhileStarted(vm.spoken) { if (settings.ttsEnabled) speechOut?.speak(it, settings.speechRate) }
        collectWhileStarted(vm.state) { s -> render(s) }
    }

    private fun render(s: ConversationUiState) {
        requireActivity().invalidateMenu()
        binding.loading.isVisible = s.loading
        binding.modeBanner.isVisible = !s.loading && !s.semanticMode
        binding.inputPanel.isVisible = !s.ended
        binding.endedPanel.isVisible = s.ended
        binding.sendButton.isEnabled = !s.sending
        binding.suggestionScroll.isVisible = s.suggestions.isNotEmpty() && !s.ended
        binding.suggestions.removeAllViews()
        for (text in s.suggestions.take(4)) {
            binding.suggestions.addView(Chip(requireContext()).apply {
                this.text = text
                setOnClickListener { binding.input.setText(text); binding.input.setSelection(text.length) }
            })
        }
        s.summary?.split('|')?.mapNotNull { it.toIntOrNull() }?.takeIf { it.size == 3 }?.let { (turns, corrections, words) ->
            binding.endedSummary.text = getString(R.string.chat_summary, turns, corrections, words)
        }
        s.error?.let { toast(it); vm.consumeError() }
    }

    private fun submit() {
        val text = binding.input.text?.toString().orEmpty()
        if (text.isBlank()) return
        vm.send(text)
        binding.input.setText("")
    }

    override fun onStop() {
        super.onStop()
        speechOut?.stop()
        speechIn?.stop()
    }

    override fun onDestroyView() {
        super.onDestroyView()
        speechIn?.release(); speechIn = null
        speechOut?.release(); speechOut = null
        _binding = null
    }
}

/** Chat bubbles: tutor messages with vocabulary highlights; learner messages with correction cards. */
class MessageAdapter(private val onSpeak: (String) -> Unit) : ListAdapter<ChatMessage, RecyclerView.ViewHolder>(Diff) {
    private object Diff : DiffUtil.ItemCallback<ChatMessage>() {
        override fun areItemsTheSame(a: ChatMessage, b: ChatMessage) = a.id == b.id
        override fun areContentsTheSame(a: ChatMessage, b: ChatMessage) = a == b
    }

    class Bot(val b: ItemMessageBotBinding) : RecyclerView.ViewHolder(b.root)
    class User(val b: ItemMessageUserBinding) : RecyclerView.ViewHolder(b.root)

    override fun getItemViewType(position: Int) = if (getItem(position).fromUser) 1 else 0

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        val inflater = LayoutInflater.from(parent.context)
        return if (viewType == 1) User(ItemMessageUserBinding.inflate(inflater, parent, false)) else Bot(ItemMessageBotBinding.inflate(inflater, parent, false))
    }

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        val m = getItem(position)
        when (holder) {
            is Bot -> {
                val ctx = holder.itemView.context
                val span = SpannableString(m.text)
                for (h in m.highlights) {
                    if (h.start < 0 || h.end > m.text.length || h.start >= h.end) continue
                    span.setSpan(BackgroundColorSpan(ContextCompat.getColor(ctx, R.color.highlight_vocab)), h.start, h.end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                    span.setSpan(StyleSpan(Typeface.BOLD), h.start, h.end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                }
                holder.b.text.text = span
                holder.b.speak.setOnClickListener { onSpeak(m.text) }
            }
            is User -> {
                holder.b.text.text = m.text
                val c = m.correction
                holder.b.correction.isVisible = c != null
                if (c != null) {
                    val ctx = holder.itemView.context
                    holder.b.correctionTitle.text = c.grammarRule
                    holder.b.correctionText.text = ctx.getString(R.string.chat_correction_title, c.corrected)
                    holder.b.correctionNatural.isVisible = c.natural != c.corrected
                    holder.b.correctionNatural.text = ctx.getString(R.string.chat_correction_natural, c.natural)
                    holder.b.correctionExplain.text = c.explanation
                }
            }
        }
    }
}
