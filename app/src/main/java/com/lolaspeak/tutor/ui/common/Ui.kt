package com.lolaspeak.tutor.ui.common

import android.view.LayoutInflater
import android.view.ViewGroup
import android.widget.Toast
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import androidx.viewbinding.ViewBinding
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch

/** Collects a flow while the fragment's view is at least STARTED. */
fun <T> Fragment.collectWhileStarted(flow: Flow<T>, block: suspend (T) -> Unit) {
    viewLifecycleOwner.lifecycleScope.launch {
        viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) { flow.collect { block(it) } }
    }
}

fun Fragment.toast(text: CharSequence) = Toast.makeText(requireContext(), text, Toast.LENGTH_SHORT).show()

/** Topic icon names in content are mapped to emoji, so no per-topic drawables are needed. */
object TopicIcons {
    private val map = mapOf(
        "ic_topic_daily" to "☀️", "ic_topic_family" to "👨‍👩‍👧", "ic_topic_friends" to "🤝", "ic_topic_work" to "💼",
        "ic_topic_business" to "📈", "ic_topic_shopping" to "🛍️", "ic_topic_restaurant" to "🍜", "ic_topic_travel" to "✈️",
        "ic_topic_tech" to "💻", "ic_topic_education" to "🎓", "ic_topic_health" to "🩺", "ic_topic_entertainment" to "🎬",
        "ic_topic_hobbies" to "🎨", "ic_topic_sports" to "⚽", "ic_topic_weather" to "🌦️", "ic_topic_relationships" to "❤️",
        "ic_topic_growth" to "🌱", "ic_topic_interview" to "🧑‍💼", "ic_topic_money" to "💰", "ic_topic_free" to "💬",
    )
    fun emoji(icon: String): String = map[icon] ?: "💬"
}

/** Minimal ViewBinding-based list adapter. */
class BindingAdapter<T : Any, B : ViewBinding>(
    private val inflate: (LayoutInflater, ViewGroup, Boolean) -> B,
    private val id: (T) -> Any,
    private val bind: (B, T, Int) -> Unit,
) : ListAdapter<T, BindingAdapter.Holder<B>>(object : DiffUtil.ItemCallback<T>() {
    override fun areItemsTheSame(oldItem: T, newItem: T) = id(oldItem) == id(newItem)
    @Suppress("DiffUtilEquals")
    override fun areContentsTheSame(oldItem: T, newItem: T) = oldItem == newItem
}) {
    class Holder<B : ViewBinding>(val binding: B) : RecyclerView.ViewHolder(binding.root)

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) = Holder(inflate(LayoutInflater.from(parent.context), parent, false))
    override fun onBindViewHolder(holder: Holder<B>, position: Int) = bind(holder.binding, getItem(position), position)
}
