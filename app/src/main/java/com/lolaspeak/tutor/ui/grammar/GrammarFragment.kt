package com.lolaspeak.tutor.ui.grammar

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.ViewModel
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.lolaspeak.tutor.R
import com.lolaspeak.tutor.data.db.GrammarRuleEntity
import com.lolaspeak.tutor.databinding.FragmentListBinding
import com.lolaspeak.tutor.databinding.ItemCardBinding
import com.lolaspeak.tutor.databinding.ItemHeaderBinding
import com.lolaspeak.tutor.domain.GrammarOverview
import com.lolaspeak.tutor.domain.ObserveGrammarUseCase
import com.lolaspeak.tutor.ui.common.collectWhileStarted
import dagger.hilt.android.AndroidEntryPoint
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.jsonPrimitive
import javax.inject.Inject

@HiltViewModel
class GrammarViewModel @Inject constructor(observe: ObserveGrammarUseCase) : ViewModel() {
    val overview: Flow<GrammarOverview> = observe()
}

/** Rows: a header, a rule (optionally with the learner's mistake count and last example). */
sealed interface GrammarRow {
    data class Header(val title: String) : GrammarRow
    data class Rule(val rule: GrammarRuleEntity, val count: Int, val lastExample: String?) : GrammarRow
}

@AndroidEntryPoint
class GrammarFragment : Fragment() {
    private var _binding: FragmentListBinding? = null
    private val binding get() = _binding!!
    private val vm: GrammarViewModel by viewModels()
    private val expanded = mutableSetOf<String>()

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentListBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val adapter = Adapter()
        binding.list.layoutManager = LinearLayoutManager(requireContext())
        binding.list.adapter = adapter
        collectWhileStarted(vm.overview) { o ->
            val ruleById = o.rules.associateBy { it.id }
            val rows = mutableListOf<GrammarRow>(GrammarRow.Header(getString(R.string.grammar_my_mistakes)))
            val mine = o.mistakes.mapNotNull { m -> ruleById[m.ruleId]?.let { GrammarRow.Rule(it, m.count, "${m.lastOriginal} → ${m.lastCorrected}") } }
            if (mine.isEmpty()) rows += GrammarRow.Header(getString(R.string.grammar_empty)) else rows += mine.take(8)
            rows += GrammarRow.Header(getString(R.string.grammar_all_rules))
            val counts = o.mistakes.associate { it.ruleId to it.count }
            rows += o.rules.map { GrammarRow.Rule(it, counts[it.id] ?: 0, null) }
            adapter.rows = rows
        }
    }

    private inner class Adapter : RecyclerView.Adapter<RecyclerView.ViewHolder>() {
        var rows: List<GrammarRow> = emptyList()
            set(value) { field = value; notifyDataSetChanged() }

        inner class HeaderHolder(val b: ItemHeaderBinding) : RecyclerView.ViewHolder(b.root)
        inner class RuleHolder(val b: ItemCardBinding) : RecyclerView.ViewHolder(b.root)

        override fun getItemCount() = rows.size
        override fun getItemViewType(position: Int) = if (rows[position] is GrammarRow.Header) 0 else 1

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
            val inf = LayoutInflater.from(parent.context)
            return if (viewType == 0) HeaderHolder(ItemHeaderBinding.inflate(inf, parent, false)) else RuleHolder(ItemCardBinding.inflate(inf, parent, false))
        }

        override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
            when (val row = rows[position]) {
                is GrammarRow.Header -> (holder as HeaderHolder).b.title.text = row.title
                is GrammarRow.Rule -> {
                    val b = (holder as RuleHolder).b
                    val key = "${position}:${row.rule.id}"
                    b.title.text = row.rule.name
                    b.badge.text = if (row.count > 0) getString(R.string.grammar_count, row.count) else row.rule.level
                    b.subtitle.text = row.lastExample ?: row.rule.type.replace('_', ' ')
                    val examples = runCatching {
                        Json.decodeFromString(JsonArray.serializer(), row.rule.examples).joinToString("\n") { "• " + it.jsonPrimitive.content }
                    }.getOrDefault("")
                    b.details.text = row.rule.explanation + if (examples.isNotEmpty()) "\n\n$examples" else ""
                    b.details.isVisible = key in expanded
                    b.card.setOnClickListener {
                        if (!expanded.add(key)) expanded.remove(key)
                        notifyItemChanged(position)
                    }
                }
            }
        }
    }

    override fun onDestroyView() { super.onDestroyView(); _binding = null }
}
