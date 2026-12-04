package com.example.presentation.common

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.BrokenImage
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.ZoomIn
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.core.util.AttachmentMediaHelper
import com.example.core.util.LogoUrlHelper
import com.example.core.util.ProfilePhotoHelper
import com.example.ui.theme.ClassicChurchBlue
import com.example.ui.theme.ErrorRed
import com.example.ui.theme.ErrorRedContainer
import com.example.ui.theme.SoftBlueBorder
import com.example.ui.theme.SoftBlueContainer
import com.example.ui.theme.SuccessGreen
import com.example.ui.theme.SuccessGreenContainer
import com.example.ui.theme.SurfaceWhite
import com.example.ui.theme.TextDeepNavy
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextSlate
import com.example.ui.theme.TextWhite
import com.example.ui.theme.AccentAmber
import com.example.ui.theme.SoftAmberContainer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Renders an Announcement or Event image attachment (either a compressed Gallery Data URI
 * or a Google Drive / HTTPS link with automatic Drive fallback), with built-in Tap-to-Zoom
 * and optional Remove Image button for Pastor & Super Admin.
 */
@Composable
fun AttachmentImagePreview(
  imageUrl: String,
  title: String,
  modifier: Modifier = Modifier,
  height: Dp = 188.dp,
  showStorageBadge: Boolean = false,
  canRemoveImage: Boolean = false,
  onRemoveImageClick: (() -> Unit)? = null,
  testTagPrefix: String = "attachment"
) {
  if (!AttachmentMediaHelper.hasAttachment(imageUrl)) return

  var showZoomViewer by remember { mutableStateOf(false) }
  val isInline = remember(imageUrl) { AttachmentMediaHelper.isInlineUploadedImage(imageUrl) }
  val sizeLabel = remember(imageUrl) {
    if (isInline) {
      AttachmentMediaHelper.formatStorageSize(AttachmentMediaHelper.estimateInlineStorageBytes(imageUrl))
    } else {
      "Drive / Link • 0 KB"
    }
  }

  if (showZoomViewer) {
    ZoomableImageViewerDialog(
      imageUrl = imageUrl,
      title = title,
      onDismiss = { showZoomViewer = false }
    )
  }

  Column(modifier = modifier.fillMaxWidth()) {
    Box(
      modifier = Modifier
        .fillMaxWidth()
        .height(height)
        .clip(RoundedCornerShape(14.dp))
        .background(SoftBlueContainer)
        .clickable { showZoomViewer = true }
        .testTag("${testTagPrefix}_image_preview"),
      contentAlignment = Alignment.Center
    ) {
      AttachmentRawImage(
        imageUrl = imageUrl,
        contentDescription = "$title image attachment",
        contentScale = ContentScale.Crop,
        modifier = Modifier.fillMaxSize()
      )

      // Subtle bottom-end Tap-to-Zoom badge
      Surface(
        shape = RoundedCornerShape(20.dp),
        color = Color.Black.copy(alpha = 0.62f),
        modifier = Modifier
          .align(Alignment.BottomEnd)
          .padding(10.dp)
      ) {
        Row(
          modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
          verticalAlignment = Alignment.CenterVertically
        ) {
          Icon(
            imageVector = Icons.Default.ZoomIn,
            contentDescription = "Tap to zoom",
            tint = Color.White,
            modifier = Modifier.size(14.dp)
          )
          Spacer(modifier = Modifier.width(4.dp))
          Text(
            text = "Tap to zoom",
            color = Color.White,
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold)
          )
        }
      }

      if (showStorageBadge) {
        Surface(
          shape = RoundedCornerShape(20.dp),
          color = Color.Black.copy(alpha = 0.62f),
          modifier = Modifier
            .align(Alignment.BottomStart)
            .padding(10.dp)
        ) {
          Text(
            text = sizeLabel,
            color = Color.White,
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp)
          )
        }
      }

      if (canRemoveImage && onRemoveImageClick != null) {
        Surface(
          shape = RoundedCornerShape(20.dp),
          color = ErrorRed.copy(alpha = 0.90f),
          modifier = Modifier
            .align(Alignment.TopEnd)
            .padding(8.dp)
            .clickable { onRemoveImageClick() }
            .testTag("${testTagPrefix}_remove_image_button")
        ) {
          Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
          ) {
            Icon(
              imageVector = Icons.Default.DeleteOutline,
              contentDescription = "Remove image only",
              tint = Color.White,
              modifier = Modifier.size(15.dp)
            )
            Spacer(modifier = Modifier.width(4.dp))
            Text(
              text = "Remove Image",
              color = Color.White,
              style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold)
            )
          }
        }
      }
    }
  }
}

/**
 * Low-level renderer that decodes Base64 Data URIs directly on-device or loads HTTPS/Google Drive
 * URLs with automatic alternate-Drive-endpoint fallback via Coil.
 */
@Composable
fun AttachmentRawImage(
  imageUrl: String,
  contentDescription: String?,
  modifier: Modifier = Modifier,
  contentScale: ContentScale = ContentScale.Fit
) {
  val isInline = remember(imageUrl) { AttachmentMediaHelper.isInlineUploadedImage(imageUrl) }

  if (isInline) {
    val bitmap = remember(imageUrl) { ProfilePhotoHelper.decodeDataUriBitmap(imageUrl) }
    if (bitmap != null) {
      Image(
        bitmap = bitmap.asImageBitmap(),
        contentDescription = contentDescription,
        contentScale = contentScale,
        modifier = modifier
      )
    } else {
      BrokenAttachmentPlaceholder(modifier = modifier)
    }
  } else {
    val primaryUrl = remember(imageUrl) { LogoUrlHelper.resolveDisplayUrl(imageUrl) }
    val fallbackUrl = remember(imageUrl) { LogoUrlHelper.fallbackDisplayUrl(imageUrl) }
    var stage by remember(primaryUrl, fallbackUrl) { mutableIntStateOf(0) }
    val activeUrl = when (stage) {
      0 -> primaryUrl
      1 -> fallbackUrl?.takeIf { it != primaryUrl }
      else -> null
    }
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
        modifier = modifier
      )
    } else {
      BrokenAttachmentPlaceholder(modifier = modifier)
    }
  }
}

@Composable
private fun BrokenAttachmentPlaceholder(modifier: Modifier = Modifier) {
  Box(
    modifier = modifier.background(SoftBlueContainer),
    contentAlignment = Alignment.Center
  ) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
      Icon(
        imageVector = Icons.Default.BrokenImage,
        contentDescription = "Unable to load image",
        tint = TextSlate,
        modifier = Modifier.size(32.dp)
      )
      Spacer(modifier = Modifier.height(4.dp))
      Text(
        text = "Image unavailable",
        style = MaterialTheme.typography.labelSmall.copy(color = TextSlate)
      )
    }
  }
}

/**
 * Full-screen dark lightbox viewer supporting pinch-to-zoom, pan, and double-tap zoom (1x <-> 2.5x).
 */
@Composable
fun ZoomableImageViewerDialog(
  imageUrl: String,
  title: String,
  onDismiss: () -> Unit
) {
  var scale by remember { mutableFloatStateOf(1f) }
  var offset by remember { mutableStateOf(Offset.Zero) }

  Dialog(
    onDismissRequest = onDismiss,
    properties = DialogProperties(
      usePlatformDefaultWidth = false,
      dismissOnBackPress = true,
      dismissOnClickOutside = true
    )
  ) {
    Box(
      modifier = Modifier
        .fillMaxSize()
        .background(Color.Black.copy(alpha = 0.94f))
        .testTag("zoomable_image_viewer")
    ) {
      // Zoomable & pannable poster image
      Box(
        modifier = Modifier
          .fillMaxSize()
          .pointerInput(Unit) {
            detectTapGestures(
              onDoubleTap = {
                if (scale > 1.15f) {
                  scale = 1f
                  offset = Offset.Zero
                } else {
                  scale = 2.5f
                }
              }
            )
          }
          .pointerInput(Unit) {
            detectTransformGestures { _, pan, zoom, _ ->
              val nextScale = (scale * zoom).coerceIn(1f, 4f)
              scale = nextScale
              if (nextScale <= 1.02f) {
                offset = Offset.Zero
              } else {
                val maxPanX = (size.width * (nextScale - 1f)) / 2f
                val maxPanY = (size.height * (nextScale - 1f)) / 2f
                offset = Offset(
                  x = (offset.x + pan.x).coerceIn(-maxPanX, maxPanX),
                  y = (offset.y + pan.y).coerceIn(-maxPanY, maxPanY)
                )
              }
            }
          },
        contentAlignment = Alignment.Center
      ) {
        AttachmentRawImage(
          imageUrl = imageUrl,
          contentDescription = "$title full screen preview",
          contentScale = ContentScale.Fit,
          modifier = Modifier
            .fillMaxSize()
            .graphicsLayer {
              scaleX = scale
              scaleY = scale
              translationX = offset.x
              translationY = offset.y
            }
        )
      }

      // Top overlay bar with title, reset zoom, and close button
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .align(Alignment.TopCenter)
          .background(Color.Black.copy(alpha = 0.55f))
          .padding(horizontal = 12.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
      ) {
        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
          Text(
            text = title.ifBlank { "Image Preview" },
            color = Color.White,
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
          )
          Text(
            text = "Pinch or double-tap to zoom",
            color = Color.White.copy(alpha = 0.78f),
            style = MaterialTheme.typography.labelSmall
          )
        }

        if (scale > 1.05f) {
          IconButton(
            onClick = {
              scale = 1f
              offset = Offset.Zero
            },
            modifier = Modifier
              .size(48.dp)
              .clip(CircleShape)
              .background(Color.White.copy(alpha = 0.14f))
              .testTag("zoom_viewer_reset_button")
          ) {
            Icon(
              imageVector = Icons.Default.Refresh,
              contentDescription = "Reset zoom",
              tint = Color.White
            )
          }
          Spacer(modifier = Modifier.width(6.dp))
        }

        IconButton(
          onClick = onDismiss,
          modifier = Modifier
            .size(48.dp)
            .clip(CircleShape)
            .background(Color.White.copy(alpha = 0.16f))
            .testTag("zoom_viewer_close_button")
        ) {
          Icon(
            imageVector = Icons.Default.Close,
            contentDescription = "Close image preview",
            tint = Color.White
          )
        }
      }
    }
  }
}

/**
 * Hybrid Attachment Picker used inside Publish Announcement and Create/Edit Event dialogs.
 * Lets Pastor/Admin pick a compressed gallery image (Android Photo Picker) OR paste a Google Drive / HTTPS link.
 */
@Composable
fun AttachmentPickerSection(
  imageUrl: String,
  onImageUrlChanged: (String) -> Unit,
  modifier: Modifier = Modifier,
  onValidationErrorChanged: (String?) -> Unit = {}
) {
  val context = LocalContext.current
  val coroutineScope = rememberCoroutineScope()

  // 0 = Gallery Upload (Auto-compressed), 1 = Google Drive / HTTPS Link
  var selectedMode by remember {
    mutableIntStateOf(if (AttachmentMediaHelper.isExternalImageLink(imageUrl)) 1 else 0)
  }
  var linkInput by remember {
    mutableStateOf(if (AttachmentMediaHelper.isExternalImageLink(imageUrl)) imageUrl else "")
  }
  var isCompressing by remember { mutableStateOf(false) }
  var localError by remember { mutableStateOf<String?>(null) }

  val photoPickerLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.PickVisualMedia()
  ) { uri ->
    if (uri != null) {
      isCompressing = true
      localError = null
      onValidationErrorChanged(null)
      coroutineScope.launch {
        val dataUri = withContext(Dispatchers.IO) {
          AttachmentMediaHelper.encodePosterUriToDataUri(context, uri)
        }
        isCompressing = false
        if (dataUri != null) {
          linkInput = ""
          onImageUrlChanged(dataUri)
        } else {
          val msg = "Could not process selected photo. Try another image or paste a Google Drive link."
          localError = msg
          onValidationErrorChanged(msg)
        }
      }
    }
  }

  Surface(
    modifier = modifier.fillMaxWidth(),
    shape = RoundedCornerShape(14.dp),
    color = SoftBlueContainer.copy(alpha = 0.45f),
    border = BorderStroke(1.dp, SoftBlueBorder)
  ) {
    Column(
      modifier = Modifier.padding(12.dp),
      verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
      ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
          Icon(
            imageVector = Icons.Default.Image,
            contentDescription = null,
            tint = ClassicChurchBlue,
            modifier = Modifier.size(18.dp)
          )
          Spacer(modifier = Modifier.width(6.dp))
          Text(
            text = "Image Attachment (Optional)",
            style = MaterialTheme.typography.labelLarge.copy(
              fontWeight = FontWeight.Bold,
              color = TextDeepNavy
            )
          )
        }
        if (AttachmentMediaHelper.hasAttachment(imageUrl)) {
          Surface(
            shape = RoundedCornerShape(8.dp),
            color = ErrorRedContainer,
            modifier = Modifier
              .clickable {
                linkInput = ""
                localError = null
                onValidationErrorChanged(null)
                onImageUrlChanged("")
              }
              .testTag("picker_clear_attachment_button")
          ) {
            Row(
              modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
              verticalAlignment = Alignment.CenterVertically
            ) {
              Icon(
                imageVector = Icons.Default.DeleteOutline,
                contentDescription = "Remove attached image",
                tint = ErrorRed,
                modifier = Modifier.size(14.dp)
              )
              Spacer(modifier = Modifier.width(3.dp))
              Text(
                text = "Remove",
                color = ErrorRed,
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold)
              )
            }
          }
        }
      }

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
      ) {
        FilterChip(
          selected = selectedMode == 0,
          onClick = {
            selectedMode = 0
            localError = null
            onValidationErrorChanged(null)
          },
          label = { Text("Gallery (Compressed)", fontSize = 12.sp) },
          leadingIcon = {
            Icon(Icons.Default.AddPhotoAlternate, contentDescription = null, modifier = Modifier.size(16.dp))
          },
          colors = FilterChipDefaults.filterChipColors(
            selectedContainerColor = ClassicChurchBlue,
            selectedLabelColor = TextWhite,
            selectedLeadingIconColor = TextWhite,
            containerColor = SurfaceWhite,
            labelColor = TextDeepNavy
          ),
          modifier = Modifier.testTag("attachment_mode_gallery_chip")
        )
        FilterChip(
          selected = selectedMode == 1,
          onClick = {
            selectedMode = 1
            localError = null
            onValidationErrorChanged(null)
          },
          label = { Text("Drive Link (0 KB)", fontSize = 12.sp) },
          leadingIcon = {
            Icon(Icons.Default.Link, contentDescription = null, modifier = Modifier.size(16.dp))
          },
          colors = FilterChipDefaults.filterChipColors(
            selectedContainerColor = ClassicChurchBlue,
            selectedLabelColor = TextWhite,
            selectedLeadingIconColor = TextWhite,
            containerColor = SurfaceWhite,
            labelColor = TextDeepNavy
          ),
          modifier = Modifier.testTag("attachment_mode_drive_chip")
        )
      }

      if (selectedMode == 0) {
        OutlinedButton(
          onClick = {
            photoPickerLauncher.launch(
              PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
            )
          },
          enabled = !isCompressing,
          shape = RoundedCornerShape(10.dp),
          border = BorderStroke(1.dp, ClassicChurchBlue),
          colors = ButtonDefaults.outlinedButtonColors(
            containerColor = SurfaceWhite,
            contentColor = ClassicChurchBlue
          ),
          modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .testTag("pick_gallery_attachment_button")
        ) {
          if (isCompressing) {
            CircularProgressIndicator(
              modifier = Modifier.size(18.dp),
              strokeWidth = 2.dp,
              color = ClassicChurchBlue
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text("Compressing photo...", fontWeight = FontWeight.SemiBold)
          } else {
            Icon(
              imageVector = Icons.Default.AddPhotoAlternate,
              contentDescription = null,
              modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
              text = if (AttachmentMediaHelper.isInlineUploadedImage(imageUrl)) "Change Gallery Photo" else "Pick Photo from Gallery",
              fontWeight = FontWeight.Bold
            )
          }
        }
        Text(
          text = "Auto-compressed (~100–200 KB) for crisp posters & low database usage.",
          style = MaterialTheme.typography.labelSmall.copy(color = TextSlate)
        )
      } else {
        OutlinedTextField(
          value = linkInput,
          onValueChange = { raw ->
            linkInput = raw
            if (raw.isBlank()) {
              localError = null
              onValidationErrorChanged(null)
              onImageUrlChanged("")
            } else {
              val res = LogoUrlHelper.normalizeLogoUrl(raw)
              if (res.isSuccess) {
                localError = null
                onValidationErrorChanged(null)
                onImageUrlChanged(res.getOrThrow())
              } else {
                val msg = res.exceptionOrNull()?.message ?: "Enter a valid https:// Google Drive or image link."
                localError = msg
                onValidationErrorChanged(msg)
              }
            }
          },
          label = { Text("Google Drive or HTTPS Image Link") },
          placeholder = { Text("https://drive.google.com/file/d/.../view", color = TextMuted) },
          singleLine = true,
          isError = localError != null,
          trailingIcon = {
            if (linkInput.isNotBlank()) {
              IconButton(
                onClick = {
                  linkInput = ""
                  localError = null
                  onValidationErrorChanged(null)
                  onImageUrlChanged("")
                },
                modifier = Modifier.size(48.dp)
              ) {
                Icon(Icons.Default.Clear, contentDescription = "Clear link", tint = TextSlate)
              }
            }
          },
          colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = ClassicChurchBlue,
            unfocusedBorderColor = SoftBlueBorder,
            focusedTextColor = TextDeepNavy,
            unfocusedTextColor = TextDeepNavy,
            focusedContainerColor = SurfaceWhite,
            unfocusedContainerColor = SurfaceWhite,
            cursorColor = ClassicChurchBlue
          ),
          shape = RoundedCornerShape(10.dp),
          modifier = Modifier
            .fillMaxWidth()
            .testTag("attachment_drive_link_input")
        )
        Text(
          text = "Uses 0 KB database storage. In Drive, set Share access to \"Anyone with the link\".",
          style = MaterialTheme.typography.labelSmall.copy(color = TextSlate)
        )
      }

      if (!localError.isNullOrBlank()) {
        Text(
          text = localError!!,
          style = MaterialTheme.typography.labelSmall.copy(color = ErrorRed, fontWeight = FontWeight.SemiBold)
        )
      }

      if (AttachmentMediaHelper.hasAttachment(imageUrl)) {
        val isInline = AttachmentMediaHelper.isInlineUploadedImage(imageUrl)
        val badgeText = if (isInline) {
          "Ready • ${AttachmentMediaHelper.formatStorageSize(AttachmentMediaHelper.estimateInlineStorageBytes(imageUrl))} compressed"
        } else {
          "Drive / HTTPS link ready • 0 KB DB storage"
        }
        Surface(
          shape = RoundedCornerShape(8.dp),
          color = SuccessGreenContainer
        ) {
          Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
          ) {
            Icon(
              imageVector = Icons.Default.CheckCircle,
              contentDescription = null,
              tint = SuccessGreen,
              modifier = Modifier.size(14.dp)
            )
            Spacer(modifier = Modifier.width(4.dp))
            Text(
              text = badgeText,
              style = MaterialTheme.typography.labelSmall.copy(
                color = SuccessGreen,
                fontWeight = FontWeight.Bold
              )
            )
          }
        }
        AttachmentImagePreview(
          imageUrl = imageUrl,
          title = "Attachment Preview",
          height = 140.dp,
          showStorageBadge = false,
          canRemoveImage = false,
          testTagPrefix = "picker_preview"
        )
      }
    }
  }
}

/**
 * Storage summary & 1-tap Old Image Cleanup bar for Pastor & Super Admin.
 */
@Composable
fun StorageCleanupBanner(
  sectionLabel: String,
  imageUrlsWithCreatedAt: List<Pair<String, Long>>,
  isCleaning: Boolean,
  onCleanupOldImages: (olderThanDays: Int) -> Unit,
  modifier: Modifier = Modifier
) {
  val inlineItems = remember(imageUrlsWithCreatedAt) {
    imageUrlsWithCreatedAt.filter { AttachmentMediaHelper.isInlineUploadedImage(it.first) }
  }
  val driveCount = remember(imageUrlsWithCreatedAt) {
    imageUrlsWithCreatedAt.count { AttachmentMediaHelper.isExternalImageLink(it.first) }
  }
  val totalInlineBytes = remember(inlineItems) {
    inlineItems.sumOf { AttachmentMediaHelper.estimateInlineStorageBytes(it.first) }
  }
  val oldInlineCount = remember(inlineItems) {
    inlineItems.count { AttachmentMediaHelper.isOlderThanDays(it.second, AttachmentMediaHelper.DEFAULT_CLEANUP_DAYS) }
  }

  if (inlineItems.isEmpty() && driveCount == 0) return

  var showCleanupDialog by remember { mutableStateOf(false) }

  if (showCleanupDialog) {
    AlertDialog(
      onDismissRequest = { if (!isCleaning) showCleanupDialog = false },
      containerColor = SurfaceWhite,
      title = {
        Text(
          text = "Clean Up $sectionLabel Images",
          style = MaterialTheme.typography.titleMedium.copy(
            fontWeight = FontWeight.Bold,
            color = TextDeepNavy
          )
        )
      },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
          Text(
            text = "Clearing uploaded images frees Firestore storage while keeping all text, dates, and RSVP records intact. Google Drive links use 0 KB and are preserved.",
            style = MaterialTheme.typography.bodySmall.copy(color = TextSlate, lineHeight = 19.sp)
          )
          Surface(
            shape = RoundedCornerShape(10.dp),
            color = SoftBlueContainer
          ) {
            Column(modifier = Modifier.fillMaxWidth().padding(12.dp)) {
              Text(
                text = "Current usage: ${inlineItems.size} uploaded (${AttachmentMediaHelper.formatStorageSize(totalInlineBytes)})",
                style = MaterialTheme.typography.labelMedium.copy(
                  fontWeight = FontWeight.Bold,
                  color = ClassicChurchBlue
                )
              )
              Text(
                text = "$oldInlineCount uploaded images older than ${AttachmentMediaHelper.DEFAULT_CLEANUP_DAYS} days • $driveCount Drive links (0 KB)",
                style = MaterialTheme.typography.labelSmall.copy(color = TextSlate)
              )
            }
          }
        }
      },
      confirmButton = {
        Column(
          verticalArrangement = Arrangement.spacedBy(6.dp),
          horizontalAlignment = Alignment.End
        ) {
          if (oldInlineCount > 0) {
            Button(
              onClick = {
                showCleanupDialog = false
                onCleanupOldImages(AttachmentMediaHelper.DEFAULT_CLEANUP_DAYS)
              },
              enabled = !isCleaning,
              shape = RoundedCornerShape(10.dp),
              colors = ButtonDefaults.buttonColors(containerColor = ClassicChurchBlue, contentColor = TextWhite),
              modifier = Modifier.heightIn(min = 48.dp).testTag("cleanup_old_30d_confirm")
            ) {
              Text("Clear Older Than 30 Days ($oldInlineCount)", fontWeight = FontWeight.Bold)
            }
          }
          if (inlineItems.isNotEmpty()) {
            Button(
              onClick = {
                showCleanupDialog = false
                onCleanupOldImages(0)
              },
              enabled = !isCleaning,
              shape = RoundedCornerShape(10.dp),
              colors = ButtonDefaults.buttonColors(containerColor = ErrorRed, contentColor = TextWhite),
              modifier = Modifier.heightIn(min = 48.dp).testTag("cleanup_all_inline_confirm")
            ) {
              Text("Clear All Uploaded Images (${inlineItems.size})", fontWeight = FontWeight.Bold)
            }
          }
        }
      },
      dismissButton = {
        OutlinedButton(
          onClick = { showCleanupDialog = false },
          enabled = !isCleaning,
          shape = RoundedCornerShape(10.dp),
          border = BorderStroke(1.dp, SoftBlueBorder),
          modifier = Modifier.heightIn(min = 48.dp)
        ) {
          Text("Cancel", color = TextDeepNavy, fontWeight = FontWeight.SemiBold)
        }
      }
    )
  }

  Card(
    modifier = modifier
      .fillMaxWidth()
      .testTag("storage_cleanup_banner"),
    shape = RoundedCornerShape(14.dp),
    colors = CardDefaults.cardColors(
      containerColor = if (oldInlineCount > 0) SoftAmberContainer else SurfaceWhite
    ),
    border = BorderStroke(1.dp, if (oldInlineCount > 0) AccentAmber.copy(alpha = 0.45f) else SoftBlueBorder)
  ) {
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 14.dp, vertical = 10.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.SpaceBetween
    ) {
      Row(
        modifier = Modifier.weight(1f),
        verticalAlignment = Alignment.CenterVertically
      ) {
        Icon(
          imageVector = Icons.Default.CleaningServices,
          contentDescription = null,
          tint = if (oldInlineCount > 0) AccentAmber else ClassicChurchBlue,
          modifier = Modifier.size(20.dp)
        )
        Spacer(modifier = Modifier.width(10.dp))
        Column {
          Text(
            text = "${inlineItems.size} uploaded (${AttachmentMediaHelper.formatStorageSize(totalInlineBytes)}) • $driveCount Drive links",
            style = MaterialTheme.typography.labelMedium.copy(
              fontWeight = FontWeight.Bold,
              color = TextDeepNavy
            )
          )
          Text(
            text = if (oldInlineCount > 0) {
              "$oldInlineCount images older than 30 days can be cleared"
            } else {
              "Remove images anytime without deleting posts"
            },
            style = MaterialTheme.typography.labelSmall.copy(color = TextSlate)
          )
        }
      }

      if (inlineItems.isNotEmpty()) {
        Spacer(modifier = Modifier.width(8.dp))
        OutlinedButton(
          onClick = { showCleanupDialog = true },
          enabled = !isCleaning,
          shape = RoundedCornerShape(10.dp),
          border = BorderStroke(1.dp, ClassicChurchBlue),
          contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
          modifier = Modifier
            .heightIn(min = 48.dp)
            .testTag("open_storage_cleanup_button")
        ) {
          if (isCleaning) {
            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = ClassicChurchBlue)
          } else {
            Text(
              text = "Clean Up",
              color = ClassicChurchBlue,
              style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold)
            )
          }
        }
      }
    }
  }
}
