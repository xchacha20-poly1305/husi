package fr.husi.ui.profile

import androidx.compose.ui.text.AnnotatedString
import fr.husi.compose.IconMaskColors
import fr.husi.compose.ListPreference
import fr.husi.compose.MaskedIcon
import fr.husi.compose.PreferenceGroupScope
import fr.husi.compose.PreferenceType
import fr.husi.compose.material3.Text
import fr.husi.ktx.contentOrUnset
import fr.husi.resources.Res
import fr.husi.resources.traffic
import fr.husi.resources.tuic_congestion_controller
import me.zhanghai.compose.preference.ListPreferenceType
import org.jetbrains.compose.resources.stringResource

internal fun PreferenceGroupScope.endpointCongestionControlPreference(
    value: String,
    onValueChange: (String) -> Unit,
) {
    item("congestion_control", PreferenceType.LIST) {
        ListPreference(
            value = value,
            values = endpointCongestionControlsWithEmpty,
            onValueChange = onValueChange,
            title = { Text(stringResource(Res.string.tuic_congestion_controller)) },
            icon = {
                MaskedIcon(
                    resource = Res.drawable.traffic,
                    color = IconMaskColors.IconLavender,
                )
            },
            summary = { Text(contentOrUnset(value)) },
            type = ListPreferenceType.DROPDOWN_MENU,
            valueToText = { AnnotatedString(it) },
        )
    }
}
