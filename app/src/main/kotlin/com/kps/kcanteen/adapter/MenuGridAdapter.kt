package com.kps.kcanteen.adapter

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.kps.kcanteen.R
import com.kps.kcanteen.databinding.RowMenuCardBinding
import com.kps.kcanteen.model.MenuItem
import com.kps.kcanteen.util.Money
import com.kps.kcanteen.util.visible

/**
 * The tap-to-add grid. Quantity comes from the order, not the item, so the
 * same grid shows a running count while the table stays open.
 */
class MenuGridAdapter(
    /** A lambda, not a value: the date is only known after the first load. */
    private val businessDate: () -> String,
    private val qtyOf: (MenuItem) -> Int,
    private val onAdd: (MenuItem) -> Unit,
    private val onRemove: (MenuItem) -> Unit,
    private val onLongPress: (MenuItem) -> Unit
) : ListAdapter<MenuItem, MenuGridAdapter.VH>(DIFF) {

    inner class VH(val b: RowMenuCardBinding) : RecyclerView.ViewHolder(b.root)

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH =
        VH(RowMenuCardBinding.inflate(LayoutInflater.from(parent.context), parent, false))

    override fun onBindViewHolder(holder: VH, position: Int) {
        val item = getItem(position)
        val b = holder.b
        val qty = qtyOf(item)
        val sellable = item.sellableOn(businessDate())

        b.txtName.text = item.name
        b.txtLocal.text = item.localName
        b.txtLocal.visible(item.localName.isNotBlank())
        b.txtPrice.text = Money.rs(item.price)
        b.dotVeg.setBackgroundResource(
            if (item.isVeg) R.drawable.bg_veg else R.drawable.bg_nonveg
        )

        b.txtOutOfStock.visible(!sellable)
        b.root.alpha = if (sellable) 1f else 0.5f

        b.btnAdd.visible(sellable && qty == 0)
        b.boxStepper.visible(sellable && qty > 0)
        b.txtQty.text = qty.toString()

        b.btnAdd.setOnClickListener { if (sellable) onAdd(item) }
        b.btnPlus.setOnClickListener { onAdd(item) }
        b.btnMinus.setOnClickListener { onRemove(item) }
        b.root.setOnLongClickListener {
            if (sellable) onLongPress(item)
            true
        }
    }

    companion object {
        private val DIFF = object : DiffUtil.ItemCallback<MenuItem>() {
            override fun areItemsTheSame(a: MenuItem, b: MenuItem) = a.id == b.id
            override fun areContentsTheSame(a: MenuItem, b: MenuItem) = a == b
        }
    }
}
