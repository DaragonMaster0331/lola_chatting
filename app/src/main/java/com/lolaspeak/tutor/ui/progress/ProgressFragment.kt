package com.lolaspeak.tutor.ui.progress

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.os.Bundle
import android.util.AttributeSet
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.ViewModel
import com.lolaspeak.tutor.R
import com.lolaspeak.tutor.data.settings.SettingsRepository
import com.lolaspeak.tutor.databinding.FragmentProgressBinding
import com.lolaspeak.tutor.databinding.ItemStatTileBinding
import com.lolaspeak.tutor.domain.ObserveProgressUseCase
import com.lolaspeak.tutor.domain.ProgressOverview
import com.lolaspeak.tutor.ui.common.collectWhileStarted
import dagger.hilt.android.AndroidEntryPoint
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonPrimitive
import javax.inject.Inject

@HiltViewModel
class ProgressViewModel @Inject constructor(observe: ObserveProgressUseCase, settings: SettingsRepository) : ViewModel() {
    val overview: Flow<ProgressOverview> = observe()
    val settings = settings.settings
}

@AndroidEntryPoint
class ProgressFragment : Fragment() {
    private var _binding: FragmentProgressBinding? = null
    private val binding get() = _binding!!
    private val vm: ProgressViewModel by viewModels()

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentProgressBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        collectWhileStarted(vm.settings) { binding.level.text = getString(R.string.progress_level, "${it.level.name} · ${it.level.title}") }
        collectWhileStarted(vm.overview) { o ->
            val s = o.stats
            val tiles = listOf(
                "${s.currentStreak}" to getString(R.string.progress_streak),
                "${s.totalConversations}" to getString(R.string.progress_conversations),
                "${s.totalMessages}" to getString(R.string.progress_messages),
                "${o.wordsLearned}" to getString(R.string.progress_words),
                "${o.accuracy}%" to getString(R.string.progress_accuracy),
                "${s.totalSeconds / 60}" to getString(R.string.progress_minutes),
            )
            binding.tiles.removeAllViews()
            for ((value, label) in tiles) {
                val tile = ItemStatTileBinding.inflate(layoutInflater, binding.tiles, false)
                tile.value.text = value
                tile.label.text = label
                binding.tiles.addView(tile.root)
            }
            val byDay = o.days.associateBy { it.epochDay }
            binding.chart.values = (13 downTo 0).map { byDay[o.today - it]?.messages ?: 0 }
            val topics = runCatching { Json.decodeFromString(JsonObject.serializer(), s.topicCounts) }.getOrNull()
            binding.topics.text = topics?.entries?.sortedByDescending { it.value.jsonPrimitive.int }
                ?.joinToString("\n") { "${it.key.replace('_', ' ').replaceFirstChar { c -> c.uppercase() }}: ${it.value.jsonPrimitive.int} messages" }
                ?.ifEmpty { null } ?: "—"
        }
    }

    override fun onDestroyView() { super.onDestroyView(); _binding = null }
}

/** A tiny dependency-free bar chart (last N days). */
class BarChartView @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null) : View(context, attrs) {
    var values: List<Int> = emptyList()
        set(v) { field = v; invalidate() }

    private val bar = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = ContextCompat.getColor(context, R.color.brand_primary) }
    private val empty = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = ContextCompat.getColor(context, R.color.bubble_bot) }
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ContextCompat.getColor(context, R.color.bubble_bot_text); textSize = 10f * resources.displayMetrics.scaledDensity
        textAlign = Paint.Align.CENTER
    }
    private val rect = RectF()

    override fun onDraw(canvas: Canvas) {
        if (values.isEmpty()) return
        val max = (values.maxOrNull() ?: 0).coerceAtLeast(1)
        val labelH = text.textSize * 1.6f
        val slot = width.toFloat() / values.size
        val gap = slot * 0.25f
        val chartH = height - labelH
        values.forEachIndexed { i, v ->
            val h = if (v == 0) 4f else (chartH - 4f) * v / max
            rect.set(i * slot + gap / 2, chartH - h, (i + 1) * slot - gap / 2, chartH)
            canvas.drawRoundRect(rect, 6f, 6f, if (v == 0) empty else bar)
            if (v > 0) canvas.drawText(v.toString(), rect.centerX(), height - text.textSize * 0.4f, text)
        }
    }
}
