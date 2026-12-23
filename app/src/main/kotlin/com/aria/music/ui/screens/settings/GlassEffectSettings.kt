package com.aria.music.ui.screens.settings

import com.aria.music.ui.component.AriaSwitch
import com.aria.music.ui.component.AriaSlider

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import com.aria.music.LocalPlayerAwareWindowInsets
import com.aria.music.R
import com.aria.music.constants.*
import com.aria.music.constants.LiquidGlassBlurRadiusKey
import com.aria.music.constants.LiquidGlassChromaticAberrationKey
import com.aria.music.constants.LiquidGlassDepthEffectKey
import com.aria.music.constants.LiquidGlassGlobalEnabledKey
import com.aria.music.constants.LiquidGlassLensAmountKey
import com.aria.music.constants.LiquidGlassLensHeightKey
import com.aria.music.constants.LiquidGlassMiniPlayerEnabledKey
import com.aria.music.constants.LiquidGlassNavBarEnabledKey
import com.aria.music.constants.LiquidGlassPlayerEnabledKey
import com.aria.music.constants.LiquidGlassSurfaceOpacityKey
import com.aria.music.constants.LiquidGlassSurfaceTintColorKey
import com.aria.music.constants.LiquidGlassTextColorKey
import com.aria.music.constants.LiquidGlassVibrancyKey
import com.aria.music.constants.UseFloatingNavBarKey
import com.aria.music.ui.component.ColorPickerDialog
import com.aria.music.ui.component.DefaultDialog
import com.aria.music.ui.component.IconButton as AppIconButton
import com.aria.music.ui.component.Material3SettingsGroup
import com.aria.music.ui.component.Material3SettingsItem
import com.aria.music.ui.utils.backToMain
import com.aria.music.utils.rememberPreference

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GlassEffectSettings(
  navController: NavController,
  scrollBehavior: TopAppBarScrollBehavior,
) {
  val (globalEnabled, onGlobalEnabledChange) =
    rememberPreference(LiquidGlassGlobalEnabledKey, defaultValue = android.os.Build.VERSION.SDK_INT >= 34 || android.os.Build.VERSION.SDK_INT < 31)
  val (gyro, onGyroChange) =
    rememberPreference(
      com.aria.music.constants.LiquidGlassGyroKey,
      defaultValue = !com.aria.music.utils.DeviceTier.lowEnd,
    )
  val (reduceEffects, onReduceEffectsChange) =
    rememberPreference(com.aria.music.constants.ReduceEffectsKey, defaultValue = false)
  val (vibrancy, onVibrancyChange) = rememberPreference(LiquidGlassVibrancyKey, defaultValue = 1f)
  val (blurRadius, onBlurRadiusChange) =
    rememberPreference(LiquidGlassBlurRadiusKey, defaultValue = 8f)
  val (lensHeight, onLensHeightChange) =
    rememberPreference(LiquidGlassLensHeightKey, defaultValue = 0.5f)
  val (lensAmount, onLensAmountChange) =
    rememberPreference(LiquidGlassLensAmountKey, defaultValue = 0.5f)
  val (chromaticAberration, onChromaticAberrationChange) =
    rememberPreference(LiquidGlassChromaticAberrationKey, defaultValue = true)
  val (depthEffect, onDepthEffectChange) =
    rememberPreference(LiquidGlassDepthEffectKey, defaultValue = true)
  // 0 marks the theme-adaptive default tint (see MainActivity); the picker then
  // shows the color the current theme resolves to.
  val (surfaceTintColorInt, onSurfaceTintColorChange) =
    rememberPreference(LiquidGlassSurfaceTintColorKey, defaultValue = 0)
  val adaptiveTintColor =
    if (MaterialTheme.colorScheme.surface.luminance() > 0.5f) {
      Color(0xFFFAFAFA)
    } else {
      Color(0xFF121212)
    }
  val surfaceTintColor =
    if (surfaceTintColorInt == 0) {
      adaptiveTintColor
    } else {
      Color(surfaceTintColorInt)
    }
  val (surfaceOpacity, onSurfaceOpacityChange) =
    rememberPreference(LiquidGlassSurfaceOpacityKey, defaultValue = 0.4f)
  val (textColorInt, onTextColorChange) =
    rememberPreference(LiquidGlassTextColorKey, defaultValue = 0)
  val adaptiveTextColor =
    if (MaterialTheme.colorScheme.surface.luminance() > 0.5f) {
      Color.Black
    } else {
      Color.White
    }
  val textColor = if (textColorInt == 0) adaptiveTextColor else Color(textColorInt)
  val (playerEnabled, onPlayerEnabledChange) =
    rememberPreference(LiquidGlassPlayerEnabledKey, defaultValue = true)
  val (miniPlayerEnabled, onMiniPlayerEnabledChange) =
    rememberPreference(LiquidGlassMiniPlayerEnabledKey, defaultValue = true)
  val (navBarEnabled, onNavBarEnabledChange) =
    rememberPreference(LiquidGlassNavBarEnabledKey, defaultValue = true)
  val (useFloatingNavBar, onUseFloatingNavBarChange) =
    rememberPreference(UseFloatingNavBarKey, defaultValue = false)

  var showVibrancyDialog by rememberSaveable { mutableStateOf(false) }
  var showBlurRadiusDialog by rememberSaveable { mutableStateOf(false) }
  var showLensHeightDialog by rememberSaveable { mutableStateOf(false) }
  var showLensAmountDialog by rememberSaveable { mutableStateOf(false) }
  var showSurfaceOpacityDialog by rememberSaveable { mutableStateOf(false) }
  var showSurfaceTintDialog by rememberSaveable { mutableStateOf(false) }
  var showTextColorDialog by rememberSaveable { mutableStateOf(false) }

  Column(
    Modifier.windowInsetsPadding(
        LocalPlayerAwareWindowInsets.current.only(WindowInsetsSides.Horizontal),
      )
      .verticalScroll(rememberScrollState())
      .padding(horizontal = 16.dp),
  ) {
    Spacer(
      Modifier.windowInsetsPadding(
        LocalPlayerAwareWindowInsets.current.only(WindowInsetsSides.Top),
      ),
    )

    Spacer(modifier = Modifier.height(16.dp))

    Material3SettingsGroup(
      title = stringResource(R.string.liquid_glass),
      items =
        listOf(
          Material3SettingsItem(
            icon = painterResource(R.drawable.check),
            title = { Text(stringResource(R.string.liquid_glass_global_enabled)) },
            description = { Text(stringResource(R.string.liquid_glass_performance_warning)) },
            trailingContent = {
              AriaSwitch(
                checked = globalEnabled,
                onCheckedChange = onGlobalEnabledChange,
                enabled = true,
                thumbContent = {
                  Icon(
                    painter =
                      painterResource(
                        id = if (globalEnabled) R.drawable.check else R.drawable.close,
                      ),
                    contentDescription = null,
                    modifier = Modifier.size(SwitchDefaults.IconSize),
                  )
                },
              )
            },
            onClick = { onGlobalEnabledChange(!globalEnabled) },
          ),
          Material3SettingsItem(
            icon = painterResource(R.drawable.check),
            title = { Text("Reduce effects") },
            description = { Text("Turns off glass blur, light tilt and press springs. Best for slower phones") },
            trailingContent = {
              AriaSwitch(
                checked = reduceEffects,
                onCheckedChange = onReduceEffectsChange,
                enabled = true,
                thumbContent = {
                  Icon(
                    painter = painterResource(id = if (reduceEffects) R.drawable.check else R.drawable.close),
                    contentDescription = null,
                    modifier = Modifier.size(SwitchDefaults.IconSize),
                  )
                },
              )
            },
            onClick = { onReduceEffectsChange(!reduceEffects) },
          ),
          Material3SettingsItem(
            icon = painterResource(R.drawable.check),
            title = { Text("Light follows your tilt") },
            description = { Text("The glass highlight moves as you tilt the phone, like real glass") },
            trailingContent = {
              AriaSwitch(
                checked = gyro,
                onCheckedChange = onGyroChange,
                enabled = true,
                thumbContent = {
                  Icon(
                    painter = painterResource(id = if (gyro) R.drawable.check else R.drawable.close),
                    contentDescription = null,
                    modifier = Modifier.size(SwitchDefaults.IconSize),
                  )
                },
              )
            },
            onClick = { onGyroChange(!gyro) },
          ),
        ),
    )

    Spacer(modifier = Modifier.height(16.dp))

    Material3SettingsGroup(
      title = stringResource(R.string.nav_bar_style),
      items =
        listOf(
          Material3SettingsItem(
            icon = painterResource(R.drawable.nav_bar),
            title = { Text(stringResource(R.string.floating_nav_bar)) },
            description = { Text(stringResource(R.string.floating_nav_bar_desc)) },
            trailingContent = {
              AriaSwitch(
                checked = useFloatingNavBar,
                onCheckedChange = onUseFloatingNavBarChange,
                thumbContent = {
                  Icon(
                    painter =
                      painterResource(
                        id = if (useFloatingNavBar) R.drawable.check else R.drawable.close,
                      ),
                    contentDescription = null,
                    modifier = Modifier.size(SwitchDefaults.IconSize),
                  )
                },
              )
            },
            onClick = { onUseFloatingNavBarChange(!useFloatingNavBar) },
          ),
        ),
    )



    Spacer(modifier = Modifier.height(16.dp))

    Material3SettingsGroup(
      title = stringResource(R.string.liquid_glass_per_component),
      items =
        listOf(
          Material3SettingsItem(
            icon = painterResource(R.drawable.drag_handle),
            title = { Text(stringResource(R.string.liquid_glass_player)) },
            description = { Text(stringResource(R.string.liquid_glass_player_desc)) },
            trailingContent = {
              AriaSwitch(
                checked = playerEnabled,
                onCheckedChange = onPlayerEnabledChange,
                thumbContent = {
                  Icon(
                    painter =
                      painterResource(
                        id = if (playerEnabled) R.drawable.check else R.drawable.close,
                      ),
                    contentDescription = null,
                    modifier = Modifier.size(SwitchDefaults.IconSize),
                  )
                },
              )
            },
            onClick = { onPlayerEnabledChange(!playerEnabled) },
          ),
          Material3SettingsItem(
            icon = painterResource(R.drawable.drag_handle),
            title = { Text(stringResource(R.string.liquid_glass_mini_player)) },
            description = { Text(stringResource(R.string.liquid_glass_mini_player_desc)) },
            trailingContent = {
              AriaSwitch(
                checked = miniPlayerEnabled,
                onCheckedChange = onMiniPlayerEnabledChange,
                thumbContent = {
                  Icon(
                    painter =
                      painterResource(
                        id = if (miniPlayerEnabled) R.drawable.check else R.drawable.close,
                      ),
                    contentDescription = null,
                    modifier = Modifier.size(SwitchDefaults.IconSize),
                  )
                },
              )
            },
            onClick = { onMiniPlayerEnabledChange(!miniPlayerEnabled) },
          ),
          Material3SettingsItem(
            icon = painterResource(R.drawable.nav_bar),
            title = { Text(stringResource(R.string.liquid_glass_nav_bar)) },
            description = { Text(stringResource(R.string.liquid_glass_nav_bar_desc)) },
            trailingContent = {
              AriaSwitch(
                checked = navBarEnabled,
                onCheckedChange = onNavBarEnabledChange,
                thumbContent = {
                  Icon(
                    painter =
                      painterResource(
                        id = if (navBarEnabled) R.drawable.check else R.drawable.close,
                      ),
                    contentDescription = null,
                    modifier = Modifier.size(SwitchDefaults.IconSize),
                  )
                },
              )
            },
            onClick = { onNavBarEnabledChange(!navBarEnabled) },
          ),
        ),
    )

    Spacer(modifier = Modifier.height(16.dp))
    Spacer(
      Modifier.windowInsetsPadding(
        LocalPlayerAwareWindowInsets.current.only(WindowInsetsSides.Bottom),
      ),
    )
  }

  if (showVibrancyDialog) {
    var tempValue by remember { mutableFloatStateOf(vibrancy) }
    DefaultDialog(
      onDismiss = {
        tempValue = vibrancy
        showVibrancyDialog = false
      },
      buttons = {
        TextButton(onClick = { tempValue = 1f }) { Text(stringResource(R.string.reset)) }
        Spacer(modifier = Modifier.weight(1f))
        TextButton(
          onClick = {
            tempValue = vibrancy
            showVibrancyDialog = false
          },
        ) {
          Text(stringResource(android.R.string.cancel))
        }
        TextButton(
          onClick = {
            onVibrancyChange(tempValue)
            showVibrancyDialog = false
          },
        ) {
          Text(stringResource(android.R.string.ok))
        }
      },
    ) {
      Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.padding(16.dp),
      ) {
        Text(
          text = stringResource(R.string.liquid_glass_vibrancy),
          style = MaterialTheme.typography.headlineSmall,
          modifier = Modifier.padding(bottom = 16.dp),
        )
        Text(
          text = "%.2f".format(tempValue),
          style = MaterialTheme.typography.bodyLarge,
          modifier = Modifier.padding(bottom = 16.dp),
        )
        AriaSlider(
          value = tempValue,
          onValueChange = { tempValue = it },
          valueRange = 0f..2f,
          modifier = Modifier.fillMaxWidth(),
        )
      }
    }
  }

  if (showBlurRadiusDialog) {
    var tempValue by remember { mutableFloatStateOf(blurRadius) }
    DefaultDialog(
      onDismiss = {
        tempValue = blurRadius
        showBlurRadiusDialog = false
      },
      buttons = {
        TextButton(onClick = { tempValue = 8f }) { Text(stringResource(R.string.reset)) }
        Spacer(modifier = Modifier.weight(1f))
        TextButton(
          onClick = {
            tempValue = blurRadius
            showBlurRadiusDialog = false
          },
        ) {
          Text(stringResource(android.R.string.cancel))
        }
        TextButton(
          onClick = {
            onBlurRadiusChange(tempValue)
            showBlurRadiusDialog = false
          },
        ) {
          Text(stringResource(android.R.string.ok))
        }
      },
    ) {
      Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.padding(16.dp),
      ) {
        Text(
          text = stringResource(R.string.liquid_glass_blur_radius),
          style = MaterialTheme.typography.headlineSmall,
          modifier = Modifier.padding(bottom = 16.dp),
        )
        Text(
          text = "%.0f".format(tempValue),
          style = MaterialTheme.typography.bodyLarge,
          modifier = Modifier.padding(bottom = 16.dp),
        )
        AriaSlider(
          value = tempValue,
          onValueChange = { tempValue = it },
          valueRange = 0f..100f,
          modifier = Modifier.fillMaxWidth(),
        )
      }
    }
  }

  if (showLensHeightDialog) {
    var tempValue by remember { mutableFloatStateOf(lensHeight) }
    DefaultDialog(
      onDismiss = {
        tempValue = lensHeight
        showLensHeightDialog = false
      },
      buttons = {
        TextButton(onClick = { tempValue = 0.5f }) { Text(stringResource(R.string.reset)) }
        Spacer(modifier = Modifier.weight(1f))
        TextButton(
          onClick = {
            tempValue = lensHeight
            showLensHeightDialog = false
          },
        ) {
          Text(stringResource(android.R.string.cancel))
        }
        TextButton(
          onClick = {
            onLensHeightChange(tempValue)
            showLensHeightDialog = false
          },
        ) {
          Text(stringResource(android.R.string.ok))
        }
      },
    ) {
      Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.padding(16.dp),
      ) {
        Text(
          text = stringResource(R.string.liquid_glass_lens_height),
          style = MaterialTheme.typography.headlineSmall,
          modifier = Modifier.padding(bottom = 16.dp),
        )
        Text(
          text = "%.2f".format(tempValue),
          style = MaterialTheme.typography.bodyLarge,
          modifier = Modifier.padding(bottom = 16.dp),
        )
        AriaSlider(
          value = tempValue,
          onValueChange = { tempValue = it },
          valueRange = 0f..1f,
          modifier = Modifier.fillMaxWidth(),
        )
      }
    }
  }

  if (showLensAmountDialog) {
    var tempValue by remember { mutableFloatStateOf(lensAmount) }
    DefaultDialog(
      onDismiss = {
        tempValue = lensAmount
        showLensAmountDialog = false
      },
      buttons = {
        TextButton(onClick = { tempValue = 0.5f }) { Text(stringResource(R.string.reset)) }
        Spacer(modifier = Modifier.weight(1f))
        TextButton(
          onClick = {
            tempValue = lensAmount
            showLensAmountDialog = false
          },
        ) {
          Text(stringResource(android.R.string.cancel))
        }
        TextButton(
          onClick = {
            onLensAmountChange(tempValue)
            showLensAmountDialog = false
          },
        ) {
          Text(stringResource(android.R.string.ok))
        }
      },
    ) {
      Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.padding(16.dp),
      ) {
        Text(
          text = stringResource(R.string.liquid_glass_lens_amount),
          style = MaterialTheme.typography.headlineSmall,
          modifier = Modifier.padding(bottom = 16.dp),
        )
        Text(
          text = "%.2f".format(tempValue),
          style = MaterialTheme.typography.bodyLarge,
          modifier = Modifier.padding(bottom = 16.dp),
        )
        AriaSlider(
          value = tempValue,
          onValueChange = { tempValue = it },
          valueRange = 0f..1f,
          modifier = Modifier.fillMaxWidth(),
        )
      }
    }
  }

  if (showSurfaceOpacityDialog) {
    var tempValue by remember { mutableFloatStateOf(surfaceOpacity) }
    DefaultDialog(
      onDismiss = {
        tempValue = surfaceOpacity
        showSurfaceOpacityDialog = false
      },
      buttons = {
        TextButton(onClick = { tempValue = 0.4f }) { Text(stringResource(R.string.reset)) }
        Spacer(modifier = Modifier.weight(1f))
        TextButton(
          onClick = {
            tempValue = surfaceOpacity
            showSurfaceOpacityDialog = false
          },
        ) {
          Text(stringResource(android.R.string.cancel))
        }
        TextButton(
          onClick = {
            onSurfaceOpacityChange(tempValue)
            showSurfaceOpacityDialog = false
          },
        ) {
          Text(stringResource(android.R.string.ok))
        }
      },
    ) {
      Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.padding(16.dp),
      ) {
        Text(
          text = stringResource(R.string.liquid_glass_surface_opacity),
          style = MaterialTheme.typography.headlineSmall,
          modifier = Modifier.padding(bottom = 16.dp),
        )
        Text(
          text = "%.2f".format(tempValue),
          style = MaterialTheme.typography.bodyLarge,
          modifier = Modifier.padding(bottom = 16.dp),
        )
        AriaSlider(
          value = tempValue,
          onValueChange = { tempValue = it },
          valueRange = 0f..1f,
          modifier = Modifier.fillMaxWidth(),
        )
      }
    }
  }

  if (showSurfaceTintDialog) {
    ColorPickerDialog(
      initialColor = surfaceTintColor,
      title = stringResource(R.string.liquid_glass_surface_tint),
      onDismiss = { showSurfaceTintDialog = false },
      onConfirm = { color ->
        onSurfaceTintColorChange(color.toArgb())
        showSurfaceTintDialog = false
      },
      // Reset restores the theme-adaptive default rather than a fixed color.
      onReset = {
        onSurfaceTintColorChange(0)
        showSurfaceTintDialog = false
      },
    )
  }

  if (showTextColorDialog) {
    ColorPickerDialog(
      initialColor = textColor,
      title = stringResource(R.string.liquid_glass_text_color),
      onDismiss = { showTextColorDialog = false },
      onConfirm = { color ->
        onTextColorChange(color.toArgb())
        showTextColorDialog = false
      },
      onReset = {
        onTextColorChange(0)
        showTextColorDialog = false
      },
    )
  }

  TopAppBar(
    title = { Text(stringResource(R.string.liquid_glass_settings)) },
    navigationIcon = {
      AppIconButton(
        onClick = navController::navigateUp,
        onLongClick = navController::backToMain,
      ) {
        Icon(
          painterResource(R.drawable.arrow_back),
          contentDescription = null,
        )
      }
    },
  )
}
