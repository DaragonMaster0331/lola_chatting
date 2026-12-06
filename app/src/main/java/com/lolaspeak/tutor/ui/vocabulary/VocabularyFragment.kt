package com.lolaspeak.tutor.ui.vocabulary

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.recyclerview.widget.LinearLayoutManager
import com.lolaspeak.engine.vocabulary.ReviewGrade
import com.lolaspeak.tutor.R
import com.lolaspeak.tutor.data.db.VocabularyEntity
import com.lolaspeak.tutor.data.repository.VocabularyRepository
import com.lolaspeak.tutor.databinding.FragmentVocabularyBinding
import com.lolaspeak.tutor.databinding.ItemWordBinding
import com.lolaspeak.tutor.domain.ReviewWordUseCase
import com.lolaspeak.tutor.ui.common.BindingAdapter
import com.lolaspeak.tutor.ui.common.collectWhileStarted
import dagger.hilt.android.AndroidEntryPoint
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import javax.inject.Inject

enum class WordFilter { ALL, LEARNING, MASTERED }

data class ReviewState(val queue: List<VocabularyEntity> = emptyList(), val index: Int = 0, val revealed: Boolean = false) {
    val current: VocabularyEntity? get() = queue.getOrNull(index)
    val active: Boolean get() = queue.isNotEmpty()
}

@HiltViewModel
class VocabularyViewModel @Inject constructor(
    private val repository: VocabularyRepository,
    private val reviewWord: ReviewWordUseCase,
) : ViewModel() {
    val filter = MutableStateFlow(WordFilter.ALL)
    val words = combine(repository.observeMyWords(), filter) { list, f ->
        when (f) {
            WordFilter.ALL -> list
            WordFilter.LEARNING -> list.filter { it.status != "MASTERED" }
            WordFilter.MASTERED -> list.filter { it.status == "MASTERED" }
        }
    }
    val dueCount = repository.observeDueCount()
    val review = MutableStateFlow(ReviewState())

    fun startReview() = viewModelScope.launch {
        val due = repository.dueToday()
        review.value = ReviewState(due.shuffled().take(20))
    }

    fun reveal() { review.value = review.value.copy(revealed = true) }

    fun grade(grade: ReviewGrade) = viewModelScope.launch {
        val r = review.value
        val word = r.current ?: return@launch
        reviewWord(word.word, grade)
        // "Again" puts the word back at the end of today's queue.
        val queue = if (grade == ReviewGrade.AGAIN) r.queue + word else r.queue
        review.value = if (r.index + 1 >= queue.size) ReviewState(queue, queue.size) else ReviewState(queue, r.index + 1)
    }

    fun closeReview() { review.value = ReviewState() }
}

@AndroidEntryPoint
class VocabularyFragment : Fragment() {
    private var _binding: FragmentVocabularyBinding? = null
    private val binding get() = _binding!!
    private val vm: VocabularyViewModel by viewModels()

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentVocabularyBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val adapter = BindingAdapter<VocabularyEntity, ItemWordBinding>(ItemWordBinding::inflate, { it.word }) { b, w, _ ->
            b.word.text = w.word
            b.meta.text = "${w.level} · ${w.status.lowercase().replaceFirstChar { it.uppercase() }}"
            b.definition.text = "${w.pos} — ${w.definition}"
            b.example.text = w.example
            b.root.setOnClickListener { b.example.isVisible = !b.example.isVisible }
        }
        binding.wordList.layoutManager = LinearLayoutManager(requireContext())
        binding.wordList.adapter = adapter
        binding.filters.setOnCheckedStateChangeListener { _, ids ->
            vm.filter.value = when (ids.firstOrNull()) {
                R.id.filter_learning -> WordFilter.LEARNING
                R.id.filter_mastered -> WordFilter.MASTERED
                else -> WordFilter.ALL
            }
        }
        binding.reviewButton.setOnClickListener { vm.startReview() }
        binding.closeReview.setOnClickListener { vm.closeReview() }
        binding.showButton.setOnClickListener { vm.reveal() }
        binding.gradeAgain.setOnClickListener { vm.grade(ReviewGrade.AGAIN) }
        binding.gradeHard.setOnClickListener { vm.grade(ReviewGrade.HARD) }
        binding.gradeGood.setOnClickListener { vm.grade(ReviewGrade.GOOD) }
        binding.gradeEasy.setOnClickListener { vm.grade(ReviewGrade.EASY) }

        collectWhileStarted(vm.words) { list ->
            adapter.submitList(list)
            binding.empty.isVisible = list.isEmpty()
        }
        collectWhileStarted(vm.dueCount) { n ->
            binding.reviewButton.text = getString(R.string.vocab_review, n)
            binding.reviewButton.isEnabled = n > 0
        }
        collectWhileStarted(vm.review) { r ->
            binding.reviewPanel.isVisible = r.active
            val w = r.current
            if (r.active && w == null) {
                binding.reviewWord.text = getString(R.string.vocab_done)
                binding.reviewPos.text = ""
                binding.reviewDefinition.visibility = View.INVISIBLE
                binding.reviewExample.visibility = View.INVISIBLE
                binding.showButton.isVisible = false
                binding.gradePanel.isVisible = false
                binding.reviewCounter.text = ""
            } else if (w != null) {
                binding.reviewCounter.text = "${r.index + 1} / ${r.queue.size}"
                binding.reviewWord.text = w.word
                binding.reviewPos.text = "${w.pos} · ${w.level}"
                binding.reviewDefinition.text = w.definition
                binding.reviewExample.text = "“${w.example}”"
                val v = if (r.revealed) View.VISIBLE else View.INVISIBLE
                binding.reviewDefinition.visibility = v
                binding.reviewExample.visibility = v
                binding.showButton.isVisible = !r.revealed
                binding.gradePanel.isVisible = r.revealed
            }
        }
    }

    override fun onDestroyView() { super.onDestroyView(); _binding = null }
}
