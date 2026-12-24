package fr.husi.compose

import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.ListItemShapes
import androidx.compose.material3.SliderState
import androidx.compose.material3.rememberSliderState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.AnnotatedString
import me.zhanghai.compose.preference.ListPreferenceType
import me.zhanghai.compose.preference.PreferenceAlertDialogDefaults
import me.zhanghai.compose.preference.SwitchPreferenceDefaults
import me.zhanghai.compose.preference.ListPreference as BaseListPreference
import me.zhanghai.compose.preference.MultiSelectListPreference as BaseMultiSelectListPreference
import me.zhanghai.compose.preference.Preference as BasePreference
import me.zhanghai.compose.preference.SliderPreference as BaseSliderPreference
import me.zhanghai.compose.preference.SwitchPreference as BaseSwitchPreference
import me.zhanghai.compose.preference.TextFieldPreference as BaseTextFieldPreference
import me.zhanghai.compose.preference.TwoTargetSwitchPreference as BaseTwoTargetSwitchPreference

object PreferenceTextFieldDefaults {
    val TextField: @Composable (
        state: TextFieldState,
        onOk: () -> Unit,
    ) -> Unit = { state, onOk ->
        SingleLineTextField(state, onOk)
    }
}

@Composable
private fun currentPreferenceShapes(): ListItemShapes =
    LocalPreferenceItemShapes.current ?: ListItemDefaults.segmentedShapes(index = 0, count = 1)

@Composable
fun Preference(
    title: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    shapes: ListItemShapes = currentPreferenceShapes(),
    enabled: Boolean = true,
    icon: @Composable (() -> Unit)? = null,
    summary: @Composable (() -> Unit)? = null,
    widgetContainer: @Composable (() -> Unit)? = null,
    onClick: (() -> Unit)? = null,
) = BasePreference(
    shapes = shapes,
    title = title,
    modifier = modifier,
    enabled = enabled,
    icon = icon,
    summary = summary,
    widget = widgetContainer,
    onClick = onClick,
)

@Composable
fun SwitchPreference(
    value: Boolean,
    onValueChange: (Boolean) -> Unit,
    title: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    shapes: ListItemShapes = currentPreferenceShapes(),
    enabled: Boolean = true,
    icon: @Composable (() -> Unit)? = null,
    summary: @Composable (() -> Unit)? = null,
    thumbContent: @Composable (() -> Unit)? = {
        SwitchPreferenceDefaults.IconThumbContent(value)
    },
) = BaseSwitchPreference(
    shapes = shapes,
    value = value,
    onValueChange = onValueChange,
    title = title,
    modifier = modifier,
    enabled = enabled,
    icon = icon,
    summary = summary,
    thumbContent = thumbContent,
)

@Composable
fun TwoTargetSwitchPreference(
    value: Boolean,
    onValueChange: (Boolean) -> Unit,
    title: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    shapes: ListItemShapes = currentPreferenceShapes(),
    enabled: Boolean = true,
    icon: @Composable (() -> Unit)? = null,
    summary: @Composable (() -> Unit)? = null,
    switchEnabled: Boolean = enabled,
    thumbContent: @Composable ((Boolean) -> Unit)? = SwitchPreferenceDefaults.IconThumbContent,
    onClick: () -> Unit,
) = BaseTwoTargetSwitchPreference(
    shapes = shapes,
    value = value,
    onValueChange = onValueChange,
    title = title,
    modifier = modifier,
    enabled = enabled,
    icon = icon,
    summary = summary,
    switchEnabled = switchEnabled,
    thumbContent = thumbContent,
    onClick = onClick,
)

@Composable
fun <T> ListPreference(
    value: T,
    onValueChange: (T) -> Unit,
    values: List<T>,
    title: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    shapes: ListItemShapes = currentPreferenceShapes(),
    enabled: Boolean = true,
    icon: @Composable (() -> Unit)? = null,
    summary: @Composable (() -> Unit)? = null,
    type: ListPreferenceType = ListPreferenceType.ALERT_DIALOG,
    valueToText: @Composable (T) -> AnnotatedString = { AnnotatedString(it.toString()) },
    alertDialogDismissButton: @Composable (onClick: () -> Unit) -> Unit =
        PreferenceAlertDialogDefaults.AlertDialogOutlinedDismissButton,
) = BaseListPreference(
    shapes = shapes,
    value = value,
    onValueChange = onValueChange,
    values = values,
    title = title,
    modifier = modifier,
    enabled = enabled,
    icon = icon,
    summary = summary,
    type = type,
    valueToText = valueToText,
    alertDialogDismissButton = alertDialogDismissButton,
)

@Composable
fun <T> MultiSelectListPreference(
    value: Set<T>,
    onValueChange: (Set<T>) -> Unit,
    values: List<T>,
    title: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    shapes: ListItemShapes = currentPreferenceShapes(),
    enabled: Boolean = true,
    icon: @Composable (() -> Unit)? = null,
    summary: @Composable (() -> Unit)? = null,
    valueToText: @Composable (T) -> AnnotatedString = { AnnotatedString(it.toString()) },
    alertDialogConfirmButton: @Composable (onClick: () -> Unit) -> Unit =
        PreferenceAlertDialogDefaults.AlertDialogFilledConfirmButton,
    alertDialogDismissButton: @Composable (onClick: () -> Unit) -> Unit =
        PreferenceAlertDialogDefaults.AlertDialogOutlinedDismissButton,
) = BaseMultiSelectListPreference(
    shapes = shapes,
    value = value,
    onValueChange = onValueChange,
    values = values,
    title = title,
    modifier = modifier,
    enabled = enabled,
    icon = icon,
    summary = summary,
    valueToText = valueToText,
    alertDialogConfirmButton = alertDialogConfirmButton,
    alertDialogDismissButton = alertDialogDismissButton,
)

@Composable
fun <T> TextFieldPreference(
    value: T,
    onValueChange: (T) -> Unit,
    title: @Composable () -> Unit,
    textToValue: (String) -> T?,
    modifier: Modifier = Modifier,
    shapes: ListItemShapes = currentPreferenceShapes(),
    enabled: Boolean = true,
    icon: @Composable (() -> Unit)? = null,
    summary: @Composable (() -> Unit)? = null,
    valueToText: (T) -> String = { it.toString() },
    alertDialogConfirmButton: @Composable (onClick: () -> Unit) -> Unit =
        PreferenceAlertDialogDefaults.AlertDialogFilledConfirmButton,
    alertDialogDismissButton: @Composable (onClick: () -> Unit) -> Unit =
        PreferenceAlertDialogDefaults.AlertDialogOutlinedDismissButton,
    textField: @Composable (
        state: TextFieldState,
        onOk: () -> Unit,
    ) -> Unit = PreferenceTextFieldDefaults.TextField,
) = BaseTextFieldPreference(
    shapes = shapes,
    value = value,
    onValueChange = onValueChange,
    title = title,
    textToValue = textToValue,
    modifier = modifier,
    enabled = enabled,
    icon = icon,
    summary = summary,
    valueToText = valueToText,
    alertDialogConfirmButton = alertDialogConfirmButton,
    alertDialogDismissButton = alertDialogDismissButton,
    textField = textField,
)

@Composable
fun SliderPreference(
    value: Float,
    onValueChange: (Float) -> Unit,
    title: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    shapes: ListItemShapes = currentPreferenceShapes(),
    enabled: Boolean = true,
    icon: @Composable (() -> Unit)? = null,
    summary: @Composable (() -> Unit)? = null,
    valueText: @Composable (() -> Unit)? = null,
    sliderState: SliderState = rememberSliderState(value),
    onSliderValueChange: (Float) -> Unit = { sliderState.value = it },
) = BaseSliderPreference(
    shapes = shapes,
    value = value,
    onValueChange = onValueChange,
    title = title,
    modifier = modifier,
    enabled = enabled,
    icon = icon,
    summary = summary,
    valueText = valueText,
    sliderState = sliderState,
    onSliderValueChange = onSliderValueChange,
)
