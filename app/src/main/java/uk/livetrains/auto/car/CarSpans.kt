package uk.livetrains.auto.car

import android.text.SpannableStringBuilder
import android.text.Spanned
import androidx.car.app.model.CarColor
import androidx.car.app.model.ForegroundCarColorSpan
import uk.livetrains.auto.domain.DepartureFormatter.Tone

/**
 * Coloured row text for the car. Android Auto only allows its own palette and only in row
 * text (not titles), and the host may drop colours it can't show with enough contrast.
 */
internal fun List<Pair<String, Tone>>.toCarText(): CharSequence {
    val out = SpannableStringBuilder()
    forEach { (text, tone) -> out.appendToned(text, tone) }
    return out
}

internal fun toned(text: String, tone: Tone): CharSequence = SpannableStringBuilder().appendToned(text, tone)

private fun SpannableStringBuilder.appendToned(text: String, tone: Tone): SpannableStringBuilder {
    val start = length
    append(text)
    val color = when (tone) {
        Tone.Plain -> null
        Tone.Time -> CarColor.YELLOW
        Tone.Good -> CarColor.GREEN
        Tone.Bad -> CarColor.RED
    }
    if (color != null && text.isNotEmpty()) {
        setSpan(ForegroundCarColorSpan.create(color), start, length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
    }
    return this
}
