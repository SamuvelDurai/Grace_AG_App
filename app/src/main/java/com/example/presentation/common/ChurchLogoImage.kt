package com.example.presentation.common

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.R
import com.example.core.util.LogoUrlHelper
import com.example.ui.theme.ClassicChurchBlue
import com.example.ui.theme.ErrorRed
import com.example.ui.theme.SoftBlueBorder
import com.example.ui.theme.SoftBlueContainer
import com.example.ui.theme.SuccessGreen
import com.example.ui.theme.SuccessGreenContainer
import com.example.ui.theme.SurfaceWhite
import com.example.ui.theme.TextDeepNavy
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextSlate
import com.example.ui.theme.TextWhite

/**
 * Displays the configured church logo from a Google Drive / HTTPS URL with automatic fallback
 * to an alternate Drive image endpoint and finally the bundled R.drawable.ic_church_logo.
 */
@Composable
fun ChurchLogoImage(
  logoUrl: String,
  contentDescription: String?,
  modifier: Modifier = Modifier,
  contentScale: ContentScale = ContentScale.Crop
) {
  val primaryUrl = remember(logoUrl) { LogoUrlHelper.resolveDisplayUrl(logoUrl) }
  val fallbackUrl = remember(logoUrl) { LogoUrlHelper.fallbackDisplayUrl(logoUrl) }
  // 0 = primaryUrl, 1 = fallbackUrl, 2 = local drawable only
  var stage by remember(primaryUrl, fallbackUrl) { mutableIntStateOf(0) }

  val activeUrl = when (stage) {
    0 -> primaryUrl
    1 -> fallbackUrl?.takeIf { it != primaryUrl }
    else -> null
  }

  Box(
    modifier = modifier,
    contentAlignment = Alignment.Center
  ) {
    // Always render built-in logo behind AsyncImage so loading/offline states look clean
    Image(
      painter = painterResource(id = R.drawable.ic_church_logo),
      contentDescription = contentDescription,
      contentScale = contentScale,
      modifier = Modifier.fillMaxSize()
    )

    if (!activeUrl.isNullOrBlank()) {
      val context = LocalContext.current
      AsyncImage(
        model = ImageRequest.Builder(context)
          .data(activeUrl)
          .crossfade(true)
          .build(),
        contentDescription = contentDescription,
        contentScale = contentScale,
        onError = {
          stage = if (stage == 0 && !fallbackUrl.isNullOrBlank() && fallbackUrl != primaryUrl) 1 else 2
        },
        modifier = Modifier
          .fillMaxSize()
          .background(Color.White)
      )
    }
  }
}

/**
 * Reusable card allowing Super Admin and Pastor to update the Church Logo via a Google Drive
 * share link (or direct HTTPS image URL) with live preview and reset to default.
 */
@Composable
fun ChurchLogoSettingsCard(
  currentLogoUrl: String,
  isSaving: Boolean,
  onSaveLogoUrl: (String) -> Unit,
  modifier: Modifier = Modifier
) {
  var linkInput by remember { mutableStateOf(currentLogoUrl) }
  LaunchedEffect(currentLogoUrl) {
    linkInput = currentLogoUrl
  }

  val validationResult = remember(linkInput) { LogoUrlHelper.normalizeLogoUrl(linkInput) }
  val previewUrl = validationResult.getOrNull().orEmpty()
  val validationError = validationResult.exceptionOrNull()?.message
  val isDriveLink = remember(linkInput) { LogoUrlHelper.isGoogleDriveLink(linkInput) }
  val hasChanges = previewUrl != currentLogoUrl.trim()

  val fieldColors = OutlinedTextFieldDefaults.colors(
    focusedTextColor = TextDeepNavy,
    unfocusedTextColor = TextDeepNavy,
    focusedBorderColor = ClassicChurchBlue,
    unfocusedBorderColor = SoftBlueBorder,
    focusedLabelColor = ClassicChurchBlue,
    unfocusedLabelColor = TextSlate,
    focusedContainerColor = SurfaceWhite,
    unfocusedContainerColor = SurfaceWhite,
    cursorColor = ClassicChurchBlue
  )

  Card(
    modifier = modifier
      .fillMaxWidth()
      .testTag("church_logo_settings_card"),
    shape = RoundedCornerShape(18.dp),
    colors = CardDefaults.cardColors(containerColor = SurfaceWhite),
    border = BorderStroke(1.dp, SoftBlueBorder),
    elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
  ) {
    Column(modifier = Modifier.padding(16.dp)) {
      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
      ) {
        Box(
          modifier = Modifier
            .size(72.dp)
            .clip(CircleShape)
            .background(SoftBlueContainer)
            .border(BorderStroke(2.dp, ClassicChurchBlue.copy(alpha = 0.25f)), CircleShape),
          contentAlignment = Alignment.Center
        ) {
          ChurchLogoImage(
            logoUrl = previewUrl,
            contentDescription = "Church logo preview",
            modifier = Modifier
              .size(64.dp)
              .clip(CircleShape)
          )
        }

        Column(modifier = Modifier.weight(1f)) {
          Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
              imageVector = Icons.Default.Image,
              contentDescription = null,
              tint = ClassicChurchBlue,
              modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
              text = "Church Logo (Google Drive)",
              style = MaterialTheme.typography.titleMedium.copy(
                fontWeight = FontWeight.Bold,
                color = TextDeepNavy
              )
            )
          }
          Spacer(modifier = Modifier.height(4.dp))
          Text(
            text = "Paste a Google Drive share link to update the church logo across the app & web portal.",
            style = MaterialTheme.typography.bodySmall.copy(color = TextSlate)
          )
          Spacer(modifier = Modifier.height(6.dp))
          if (linkInput.isBlank()) {
            Surface(
              shape = RoundedCornerShape(8.dp),
              color = SoftBlueContainer
            ) {
              Text(
                text = "Using default church logo",
                color = ClassicChurchBlue,
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
              )
            }
          } else if (validationError == null) {
            Surface(
              shape = RoundedCornerShape(8.dp),
              color = SuccessGreenContainer
            ) {
              Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
              ) {
                Icon(
                  imageVector = Icons.Default.CheckCircle,
                  contentDescription = null,
                  tint = SuccessGreen,
                  modifier = Modifier.size(14.dp)
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                  text = if (isDriveLink) "Google Drive link ready" else "Direct HTTPS image ready",
                  color = SuccessGreen,
                  style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold)
                )
              }
            }
          }
        }
      }

      Spacer(modifier = Modifier.height(14.dp))

      OutlinedTextField(
        value = linkInput,
        onValueChange = { linkInput = it },
        label = { Text("Google Drive Share Link or HTTPS Image URL") },
        placeholder = { Text("https://drive.google.com/file/d/.../view", color = TextMuted) },
        leadingIcon = {
          Icon(
            imageVector = Icons.Default.Link,
            contentDescription = null,
            tint = ClassicChurchBlue
          )
        },
        trailingIcon = {
          if (linkInput.isNotBlank()) {
            IconButton(
              onClick = { linkInput = "" },
              modifier = Modifier.size(48.dp)
            ) {
              Icon(
                imageVector = Icons.Default.Clear,
                contentDescription = "Clear logo link",
                tint = TextSlate
              )
            }
          }
        },
        isError = validationError != null,
        supportingText = {
          if (validationError != null) {
            Text(validationError, color = ErrorRed)
          } else {
            Text(
              "Tip: In Google Drive, set Share access to \"Anyone with the link\" (Viewer) so all believers can see the logo.",
              color = TextSlate
            )
          }
        },
        singleLine = true,
        colors = fieldColors,
        modifier = Modifier
          .fillMaxWidth()
          .testTag("church_logo_url_input")
      )

      Spacer(modifier = Modifier.height(12.dp))

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp)
      ) {
        if (currentLogoUrl.isNotBlank()) {
          OutlinedButton(
            onClick = {
              linkInput = ""
              onSaveLogoUrl("")
            },
            enabled = !isSaving,
            shape = RoundedCornerShape(12.dp),
            border = BorderStroke(1.dp, SoftBlueBorder),
            colors = ButtonDefaults.outlinedButtonColors(contentColor = TextDeepNavy),
            modifier = Modifier
              .weight(1f)
              .heightIn(min = 48.dp)
              .testTag("reset_church_logo_button")
          ) {
            Icon(
              imageVector = Icons.Default.Restore,
              contentDescription = null,
              modifier = Modifier.size(16.dp)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text("Reset Default", fontWeight = FontWeight.SemiBold)
          }
        }

        Button(
          onClick = { onSaveLogoUrl(previewUrl) },
          enabled = !isSaving && validationError == null && (hasChanges || linkInput.isNotBlank()),
          shape = RoundedCornerShape(12.dp),
          colors = ButtonDefaults.buttonColors(
            containerColor = ClassicChurchBlue,
            contentColor = TextWhite
          ),
          modifier = Modifier
            .weight(1f)
            .heightIn(min = 48.dp)
            .testTag("save_church_logo_button")
        ) {
          if (isSaving) {
            CircularProgressIndicator(
              modifier = Modifier.size(18.dp),
              color = TextWhite,
              strokeWidth = 2.dp
            )
          } else {
            Icon(
              imageVector = Icons.Default.CloudUpload,
              contentDescription = null,
              tint = TextWhite,
              modifier = Modifier.size(16.dp)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text("Save Logo", color = TextWhite, fontWeight = FontWeight.Bold)
          }
        }
      }
    }
  }
}
