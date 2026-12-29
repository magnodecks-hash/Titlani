package com.titlani.mesh.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PriorityHigh
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.titlani.mesh.model.ChatMessage
import com.titlani.mesh.model.Contact
import com.titlani.mesh.model.MessageStatus
import com.titlani.mesh.qr.QrScannerDialogContent
import com.titlani.mesh.ui.theme.AmberImportant
import com.titlani.mesh.ui.theme.DangerRed
import com.titlani.mesh.ui.theme.EmeraldOk
import com.titlani.mesh.ui.theme.NeonBlue
import com.titlani.mesh.ui.theme.NeonGlowBg
import com.titlani.mesh.ui.theme.ObsidianBg
import com.titlani.mesh.ui.theme.SlateBorder
import com.titlani.mesh.ui.theme.SlateCard
import com.titlani.mesh.ui.theme.SlateElevated
import com.titlani.mesh.ui.theme.TextPrimary
import com.titlani.mesh.ui.theme.TextSecondary
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun ChatsScreen(
    state: TitlaniUiState,
    strings: AppStrings,
    viewModel: MainViewModel
) {
    var showAddDialog by remember { mutableStateOf(false) }
    var showQrScanner by remember { mutableStateOf(false) }
    var contactNameInput by remember { mutableStateOf("") }
    var contactKeyInput by remember { mutableStateOf("") }
    var keyError by remember { mutableStateOf<String?>(null) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp)
    ) {
        Spacer(modifier = Modifier.height(14.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = strings.directChatsTitle,
                style = MaterialTheme.typography.headlineSmall,
                color = TextPrimary
            )
            Button(
                onClick = {
                    contactNameInput = ""
                    contactKeyInput = ""
                    keyError = null
                    showAddDialog = true
                },
                colors = ButtonDefaults.buttonColors(containerColor = NeonBlue, contentColor = ObsidianBg),
                shape = RoundedCornerShape(12.dp),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)
            ) {
                Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text(strings.addContact, fontWeight = FontWeight.Bold)
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            contentPadding = PaddingValues(bottom = 20.dp)
        ) {
            if (state.pendingRequests.isNotEmpty()) {
                item {
                    Text(
                        text = strings.pendingRequestsTitle(state.pendingRequests.size),
                        style = MaterialTheme.typography.labelLarge,
                        color = AmberImportant,
                        modifier = Modifier.padding(vertical = 4.dp)
                    )
                }
                items(state.pendingRequests, key = { it.id }) { req ->
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(SlateCard)
                            .border(1.dp, AmberImportant.copy(alpha = 0.5f), RoundedCornerShape(16.dp))
                            .padding(14.dp)
                    ) {
                        Text(
                            text = strings.wantsToConnectFrom(req.fromName, req.groupName),
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = TextPrimary
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Button(
                                onClick = { viewModel.acceptContactRequest(req) },
                                colors = ButtonDefaults.buttonColors(containerColor = EmeraldOk, contentColor = ObsidianBg),
                                modifier = Modifier.weight(1f)
                            ) {
                                Text(strings.accept, fontWeight = FontWeight.Bold)
                            }
                            OutlinedButton(
                                onClick = { viewModel.rejectContactRequest(req) },
                                modifier = Modifier.weight(1f)
                            ) {
                                Text(strings.reject, color = TextSecondary)
                            }
                        }
                    }
                }
            }

            if (state.contacts.isEmpty()) {
                item {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 36.dp)
                            .clip(RoundedCornerShape(20.dp))
                            .background(SlateCard)
                            .border(1.dp, SlateBorder, RoundedCornerShape(20.dp))
                            .padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Icon(
                            Icons.Default.Lock,
                            contentDescription = null,
                            tint = NeonBlue,
                            modifier = Modifier.size(44.dp)
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        Text(
                            text = strings.noContactsTitle,
                            style = MaterialTheme.typography.titleMedium,
                            color = TextPrimary
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = strings.noContactsSubtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary
                        )
                        Spacer(modifier = Modifier.height(16.dp))
                        Button(
                            onClick = { showQrScanner = true },
                            colors = ButtonDefaults.buttonColors(containerColor = NeonBlue, contentColor = ObsidianBg),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Icon(Icons.Default.QrCodeScanner, contentDescription = null)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(strings.scanQrWithCamera, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            } else {
                items(state.contacts, key = { it.id }) { contact ->
                    val lastMsg = state.messages.lastOrNull { !it.isGroup && it.conversationId == contact.id }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(SlateCard)
                            .border(1.dp, SlateBorder, RoundedCornerShape(16.dp))
                            .clickable { viewModel.openContact(contact.id) }
                            .padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(46.dp)
                                .clip(CircleShape)
                                .background(NeonGlowBg)
                                .border(1.2.dp, NeonBlue, CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = contact.displayName.take(2).uppercase(),
                                color = NeonBlue,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = contact.displayName,
                                style = MaterialTheme.typography.titleMedium,
                                color = TextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = lastMsg?.text ?: strings.encryptedDirectHeader,
                                style = MaterialTheme.typography.bodySmall,
                                color = TextSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        if (contact.unreadCount > 0) {
                            Box(
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(NeonBlue)
                                    .padding(horizontal = 8.dp, vertical = 3.dp)
                            ) {
                                Text(
                                    text = contact.unreadCount.toString(),
                                    color = ObsidianBg,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.ExtraBold
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showAddDialog) {
        AlertDialog(
            onDismissRequest = { showAddDialog = false },
            containerColor = SlateCard,
            title = { Text(strings.addContactTitle, color = TextPrimary, fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedButton(
                        onClick = {
                            showAddDialog = false
                            showQrScanner = true
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Default.QrCodeScanner, contentDescription = null, tint = NeonBlue)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(strings.scanQrWithCamera, color = NeonBlue, fontWeight = FontWeight.Bold)
                    }
                    OutlinedTextField(
                        value = contactNameInput,
                        onValueChange = { contactNameInput = it },
                        label = { Text(strings.contactNameLabel) },
                        singleLine = true,
                        colors = titlaniTextFieldColors(),
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = contactKeyInput,
                        onValueChange = {
                            contactKeyInput = it
                            keyError = null
                        },
                        label = { Text(strings.contactKeyLabel) },
                        maxLines = 3,
                        colors = titlaniTextFieldColors(),
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (keyError != null) {
                        Text(keyError!!, color = DangerRed, style = MaterialTheme.typography.bodySmall)
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val ok = viewModel.addContactFromKey(contactKeyInput, contactNameInput)
                        if (ok) {
                            showAddDialog = false
                        } else {
                            keyError = strings.invalidDirectKey
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = NeonBlue, contentColor = ObsidianBg)
                ) {
                    Text(strings.save, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                OutlinedButton(onClick = { showAddDialog = false }) {
                    Text(strings.cancel, color = TextSecondary)
                }
            }
        )
    }

    if (showQrScanner) {
        Dialog(onDismissRequest = { showQrScanner = false }) {
            QrScannerDialogContent(
                title = strings.scanContactQrTitle,
                hint = strings.scanContactQrHint,
                permissionRationale = strings.cameraPermissionRationale,
                grantPermissionLabel = strings.grantCameraPermission,
                cancelLabel = strings.cancel,
                onQrScanned = { scanned ->
                    showQrScanner = false
                    contactKeyInput = scanned.trim()
                    keyError = null
                    showAddDialog = true
                },
                onDismiss = { showQrScanner = false }
            )
        }
    }
}

@Composable
fun DirectChatThreadScreen(
    contact: Contact,
    messages: List<ChatMessage>,
    strings: AppStrings,
    onBack: () -> Unit,
    onSend: (String, Boolean) -> Unit
) {
    var draft by remember { mutableStateOf("") }
    var isImportant by remember { mutableStateOf(false) }
    val listState = rememberLazyListState()

    LaunchedEffect(messages.size) {
        if (messages.isNotEmpty()) {
            listState.animateScrollToItem(messages.size - 1)
        }
    }

    Column(modifier = Modifier.fillMaxSize().background(ObsidianBg)) {
        // Cabecera del chat
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(SlateCard)
                .statusBarsPadding()
                .padding(horizontal = 8.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = null, tint = NeonBlue)
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = contact.displayName,
                    style = MaterialTheme.typography.titleMedium,
                    color = TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = strings.encryptedDirectHeader,
                    style = MaterialTheme.typography.labelSmall,
                    color = EmeraldOk
                )
            }
        }

        LazyColumn(
            state = listState,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(horizontal = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = PaddingValues(vertical = 12.dp)
        ) {
            items(messages, key = { it.id }) { msg ->
                MessageBubble(
                    message = msg,
                    strings = strings,
                    showSenderName = false,
                    onSenderClick = null
                )
            }
        }

        MessageComposer(
            draft = draft,
            placeholder = strings.typeEncryptedMessage,
            isImportant = isImportant,
            importantHint = strings.importantActiveHint,
            onDraftChange = { draft = it },
            onToggleImportant = { isImportant = !isImportant },
            onSend = {
                onSend(draft, isImportant)
                draft = ""
                isImportant = false
            }
        )
    }
}

@Composable
fun MessageBubble(
    message: ChatMessage,
    strings: AppStrings,
    showSenderName: Boolean,
    onSenderClick: (() -> Unit)?
) {
    val alignment = if (message.isOutgoing) Alignment.End else Alignment.Start
    val bubbleBg = if (message.isOutgoing) Color(0xFF0E3A54) else SlateCard
    val borderColor = when {
        message.isImportant -> AmberImportant
        message.isOutgoing -> NeonBlue.copy(alpha = 0.6f)
        else -> SlateBorder
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = alignment
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 300.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(bubbleBg)
                .border(1.dp, borderColor, RoundedCornerShape(16.dp))
                .padding(horizontal = 13.dp, vertical = 9.dp)
        ) {
            if (message.isImportant) {
                Text(
                    text = "! ${strings.importantBadge}",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.ExtraBold,
                    color = AmberImportant
                )
                Spacer(modifier = Modifier.height(2.dp))
            }
            if (showSenderName && !message.isOutgoing) {
                Text(
                    text = message.senderName,
                    style = MaterialTheme.typography.labelLarge,
                    color = NeonBlue,
                    modifier = if (onSenderClick != null) {
                        Modifier.clickable(onClick = onSenderClick)
                    } else {
                        Modifier
                    }
                )
                Spacer(modifier = Modifier.height(3.dp))
            }
            Text(
                text = message.text,
                style = MaterialTheme.typography.bodyLarge,
                color = TextPrimary
            )
            Spacer(modifier = Modifier.height(4.dp))
            val timeStr = remember(message.timestamp) {
                SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(message.timestamp))
            }
            val meta = buildString {
                append(timeStr)
                if (message.hopsUsed > 0) {
                    append(" · ")
                    append(strings.hopsFormat(message.hopsUsed))
                }
                if (message.isOutgoing) {
                    append(" · ")
                    append(
                        when (message.status) {
                            MessageStatus.SENDING -> strings.statusSending
                            MessageStatus.RELAYED -> strings.statusRelayed
                            MessageStatus.DELIVERED -> strings.statusDelivered
                        }
                    )
                }
            }
            Text(
                text = meta,
                style = MaterialTheme.typography.labelSmall,
                color = if (message.status == MessageStatus.DELIVERED && message.isOutgoing) EmeraldOk else TextSecondary
            )
        }
    }
}

@Composable
fun MessageComposer(
    draft: String,
    placeholder: String,
    isImportant: Boolean,
    importantHint: String,
    onDraftChange: (String) -> Unit,
    onToggleImportant: () -> Unit,
    onSend: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(SlateCard)
            .navigationBarsPadding()
            .imePadding()
            .padding(horizontal = 10.dp, vertical = 8.dp)
    ) {
        if (isImportant) {
            Text(
                text = importantHint,
                style = MaterialTheme.typography.labelSmall,
                color = AmberImportant,
                modifier = Modifier.padding(start = 6.dp, bottom = 6.dp)
            )
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            IconButton(
                onClick = onToggleImportant,
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(if (isImportant) AmberImportant else SlateElevated)
            ) {
                Icon(
                    Icons.Default.PriorityHigh,
                    contentDescription = "Important",
                    tint = if (isImportant) ObsidianBg else AmberImportant
                )
            }
            OutlinedTextField(
                value = draft,
                onValueChange = onDraftChange,
                placeholder = { Text(placeholder, color = TextSecondary) },
                maxLines = 4,
                colors = titlaniTextFieldColors(),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.weight(1f)
            )
            IconButton(
                onClick = { if (draft.isNotBlank()) onSend() },
                modifier = Modifier
                    .size(46.dp)
                    .clip(CircleShape)
                    .background(if (draft.isNotBlank()) NeonBlue else SlateElevated)
            ) {
                Icon(
                    Icons.AutoMirrored.Filled.Send,
                    contentDescription = "Send",
                    tint = if (draft.isNotBlank()) ObsidianBg else TextSecondary
                )
            }
        }
    }
}

@Composable
fun titlaniTextFieldColors() = OutlinedTextFieldDefaults.colors(
    focusedBorderColor = NeonBlue,
    unfocusedBorderColor = SlateBorder,
    focusedTextColor = TextPrimary,
    unfocusedTextColor = TextPrimary,
    focusedLabelColor = NeonBlue,
    unfocusedLabelColor = TextSecondary,
    cursorColor = NeonBlue
)
