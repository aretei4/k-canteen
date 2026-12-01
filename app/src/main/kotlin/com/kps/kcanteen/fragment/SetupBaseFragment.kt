package com.kps.kcanteen.fragment

import androidx.fragment.app.Fragment
import com.kps.kcanteen.R
import com.kps.kcanteen.activity.SetupActivity
import com.kps.kcanteen.databinding.ViewHeaderBinding
import com.kps.kcanteen.viewmodel.SetupViewModel
import android.view.View
import android.widget.TextView

/** Shared plumbing for the wizard pages: the host, the draft, the step bar. */
abstract class SetupBaseFragment : Fragment() {

    protected val host: SetupActivity get() = requireActivity() as SetupActivity
    protected val model: SetupViewModel get() = host.model

    protected fun setupHeader(
        header: ViewHeaderBinding,
        title: String,
        subtitle: String = ""
    ) {
        header.txtTitle.text = title
        header.txtSubtitle.text = subtitle
        header.txtSubtitle.visibility = if (subtitle.isBlank()) View.GONE else View.VISIBLE
        header.btnBack.setOnClickListener { host.back() }
    }

    /** Paints the "1 Profile / 2 Tax / 3 Printer" strip. */
    protected fun markStep(bars: List<View>, labels: List<TextView>, current: Int) {
        bars.forEachIndexed { index, bar ->
            bar.setBackgroundResource(
                if (index <= current) R.drawable.bg_progress_on else R.drawable.bg_progress_track
            )
        }
        labels.forEachIndexed { index, label ->
            label.setTextColor(
                requireContext().getColor(
                    if (index == current) R.color.brand else R.color.text_secondary
                )
            )
        }
    }
}
