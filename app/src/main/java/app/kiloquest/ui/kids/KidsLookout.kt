package app.kiloquest.ui.kids

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import app.kiloquest.R
import app.kiloquest.game.LookoutCatalog
import app.kiloquest.game.LookoutPrompt
import app.kiloquest.game.LookoutScene

/** A local, unscored activity. Nothing here enters the route or paired-device quest pipeline. */
@Composable
internal fun KidsLookout(
    style: KidsStyle, calm: Boolean, lookOut: String, modifier: Modifier, header: @Composable () -> Unit,
    initialScene: LookoutScene = LookoutScene.UNKNOWN, initialKey: String? = null,
    onFocusSelection: ((LookoutScene, LookoutPrompt) -> Unit)? = null,
    onSelectionChange: ((LookoutScene, String?) -> Unit)? = null,
) {
    var sceneName by rememberSaveable { mutableStateOf(initialScene.name) }
    var selectedKey by rememberSaveable { mutableStateOf(initialKey) }
    var screenPaused by rememberSaveable { mutableStateOf(false) }
    var choosingScene by rememberSaveable { mutableStateOf(false) }
    val taskScroll = rememberScrollState()
    val calmScroll = rememberScrollState()
    val pausedScroll = rememberScrollState()
    // Put the header in the scrollable region as well, so large text or a short viewport
    // can't squeeze out the task body. Only the screen pause stays outside that region.
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(
            Modifier.weight(1f).fillMaxWidth().verticalScroll(
                when {
                    calm -> calmScroll
                    screenPaused -> pausedScroll
                    else -> taskScroll
                },
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            header()
            // Hiding the task disposes the speaker and stops active local speech.
            when {
                calm -> CalmCard(style, lookOut)
                !screenPaused -> LookoutTask(
                    style, sceneName, selectedKey, choosingScene,
                    onScene = { scene ->
                        if (sceneName != scene.name) selectedKey = null
                        sceneName = scene.name
                        choosingScene = false
                        onSelectionChange?.invoke(scene, selectedKey)
                    },
                    onPrompt = {
                        selectedKey = it
                        onSelectionChange?.invoke(LookoutScene.valueOf(sceneName), it)
                    },
                    onChooseScene = { choosingScene = true },
                    onFocusSelection = onFocusSelection,
                )
            }
        }
        if (!calm) {
            if (screenPaused) {
                LookoutButton(stringResource(R.string.lookout_resume), style, primary = true) { screenPaused = false }
            } else {
                LookoutButton(stringResource(R.string.lookout_pause), style) { screenPaused = true }
            }
        }
    }
}

@Composable
private fun LookoutTask(
    style: KidsStyle, sceneName: String, selectedKey: String?, choosingScene: Boolean,
    onScene: (LookoutScene) -> Unit, onPrompt: (String?) -> Unit, onChooseScene: () -> Unit,
    onFocusSelection: ((LookoutScene, LookoutPrompt) -> Unit)?,
) {
    val currentScene = LookoutScene.valueOf(sceneName)
    val options = LookoutCatalog.options(style.band, currentScene)
    val selected = options.firstOrNull { it.textKey == selectedKey }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (choosingScene) {
            Column(Modifier.fillMaxWidth().selectableGroup(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                LookoutScene.entries.forEach { scene ->
                    LookoutButton(stringResource(scene.androidTextId()), style,
                        primary = scene == currentScene, selection = scene == currentScene) { onScene(scene) }
                }
            }
        } else if (selected == null) {
            options.forEach { prompt ->
                LookoutButton(
                    stringResource(prompt.androidTextId()), style,
                    symbol = prompt.selectionSymbol(),
                ) { onPrompt(prompt.textKey) }
            }
            LookoutButton(
                stringResource(R.string.lookout_choose_scene), style,
                status = stringResource(R.string.lookout_current_scene, stringResource(currentScene.androidTextId())),
                onClick = onChooseScene,
            )
        } else {
            key(selected) {
                val question = stringResource(selected.androidTextId())
                val speak = rememberSpeaker()
                Text(question, Modifier.asHeading(), style = kidsText(style.questSp), color = style.text)
                LookoutButton(stringResource(R.string.lookout_read), style, primary = true) { speak(question) }
                LookoutButton(stringResource(R.string.lookout_skip), style) { onPrompt(null) }
                onFocusSelection?.let { focus ->
                    LookoutButton(stringResource(R.string.kids_one_task_this), style) { focus(currentScene, selected) }
                }
            }
        }
    }
}

/** No ripple, button scale or added haptic/audio. Meets the existing child touch-target sizes. */
@Composable
internal fun LookoutButton(
    label: String, style: KidsStyle, primary: Boolean = false, selection: Boolean? = null,
    status: String? = null, symbol: LookoutSelectionSymbol? = null, onClick: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val action = if (selection == null) Modifier.clickable(
        interactionSource = interaction, indication = null, role = Role.Button, onClick = onClick,
    ) else Modifier.selectable(
        selected = selection, interactionSource = interaction, indication = null, role = Role.RadioButton, onClick = onClick,
    )
    Surface(
        modifier = Modifier.fillMaxWidth().heightIn(min = style.buttonHeight).then(action)
            .semantics { status?.let { stateDescription = it } },
        color = if (primary) style.accent else style.container,
        contentColor = if (primary) style.onAccent else style.text,
        shape = RoundedCornerShape(28.dp),
    ) {
        val textStyle = kidsText((style.questSp - 2).coerceAtLeast(18))
        if (symbol == null) {
            Text(label, Modifier.padding(horizontal = 18.dp, vertical = 13.dp), style = textStyle)
        } else {
            val graphic: @Composable () -> Unit = {
                // The full question already names the subject. Reading the picture separately
                // would repeat it and turn a single choice into two accessibility stops.
                Icon(
                    painterResource(symbol.drawable), contentDescription = null,
                    modifier = Modifier.size(44.dp).testTag(symbol.tag),
                )
            }
            BoxWithConstraints(Modifier.padding(horizontal = 18.dp, vertical = 13.dp)) {
                if (maxWidth.value / LocalDensity.current.fontScale < 180f) {
                    // Preserve the entire available line width at large font scales.
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        graphic()
                        Text(label, style = textStyle)
                    }
                } else {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        graphic()
                        Text(label, Modifier.weight(1f), style = textStyle)
                    }
                }
            }
        }
    }
}

internal enum class LookoutSelectionSymbol(@DrawableRes val drawable: Int, val tag: String) {
    SHUTTERS(R.drawable.ic_lookout_shutters, "lookoutSymbolShutters"),
    ODD_TREE(R.drawable.ic_lookout_odd_tree, "lookoutSymbolOddTree"),
}

private fun LookoutPrompt.selectionSymbol(): LookoutSelectionSymbol? = when (this) {
    LookoutPrompt.SHUTTERS -> LookoutSelectionSymbol.SHUTTERS
    LookoutPrompt.ODD_TREE -> LookoutSelectionSymbol.ODD_TREE
    else -> null // No generic stand-in: retain the original text-only choice.
}

@StringRes
private fun LookoutScene.androidTextId(): Int = when (this) {
    LookoutScene.UNKNOWN -> R.string.lookout_anywhere
    LookoutScene.CITY -> R.string.lookout_city
    LookoutScene.COUNTRYSIDE -> R.string.lookout_countryside
    LookoutScene.WOODS -> R.string.lookout_woods
    LookoutScene.WATER -> R.string.lookout_water
    LookoutScene.MOUNTAINS -> R.string.lookout_mountains
}

/** Statically referenced so resource shrinking retains every localized observation. */
@StringRes
internal fun LookoutPrompt.androidTextId(): Int = when (this) {
    LookoutPrompt.DRAW -> R.string.lookout_draw
    LookoutPrompt.RED_THINGS -> R.string.lookout_red_things
    LookoutPrompt.SHUTTERS -> R.string.lookout_shutters
    LookoutPrompt.FIELD_ANIMAL -> R.string.lookout_field_animal
    LookoutPrompt.ODD_TREE -> R.string.lookout_odd_tree
    LookoutPrompt.REFLECTION -> R.string.lookout_reflection
    LookoutPrompt.TURTLE_MOUNTAIN -> R.string.lookout_turtle_mountain
    LookoutPrompt.SHARP_AND_ROUND -> R.string.lookout_sharp_and_round
    LookoutPrompt.HEIGHT_OR_DISTANCE -> R.string.lookout_height_or_distance
}
