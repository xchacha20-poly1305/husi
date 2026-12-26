---
name: husi-preference-ui
description: Husi Preference UI conventions for Compose Multiplatform. Use whenever editing any settings or profile-editor preference UI in composeApp/, including Preference.kt helpers, preferenceGroup, PreferenceGroup, PreferenceGroupScope, PreferenceGroupDefaults, LocalPreferenceItemShapes, the fr.husi.compose preference row wrappers, PreferenceCategory layout, conditional preference sections, MaskedIcon, IconMaskColors, IconMaskShapes, or platform SettingsScreenPlatform actuals.
---

# Husi Preference UI

Use this skill for every setting or profile-editor preference row in `composeApp/`.

## Import rows from `fr.husi.compose`, never from `me.zhanghai`

`fr.husi.compose.PreferenceItems.kt` redeclares the upstream Material 3 Expressive rows with Husi's
defaults:
- `shapes = LocalPreferenceItemShapes.current ?: ListItemDefaults.segmentedShapes(0, 1)` so rows
  inside `preferenceGroup` / `PreferenceGroup` automatically receive their segmented corner shapes
  and pressed-shape morphing without manual index/count bookkeeping at call sites.
- `SwitchPreference` and `TwoTargetSwitchPreference` default to
  `SwitchPreferenceDefaults.IconThumbContent` (check/close thumb icons).
- `TextFieldPreference`, `ListPreference`, and `MultiSelectListPreference` dialogs default to
  `PreferenceAlertDialogDefaults.AlertDialogFilledConfirmButton` and
  `PreferenceAlertDialogDefaults.AlertDialogOutlinedDismissButton`.

```kotlin
import fr.husi.compose.ListPreference
import fr.husi.compose.Preference
import fr.husi.compose.SliderPreference
import fr.husi.compose.SwitchPreference
import fr.husi.compose.TextFieldPreference
```

`ListPreferenceType` is the only thing a call site still takes from `me.zhanghai.compose.preference`;
it is not a row. `ProvidePreferenceLocals` has a wrapper in `fr.husi.compose` too — it wraps
upstream `ProvidePreferenceFlow` *and* paints `PreferenceGroupDefaults.screenContainerColor`
(`PreferenceDefaults.containerColor()`, i.e. `surfaceContainer`), the ground rows sit on, so a
screen that skips it loses every group's edges. `PreferenceCategory` delegates to upstream's
Expressive `PreferenceCategory` (`secondary` color + `labelLargeEmphasized`) with `16.dp` horizontal
padding aligned to group edges.

If a row type is needed that has no wrapper yet, add one to `PreferenceItems.kt` rather than
importing upstream at the call site.

## Structure

The Settings tab is a hub of category entries that push a sub-page. Each settings
sub-page is one `preferenceGroup` with no category header (the topbar title
names the section). Profile-editor screens still use a category item followed by
one group:

```kotlin
item("category_general", PreferenceType.CATEGORY) {
    PreferenceCategory(text = { Text(stringResource(Res.string.general_settings)) })
}
preferenceGroup {
    generalSettingsGroup(...)
}
```

Compose conditional sections directly in `LazyListScope` and use `preferenceGroup` for each group.
Do not wrap a group in a separate `item` or recreate its container styling in feature screens.

Inside a `preferenceGroup` (which receives `PreferenceGroupScope`, a non-composable builder):

- Wrap each individual preference row in `item(key, PreferenceType.XXX) { ... }` using positional
  arguments so `LazyColumn` gets stable keys for `animateItem()` and accurate `contentType` reuse:
  - Use each `PreferenceProxy`'s `.key` (e.g., `DataStore.xxx.key` or `preferences.xxx.key`) for
    DataStore-backed settings rows, and screen-unique `snake_case` string keys (or stable ID-based
    keys in loops) for all other rows.
  - Match `PreferenceType` to the row composable: `CATEGORY` (`PreferenceCategory`), `SWITCH`
    (`SwitchPreference`), `LIST` (`ListPreference`), `TEXT_FIELD` (`TextFieldPreference`,
    `PasswordPreference`), `MULTI_SELECT_LIST` (`MultiSelectListPreference`), `COLOR_PICKER`
    (`ThemeColorPreference`), `PREFERENCE` (`Preference`, `MapPreference`,
    `OrderedMultiselectPreference`), `SLIDER` (`SliderPreference`), `TWO_TARGET_SWITCH`
    (`TwoTargetSwitchPreference`).
  - Omit `preferenceGroup(key = ...)` when every child `item` inside the group provides its own
    explicit key.
- Keep conditionals (`if (...)`) and loops (`for (...)`) directly inside `PreferenceGroupScope`
  (outside `item { ... }`) so the group knows the exact visible item count and computes
  `ListItemDefaults.segmentedShapes(index, count)` accurately.
- Never use `AnimatedVisibility` inside a `preferenceGroup`; use plain `if (...)` instead.
  `preferenceGroup` emits each entry as an individual `LazyListScope.item` with `Modifier.animateItem()`,
  giving smooth insertion/removal animations and exact corner updates with no collapsed-gap artifact.
- Put nothing between two rows (no `HorizontalDivider`). Rows are separated by
  `ListItemDefaults.SegmentedGap`.
- Use `PreferenceGroupScope` extension functions such as `PreferenceGroupScope.generalSettingsGroup`,
  `PreferenceGroupScope.routeSettingsGroup`, or `PreferenceGroupScope.dnsSettingsGroup` when a
  section grows. Collect any `DataStore` state needed for conditional `if (...)` branches in the
  enclosing `@Composable` and pass it into the scope function; non-conditional state can be
  collected directly inside each `item { ... }`.
- For non-`LazyListScope` contexts (such as dialogs or previews), use the `@Composable fun PreferenceGroup`
  wrapper with the same `PreferenceGroupScope` DSL.
- Keep platform-only rows behind `PreferenceGroupScope` expect/actual helpers (e.g.
  `internal expect fun PreferenceGroupScope.platformGeneralOptions(needReload: () -> Unit)`) or a
  narrow platform guard such as `if (PlatformInfo.isAndroid) return`.

## Segmented rows

Upstream `ComposePreference` (`expressive` branch) renders every row using Material 3's
`SegmentedListItem` directly (no extra `PreferenceItemSurface` wrapper).

| Default                | Value                                    | Source                                 |
|------------------------|------------------------------------------|----------------------------------------|
| `itemContainerColor`   | `surfaceBright`                          | `PreferenceDefaults.colors()`          |
| `screenContainerColor` | `surfaceContainer`                       | `PreferenceDefaults.containerColor()`  |
| `ItemSpacing`          | `ListItemDefaults.SegmentedGap` (2dp)    | Material 3 Expressive `SegmentedListItem` |
| `SectionGap`           | `PreferenceDefaults.SectionGap`          | Upstream `PreferenceDefaults`          |
| `GroupCornerRadius`    | `20.dp`                                  | Standalone cards pairing with groups   |

A row is **brighter** than the ground it sits on, not darker. That is why every preference screen
wraps its list in `fr.husi.compose.ProvidePreferenceLocals`, which paints `screenContainerColor`
behind it; a screen that skips it leaves rows invisible against a light background.

`preferenceGroup` / `PreferenceGroup` computes `ListItemDefaults.segmentedShapes(index, count)` for
each emitted entry and provides it via `LocalPreferenceItemShapes`. Call sites never pass `index`
or `count` manually.

Never give a single row its own `Surface`, `Card`, background, or shape at a call site.

## SliderPreference

`SliderPreference` uses Material 3's state-based `SliderState` (`rememberSliderState(value, steps, valueRange)`):

```kotlin
item {
    val current by DataStore.connectionTestConcurrent.collectAsStateWithLifecycle()
    val sliderState = rememberSliderState(
        value = current.toFloat(),
        steps = 32,
        1f..32f,
    )
    SliderPreference(
        value = current.toFloat(),
        onValueChange = { DataStore.connectionTestConcurrent.setBlocking(it.toInt()) },
        title = { Text(stringResource(Res.string.test_concurrency)) },
        icon = { MaskedIcon(Res.drawable.fast_forward, color = IconMaskColors.IconLightGreen) },
        valueText = { Text(sliderState.value.toInt().toString()) },
        sliderState = sliderState,
    )
}
```

## Icons

Every visible preference row should use the masked icon treatment unless the row intentionally has
no leading icon for hierarchy reasons.

Use `MaskedIcon` with an `IconMaskColors` entry by default:

```kotlin
icon = { MaskedIcon(Res.drawable.domain, color = IconMaskColors.IconCyan) }
```

Do not use bare icons in settings preference rows:

```kotlin
icon = { Icon(vectorResource(Res.drawable.domain), null) }
```

If a reusable preference helper provides an icon, make its default icon masked there. Example:
`PasswordPreference` defaults to `MaskedIcon(...)` so callers cannot forget the mask.

## Semantic Shapes

Pass an `IconMaskShapes` shape to `MaskedIcon` when the row's meaning benefits from a distinctive
mask. Keep the existing `IconMaskColors` choice; shape communicates semantics, not severity or
category color.

| Meaning                                    | Shape                            | Typical rows                                         |
|--------------------------------------------|----------------------------------|------------------------------------------------------|
| Risk, reduced security, or unsafe behavior | `IconMaskShapes.risk()`          | allow insecure, insecure warnings, fake DNS override |
| Credentials, certificates, or private keys | `IconMaskShapes.credential()`    | CA, certificate, client certificate, private key     |
| Routing behavior                           | `IconMaskShapes.route()`         | route priority, public routing                       |

```kotlin
MaskedIcon(
  Res.drawable.vpn_key,
  color = IconMaskColors.IconCyan,
  shape = IconMaskShapes.credential(),
)
```

Do not assign a semantic shape merely because an icon is available. Leave ordinary rows on the
default shape. Add a reusable semantic shape to `IconMaskShapes` only when it has a clear,
repeated meaning across preference screens; do not define equivalent shapes locally.

## Platform Rows

Prefer `PreferenceGroupScope` expect/actual hooks used from grouped settings:

```kotlin
internal expect fun PreferenceGroupScope.platformGeneralOptions(needReload: () -> Unit)
```

with matching `actual` functions in Android and desktop source sets.

## Search Checks

Before editing, list the row wrappers that already exist and the semantic mask shapes, so a new
row reuses them instead of importing upstream or defining a local shape:

```bash
rg -n "^fun " composeApp/src/commonMain/kotlin/fr/husi/compose/PreferenceItems.kt
rg -n "fun \\w+\\(\\): Shape" composeApp/src/commonMain/kotlin/fr/husi/compose/Preference.kt
```

Before finishing, run targeted searches:

```bash
rg -n "HorizontalDivider" composeApp/src/commonMain/kotlin/fr/husi/ui/settings composeApp/src/commonMain/kotlin/fr/husi/ui/profile
rg -n "^import me\\.zhanghai\\.compose\\.preference\\.(Preference|SwitchPreference|TwoTargetSwitchPreference|ListPreference|MultiSelectListPreference|TextFieldPreference|SliderPreference|ProvidePreferenceLocals|ProvidePreferenceFlow)$" composeApp/src
rg -n "icon = \\{\\s*Icon\\(" composeApp/src/commonMain/kotlin/fr/husi/ui/settings/ composeApp/src/androidMain/kotlin/fr/husi/ui/SettingsScreenPlatform.android.kt composeApp/src/desktopMain/kotlin/fr/husi/ui/SettingsScreenPlatform.desktop.kt
rg -n "IconMaskShapes\\.(risk|credential|route)\\(\\)" composeApp/src/commonMain/kotlin/fr/husi/ui composeApp/src/commonMain/kotlin/fr/husi/compose/Preference.kt
```

The first two searches must return nothing: a divider line inside a group and an upstream row import
are both mistakes. The third should only return intentional exceptions. The last should show only
semantically matched usages.
