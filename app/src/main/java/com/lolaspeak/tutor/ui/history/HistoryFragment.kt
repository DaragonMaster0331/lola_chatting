package com.lolaspeak.tutor.ui.history

import android.os.Bundle
import android.text.format.DateUtils
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.os.bundleOf
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.ViewModel
import androidx.navigation.fragment.findNavController
import androidx.recyclerview.widget.LinearLayoutManager
import com.lolaspeak.tutor.R
import com.lolaspeak.tutor.data.db.ConversationListItem
import com.lolaspeak.tutor.data.repository.HistoryRepository
import com.lolaspeak.tutor.databinding.FragmentListBinding
import com.lolaspeak.tutor.databinding.ItemCardBinding
import com.lolaspeak.tutor.ui.common.BindingAdapter
import com.lolaspeak.tutor.ui.common.collectWhileStarted
import dagger.hilt.android.AndroidEntryPoint
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject

@HiltViewModel
class HistoryViewModel @Inject constructor(history: HistoryRepository) : ViewModel() {
    val conversations = history.observeConversations()
}

@AndroidEntryPoint
class HistoryFragment : Fragment() {
    private var _binding: FragmentListBinding? = null
    private val binding get() = _binding!!
    private val vm: HistoryViewModel by viewModels()

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentListBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        binding.empty.text = getString(R.string.history_empty)
        val adapter = BindingAdapter<ConversationListItem, ItemCardBinding>(ItemCardBinding::inflate, { it.id }) { b, c, _ ->
            b.title.text = c.title
            b.badge.text = if (c.ended) "✓" else "…"
            val date = DateUtils.getRelativeTimeSpanString(c.startedAt, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS)
            b.subtitle.text = getString(R.string.history_item_meta, date, c.messageCount) +
                if (c.corrections > 0) " · ${c.corrections} corrections" else ""
            b.card.setOnClickListener {
                findNavController().navigate(R.id.action_history_to_conversation, bundleOf("conversationId" to c.id))
            }
        }
        binding.list.layoutManager = LinearLayoutManager(requireContext())
        binding.list.adapter = adapter
        collectWhileStarted(vm.conversations) { list ->
            adapter.submitList(list)
            binding.empty.isVisible = list.isEmpty()
        }
    }

    override fun onDestroyView() { super.onDestroyView(); _binding = null }
}
