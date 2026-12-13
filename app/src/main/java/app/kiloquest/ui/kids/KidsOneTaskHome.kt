package app.kiloquest.ui.kids

import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.kiloquest.R
import app.kiloquest.game.LookoutPrompt

/** Simplified page for an explicitly selected local Lookout prompt; no route, score or timer. */
@Composable
internal fun KidsOneTaskHome(
    style: KidsStyle, prompt: LookoutPrompt?, paused: Boolean,
    onPause: () -> Unit, onSkip: () -> Unit, onMore: () -> Unit,
) {
    Column(Modifier.fillMaxSize().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Column(
            Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            when {
                paused -> QuietTaskHeading(stringResource(R.string.lookout_pause), style)
                prompt != null -> key(prompt) {
                    // Local TTS is disposed on screen break/More/Skip; it is only invoked by an explicit tap.
                    val read = rememberSpeaker()
                    val question = stringResource(prompt.androidTextId())
                    QuietTaskHeading(question, style)
                    LookoutButton(stringResource(R.string.lookout_read), style, primary = true) { read(question) }
                }
                else -> QuietTaskHeading(stringResource(R.string.kids_one_task_empty), style)
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            QuietFooterButton(
                stringResource(if (paused) R.string.lookout_resume else R.string.kids_one_task_pause_short),
                stringResource(if (paused) R.string.lookout_resume else R.string.lookout_pause), style,
                Modifier.weight(1f), onPause,
            )
            if (!paused && prompt != null) {
                QuietFooterButton(
                    stringResource(R.string.kids_one_task_skip_short), stringResource(R.string.lookout_skip),
                    style, Modifier.weight(1f), onSkip,
                )
            }
            val more = stringResource(R.string.kids_bar_more)
            QuietFooterButton(more, more, style, Modifier.weight(1f), onMore)
        }
    }
}

@Composable
private fun QuietTaskHeading(text: String, style: KidsStyle) {
    Text(text, Modifier.asHeading().fillMaxWidth(), style = kidsText(style.questSp), color = style.text)
}

@Composable
private fun QuietFooterButton(
    label: String, spokenLabel: String, style: KidsStyle, modifier: Modifier, onClick: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    Surface(
        modifier = modifier.heightIn(min = style.target.coerceAtLeast(56.dp))
            .clickable(interactionSource = interaction, indication = null, role = Role.Button, onClick = onClick)
            .semantics { if (label != spokenLabel) contentDescription = spokenLabel },
        shape = RoundedCornerShape(20.dp), color = style.container, contentColor = style.text,
    ) {
        Text(
            label, Modifier.padding(horizontal = 4.dp, vertical = 10.dp).then(
                if (label != spokenLabel) Modifier.clearAndSetSemantics { } else Modifier,
            ), textAlign = TextAlign.Center,
            style = MaterialTheme.typography.labelLarge,
        )
    }
}
