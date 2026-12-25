package com.barq.browser.ui

import android.content.res.ColorStateList
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.RecyclerView
import com.barq.browser.R
import com.barq.browser.databinding.ItemBrowserRowBinding

data class BrowserRowItem(
    val id: String,
    val title: String,
    val subtitle: String,
    val iconRes: Int,
    val iconTintRes: Int,
    val actionIconRes: Int = R.drawable.ic_close,
    val badgeText: String? = null,
    val isHighlighted: Boolean = false,
    val isIncognito: Boolean = false
)

class BrowserRowAdapter(
    private val onRowClick: (BrowserRowItem) -> Unit,
    private val onActionClick: (BrowserRowItem) -> Unit
) : RecyclerView.Adapter<BrowserRowAdapter.RowViewHolder>() {

    private var items: List<BrowserRowItem> = emptyList()

    fun submitList(newItems: List<BrowserRowItem>) {
        items = newItems
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RowViewHolder {
        val binding = ItemBrowserRowBinding.inflate(
            LayoutInflater.from(parent.context),
            parent,
            false
        )
        return RowViewHolder(binding)
    }

    override fun onBindViewHolder(holder: RowViewHolder, position: Int) {
        holder.bind(items[position])
    }

    override fun getItemCount(): Int = items.size

    inner class RowViewHolder(
        private val binding: ItemBrowserRowBinding
    ) : RecyclerView.ViewHolder(binding.root) {

        fun bind(item: BrowserRowItem) {
            val ctx = binding.root.context
            binding.rowTitle.text = item.title
            binding.rowSubtitle.text = item.subtitle
            binding.rowIcon.setImageResource(item.iconRes)
            binding.rowIcon.imageTintList =
                ColorStateList.valueOf(ContextCompat.getColor(ctx, item.iconTintRes))
            binding.rowAction.setImageResource(item.actionIconRes)

            if (item.badgeText.isNullOrBlank()) {
                binding.rowBadge.visibility = View.GONE
            } else {
                binding.rowBadge.visibility = View.VISIBLE
                binding.rowBadge.text = item.badgeText
            }

            if (item.isIncognito) {
                binding.rowRoot.backgroundTintList =
                    ColorStateList.valueOf(ContextCompat.getColor(ctx, R.color.barq_incognito_surface))
                binding.rowTitle.setTextColor(ContextCompat.getColor(ctx, R.color.barq_incognito_text))
                binding.rowSubtitle.setTextColor(ContextCompat.getColor(ctx, R.color.barq_incognito_text_secondary))
                binding.rowAction.imageTintList =
                    ColorStateList.valueOf(ContextCompat.getColor(ctx, R.color.barq_incognito_text_secondary))
            } else {
                val bgTint = if (item.isHighlighted) {
                    R.color.barq_primary_container
                } else {
                    R.color.barq_surface
                }
                binding.rowRoot.backgroundTintList =
                    ColorStateList.valueOf(ContextCompat.getColor(ctx, bgTint))
                binding.rowTitle.setTextColor(ContextCompat.getColor(ctx, R.color.barq_text_primary))
                binding.rowSubtitle.setTextColor(ContextCompat.getColor(ctx, R.color.barq_text_secondary))
                binding.rowAction.imageTintList =
                    ColorStateList.valueOf(ContextCompat.getColor(ctx, R.color.barq_text_secondary))
            }

            binding.rowRoot.setOnClickListener { onRowClick(item) }
            binding.rowAction.setOnClickListener { onActionClick(item) }
        }
    }
}
