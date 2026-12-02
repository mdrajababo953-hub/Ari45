package com.example.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material.icons.filled.WorkspacePremium
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.R
import com.example.firebase.VipAccessState
import com.example.ui.theme.DeepGoldSurface
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.ImperialGoldBright
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.NeonEmerald
import com.example.ui.theme.OnRoyalGold
import com.example.ui.theme.RoyalAmber
import com.example.ui.theme.RoyalGold
import com.example.ui.theme.SignalCrimson

@Composable
internal fun VipAccessDialog(
  vipState: VipAccessState,
  vipErrorMessage: String?,
  rgbSweepBrush: Brush,
  rgbAngle: Float,
  onClearError: () -> Unit,
  onActivateKey: (String) -> Unit,
  onDismiss: () -> Unit,
) {
  val context = LocalContext.current
  var keyInput by remember { mutableStateOf("") }
  var localEmptyError by remember { mutableStateOf<String?>(null) }
  var copiedKey by remember { mutableStateOf(false) }
  val emptyMsg = stringResource(R.string.vip_empty_key)

  val displayError = localEmptyError ?: vipErrorMessage

  val verifyAttempt: () -> Unit = {
    if (keyInput.isBlank()) {
      localEmptyError = emptyMsg
    } else {
      localEmptyError = null
      onClearError()
      onActivateKey(keyInput.trim())
    }
  }

  Dialog(
    onDismissRequest = onDismiss,
    properties = DialogProperties(usePlatformDefaultWidth = false),
  ) {
    Surface(
      shape = RoundedCornerShape(24.dp),
      color = MaterialTheme.colorScheme.surface,
      border = BorderStroke(1.8.dp, rgbSweepBrush),
      tonalElevation = 12.dp,
      shadowElevation = 24.dp,
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 16.dp)
        .widthIn(max = 430.dp)
        .testTag("vip_access_dialog"),
    ) {
      Column(
        modifier = Modifier
          .fillMaxWidth()
          .background(
            Brush.verticalGradient(
              colors = listOf(
                RoyalAmber.copy(alpha = 0.16f),
                DeepGoldSurface.copy(alpha = 0.42f),
                Color.Transparent,
              ),
            ),
          )
          .padding(horizontal = 18.dp, vertical = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
      ) {
        Box(
          modifier = Modifier
            .size(66.dp)
            .clip(CircleShape)
            .background(DeepGoldSurface.copy(alpha = 0.92f), CircleShape)
            .drawBehind {
              val outerR = (size.minDimension / 2f) - 2.dp.toPx()
              val innerR = (outerR - 6.dp.toPx()).coerceAtLeast(1f)
              rotate(degrees = rgbAngle, pivot = center) {
                drawCircle(
                  brush = rgbSweepBrush,
                  radius = outerR,
                  style = Stroke(width = 6.dp.toPx()),
                  alpha = 0.28f,
                )
                drawCircle(
                  brush = rgbSweepBrush,
                  radius = outerR,
                  style = Stroke(width = 2.2.dp.toPx()),
                )
                drawCircle(
                  brush = rgbSweepBrush,
                  radius = innerR,
                  style = Stroke(width = 5.dp.toPx()),
                  alpha = 0.22f,
                )
              }
            },
          contentAlignment = Alignment.Center,
        ) {
          Icon(
            imageVector = Icons.Default.WorkspacePremium,
            contentDescription = stringResource(R.string.cd_vip),
            tint = if (vipState.vipActive) ImperialGoldBright else RoyalGold,
            modifier = Modifier.size(32.dp),
          )
        }

        Spacer(modifier = Modifier.height(12.dp))

        Surface(
          color = if (vipState.vipActive) NeonEmerald.copy(alpha = 0.16f) else RoyalAmber.copy(alpha = 0.16f),
          shape = RoundedCornerShape(999.dp),
          border = BorderStroke(
            1.dp,
            if (vipState.vipActive) NeonEmerald.copy(alpha = 0.55f) else RoyalGold.copy(alpha = 0.55f),
          ),
        ) {
          Text(
            text = stringResource(
              if (vipState.vipActive) R.string.vip_active_badge else R.string.vip_dialog_badge,
            ),
            style = MaterialTheme.typography.labelSmall.copy(
              fontWeight = FontWeight.ExtraBold,
              letterSpacing = 1.sp,
            ),
            color = if (vipState.vipActive) NeonEmerald else RoyalGold,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
          )
        }

        Spacer(modifier = Modifier.height(10.dp))

        Text(
          text = stringResource(
            if (vipState.vipActive) R.string.vip_active_title else R.string.vip_dialog_title,
          ),
          style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
          color = if (vipState.vipActive) ImperialGoldBright else RoyalGold,
          textAlign = TextAlign.Center,
          modifier = Modifier.testTag("vip_dialog_title"),
        )

        Spacer(modifier = Modifier.height(4.dp))

        Text(
          text = if (vipState.vipActive) {
            stringResource(R.string.vip_key_bound_note)
          } else {
            stringResource(R.string.vip_dialog_subtitle)
          },
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          textAlign = TextAlign.Center,
        )

        Spacer(modifier = Modifier.height(14.dp))

        if (vipState.vipActive) {
          Surface(
            color = MaterialTheme.colorScheme.surfaceContainerLowest,
            shape = RoundedCornerShape(16.dp),
            border = BorderStroke(1.2.dp, RoyalGold.copy(alpha = 0.45f)),
            modifier = Modifier.fillMaxWidth(),
          ) {
            Column(
              modifier = Modifier.padding(14.dp),
              verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Row(
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                  Icon(
                    imageVector = Icons.Default.Timer,
                    contentDescription = null,
                    tint = NeonEmerald,
                    modifier = Modifier.size(16.dp),
                  )
                  Text(
                    text = stringResource(R.string.vip_remaining_label),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                  )
                }
                Text(
                  text = formatVipCountdown(vipState.remainingSeconds),
                  fontFamily = JetBrainsMonoFamily,
                  fontWeight = FontWeight.Bold,
                  fontSize = 15.sp,
                  color = NeonEmerald,
                  modifier = Modifier.testTag("vip_countdown_text"),
                )
              }

              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Row(
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.spacedBy(6.dp),
                  modifier = Modifier.weight(1f),
                ) {
                  Icon(
                    imageVector = Icons.Default.Key,
                    contentDescription = null,
                    tint = RoyalGold,
                    modifier = Modifier.size(16.dp),
                  )
                  Text(
                    text = vipState.activeKey,
                    fontFamily = JetBrainsMonoFamily,
                    fontSize = 12.sp,
                    color = RoyalGold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                  )
                }
                IconButton(
                  onClick = {
                    copyText(context, "VIP Key", vipState.activeKey)
                    copiedKey = true
                  },
                  modifier = Modifier.size(36.dp),
                ) {
                  Icon(
                    imageVector = if (copiedKey) Icons.Default.Check else Icons.Default.ContentCopy,
                    contentDescription = stringResource(R.string.cd_copy_link),
                    tint = if (copiedKey) NeonEmerald else RoyalGold,
                    modifier = Modifier.size(16.dp),
                  )
                }
              }

              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Row(
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                  Icon(
                    imageVector = Icons.Default.Shield,
                    contentDescription = null,
                    tint = ElectricCyan,
                    modifier = Modifier.size(15.dp),
                  )
                  Text(
                    text = stringResource(R.string.vip_device_shield_label),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                  )
                }
                Text(
                  text = vipState.deviceShieldId.take(12).uppercase(),
                  fontFamily = JetBrainsMonoFamily,
                  fontSize = 11.sp,
                  color = ElectricCyan,
                )
              }
            }
          }
        } else {
          Surface(
            color = MaterialTheme.colorScheme.surfaceContainerLowest,
            shape = RoundedCornerShape(12.dp),
            border = BorderStroke(1.dp, ElectricCyan.copy(alpha = 0.25f)),
            modifier = Modifier
              .fillMaxWidth()
              .padding(bottom = 12.dp),
          ) {
            Row(
              modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
              ) {
                Icon(
                  imageVector = Icons.Default.Shield,
                  contentDescription = null,
                  tint = ElectricCyan,
                  modifier = Modifier.size(15.dp),
                )
                Text(
                  text = stringResource(R.string.vip_device_shield_label),
                  style = MaterialTheme.typography.labelSmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }
              Text(
                text = vipState.deviceShieldId.take(12).uppercase(),
                fontFamily = JetBrainsMonoFamily,
                fontSize = 11.sp,
                color = ElectricCyan,
              )
            }
          }

          OutlinedTextField(
            value = keyInput,
            onValueChange = {
              keyInput = it
              if (localEmptyError != null) localEmptyError = null
              if (vipErrorMessage != null) onClearError()
            },
            singleLine = true,
            isError = displayError != null,
            label = { Text(stringResource(R.string.vip_key_label)) },
            placeholder = { Text(stringResource(R.string.vip_key_hint)) },
            leadingIcon = {
              Icon(
                imageVector = Icons.Default.Key,
                contentDescription = null,
                tint = if (displayError != null) SignalCrimson else RoyalGold,
                modifier = Modifier.size(19.dp),
              )
            },
            textStyle = TextStyle(
              fontFamily = JetBrainsMonoFamily,
              fontSize = 13.5.sp,
              color = MaterialTheme.colorScheme.onSurface,
            ),
            keyboardOptions = KeyboardOptions(
              keyboardType = KeyboardType.Ascii,
              imeAction = ImeAction.Done,
            ),
            keyboardActions = KeyboardActions(onDone = { verifyAttempt() }),
            colors = OutlinedTextFieldDefaults.colors(
              focusedBorderColor = RoyalGold,
              unfocusedBorderColor = MaterialTheme.colorScheme.outline,
              errorBorderColor = SignalCrimson,
              focusedLabelColor = RoyalGold,
              unfocusedLabelColor = MaterialTheme.colorScheme.onSurfaceVariant,
              errorLabelColor = SignalCrimson,
              cursorColor = RoyalGold,
            ),
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier
              .fillMaxWidth()
              .testTag("vip_key_input"),
          )

          AnimatedVisibility(visible = displayError != null) {
            Surface(
              color = SignalCrimson.copy(alpha = 0.14f),
              shape = RoundedCornerShape(12.dp),
              border = BorderStroke(1.dp, SignalCrimson.copy(alpha = 0.5f)),
              modifier = Modifier
                .fillMaxWidth()
                .padding(top = 10.dp),
            ) {
              Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
              ) {
                Icon(
                  imageVector = Icons.Default.ErrorOutline,
                  contentDescription = null,
                  tint = SignalCrimson,
                  modifier = Modifier.size(18.dp),
                )
                Text(
                  text = displayError.orEmpty(),
                  style = MaterialTheme.typography.labelMedium,
                  color = SignalCrimson,
                  modifier = Modifier.testTag("vip_error_text"),
                )
              }
            }
          }

          Spacer(modifier = Modifier.height(16.dp))

          Button(
            onClick = verifyAttempt,
            enabled = !vipState.isVerifying,
            shape = RoundedCornerShape(999.dp),
            colors = ButtonDefaults.buttonColors(
              containerColor = RoyalGold,
              contentColor = OnRoyalGold,
              disabledContainerColor = RoyalGold.copy(alpha = 0.45f),
              disabledContentColor = OnRoyalGold.copy(alpha = 0.7f),
            ),
            contentPadding = PaddingValues(vertical = 12.dp, horizontal = 16.dp),
            modifier = Modifier
              .fillMaxWidth()
              .height(48.dp)
              .testTag("vip_submit_button"),
          ) {
            if (vipState.isVerifying) {
              CircularProgressIndicator(
                modifier = Modifier.size(17.dp),
                strokeWidth = 2.dp,
                color = OnRoyalGold,
              )
              Spacer(modifier = Modifier.width(8.dp))
              Text(
                text = stringResource(R.string.vip_verifying),
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
              )
            } else {
              Icon(
                imageVector = Icons.Default.VerifiedUser,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
              )
              Spacer(modifier = Modifier.width(8.dp))
              Text(
                text = stringResource(R.string.vip_submit_button),
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
              )
            }
          }
        }

        Spacer(modifier = Modifier.height(8.dp))

        TextButton(
          onClick = onDismiss,
          modifier = Modifier
            .fillMaxWidth()
            .height(48.dp)
            .testTag("vip_close_button"),
        ) {
          Text(
            text = stringResource(R.string.vip_close_button),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      }
    }
  }
}

internal fun formatVipCountdown(totalSeconds: Long): String {
  val clamped = totalSeconds.coerceAtLeast(0L)
  val hours = clamped / 3600L
  val minutes = (clamped % 3600L) / 60L
  val seconds = clamped % 60L
  return "%02d:%02d:%02d".format(hours, minutes, seconds)
}

private fun copyText(context: Context, label: String, text: String) {
  val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
  cm?.setPrimaryClip(ClipData.newPlainText(label, text))
}
