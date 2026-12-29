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
import androidx.compose.material.icons.filled.BluetoothSearching
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.People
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
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.titlani.mesh.mesh.MeshEngine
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
import kotlin.math.abs

@Composable
fun ChatsScreen(
    state: TitlaniUiState,
    strings: AppStrings,
    viewModel: MainViewModel
) {
    var showAddDialog by remember { mutableStateOf(false) }
    var showQrScanner by remember { mutableStateOf(false) }
    var showContactsDialog by remember { mutableStateOf(false) }
    var showCameraFreeDiscovery by remember { mutableStateOf(false) }
    var contactNameInput by remember { mutableStateOf("") }
    var contactKeyInput by remember { mutableStateOf("") }
    var keyError by remember { mutableStateOf<String?>(null) }

    // Hilos activos: contactos que tienen mensajes o mensajes sin leer
    val activeThreadContacts = remember(state.contacts, state.messages) {
        val lastTimestampByContact = HashMap<String, Long>()
        for (m in state.messages) {
            if (!m.isGroup) {
                val prev = lastTimestampByContact[m.conversationId] ?: 0L
                if (m.timestamp >= prev) lastTimestampByContact[m.conversationId] = m.timestamp
            }
        }
        state.contacts
            .filter { lastTimestampByContact.containsKey(it.id) || it.unreadCount > 0 }
            .sortedByDescending { lastTimestampByContact[it.id] ?: it.addedAt }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp)
    ) {
        Spacer(modifier = Modifier.height(14.dp))
        Text(
            text = strings.directChatsTitle,
            style = MaterialTheme.typography.headlineSmall,
            color = TextPrimary
        )
        Spacer(modifier = Modifier.height(10.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            OutlinedButton(
                onClick = { showContactsDialog = true },
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.weight(1f)
            ) {
                Icon(Icons.Default.People, contentDescription = null, tint = NeonBlue, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text(strings.contactsBtn(state.contacts.size), color = NeonBlue, fontWeight = FontWeight.Bold, maxLines = 1)
            }
            Button(
                onClick = {
                    contactNameInput = ""
                    contactKeyInput = ""
                    keyError = null
                    showAddDialog = true
                },
                colors = ButtonDefaults.buttonColors(containerColor = NeonBlue, contentColor = ObsidianBg),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.weight(1f)
            ) {
                Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text(strings.addContact, fontWeight = FontWeight.Bold, maxLines = 1)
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
                            .padding(top = 24.dp)
                            .clip(RoundedCornerShape(20.dp))
                            .background(SlateCard)
                            .border(1.dp, SlateBorder, RoundedCornerShape(20.dp))
                            .padding(22.dp),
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
                            color = TextSecondary,
                            textAlign = TextAlign.Center
                        )
                        Spacer(modifier = Modifier.height(14.dp))
                        Button(
                            onClick = { showQrScanner = true },
                            colors = ButtonDefaults.buttonColors(containerColor = NeonBlue, contentColor = ObsidianBg),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Default.QrCodeScanner, contentDescription = null)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(strings.scanQrWithCamera, fontWeight = FontWeight.Bold)
                        }
                        Spacer(modifier = Modifier.height(8.dp))
                        OutlinedButton(
                            onClick = { showCameraFreeDiscovery = true },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Default.BluetoothSearching, contentDescription = null, tint = NeonBlue)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(strings.addWithoutCameraBtn, color = NeonBlue, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            } else if (activeThreadContacts.isEmpty()) {
                item {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 20.dp)
                            .clip(RoundedCornerShape(18.dp))
                            .background(SlateCard)
                            .border(1.dp, SlateBorder, RoundedCornerShape(18.dp))
                            .padding(20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(
                            text = strings.noActiveThreadsHint,
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextSecondary,
                            textAlign = TextAlign.Center
                        )
                        Button(
                            onClick = { showContactsDialog = true },
                            colors = ButtonDefaults.buttonColors(containerColor = NeonBlue, contentColor = ObsidianBg),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Icon(Icons.Default.People, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(strings.contactsBtn(state.contacts.size), fontWeight = FontWeight.Bold)
                        }
                    }
                }
            } else {
                items(activeThreadContacts, key = { it.id }) { contact ->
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

    if (showContactsDialog) {
        ContactsDirectoryDialog(
            contacts = state.contacts,
            strings = strings,
            onOpenChat = { contact ->
                showContactsDialog = false
                viewModel.openContact(contact.id)
            },
            onRename = { contact, newName -> viewModel.renameContact(contact.id, newName) },
            onDelete = { contact -> viewModel.deleteContact(contact.id) },
            onOpenQr = {
                showContactsDialog = false
                showQrScanner = true
            },
            onOpenCameraFree = {
                showContactsDialog = false
                showCameraFreeDiscovery = true
            },
            onDismiss = { showContactsDialog = false }
        )
    }

    if (showCameraFreeDiscovery) {
        CameraFreeDiscoveryDialog(
            state = state,
            strings = strings,
            viewModel = viewModel,
            onDismiss = { showCameraFreeDiscovery = false }
        )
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
                    OutlinedButton(
                        onClick = {
                            showAddDialog = false
                            showCameraFreeDiscovery = true
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Default.BluetoothSearching, contentDescription = null, tint = NeonBlue)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(strings.addWithoutCameraBtn, color = NeonBlue, fontWeight = FontWeight.Bold)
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
private fun ContactsDirectoryDialog(
    contacts: List<Contact>,
    strings: AppStrings,
    onOpenChat: (Contact) -> Unit,
    onRename: (Contact, String) -> Unit,
    onDelete: (Contact) -> Unit,
    onOpenQr: () -> Unit,
    onOpenCameraFree: () -> Unit,
    onDismiss: () -> Unit
) {
    var renamingContact by remember { mutableStateOf<Contact?>(null) }
    var renameDraft by remember { mutableStateOf("") }
    var deletingContact by remember { mutableStateOf<Contact?>(null) }

    Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(22.dp))
                .background(SlateCard)
                .border(1.dp, NeonBlue.copy(alpha = 0.5f), RoundedCornerShape(22.dp))
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = "${strings.contactsDirectoryTitle} (${contacts.size})",
                style = MaterialTheme.typography.titleLarge,
                color = TextPrimary
            )

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = onOpenQr, modifier = Modifier.weight(1f), shape = RoundedCornerShape(10.dp)) {
                    Icon(Icons.Default.QrCodeScanner, contentDescription = null, tint = NeonBlue, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("QR", color = NeonBlue, fontWeight = FontWeight.Bold)
                }
                OutlinedButton(onClick = onOpenCameraFree, modifier = Modifier.weight(1f), shape = RoundedCornerShape(10.dp)) {
                    Icon(Icons.Default.BluetoothSearching, contentDescription = null, tint = NeonBlue, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("BT", color = NeonBlue, fontWeight = FontWeight.Bold)
                }
            }

            if (contacts.isEmpty()) {
                Text(
                    text = strings.noContactsSubtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary,
                    modifier = Modifier.padding(vertical = 12.dp)
                )
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(320.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(contacts, key = { it.id }) { contact ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(SlateElevated)
                                .border(1.dp, SlateBorder, RoundedCornerShape(14.dp))
                                .clickable { onOpenChat(contact) }
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = contact.displayName,
                                    style = MaterialTheme.typography.titleMedium,
                                    color = TextPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "tit1_${contact.ed25519PublicHex.take(6)}...${contact.x25519PublicHex.takeLast(4)}",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontFamily = FontFamily.Monospace,
                                    color = TextSecondary
                                )
                            }
                            IconButton(
                                onClick = {
                                    renamingContact = contact
                                    renameDraft = contact.displayName
                                },
                                modifier = Modifier.size(36.dp)
                            ) {
                                Icon(Icons.Default.Edit, contentDescription = strings.renameContactTitle, tint = NeonBlue, modifier = Modifier.size(18.dp))
                            }
                            IconButton(
                                onClick = { deletingContact = contact },
                                modifier = Modifier.size(36.dp)
                            ) {
                                Icon(Icons.Default.DeleteOutline, contentDescription = strings.delete, tint = DangerRed, modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }
            }

            Button(
                onClick = onDismiss,
                colors = ButtonDefaults.buttonColors(containerColor = NeonBlue, contentColor = ObsidianBg),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(strings.close, fontWeight = FontWeight.Bold)
            }
        }
    }

    val targetRename = renamingContact
    if (targetRename != null) {
        AlertDialog(
            onDismissRequest = { renamingContact = null },
            containerColor = SlateCard,
            title = { Text(strings.renameContactTitle, color = TextPrimary, fontWeight = FontWeight.Bold) },
            text = {
                OutlinedTextField(
                    value = renameDraft,
                    onValueChange = { renameDraft = it },
                    singleLine = true,
                    colors = titlaniTextFieldColors(),
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        onRename(targetRename, renameDraft)
                        renamingContact = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = NeonBlue, contentColor = ObsidianBg)
                ) {
                    Text(strings.save, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                OutlinedButton(onClick = { renamingContact = null }) {
                    Text(strings.cancel, color = TextSecondary)
                }
            }
        )
    }

    val targetDelete = deletingContact
    if (targetDelete != null) {
        AlertDialog(
            onDismissRequest = { deletingContact = null },
            containerColor = SlateCard,
            title = { Text(strings.deleteContactTitle, color = DangerRed, fontWeight = FontWeight.Bold) },
            text = { Text(strings.deleteContactBody(targetDelete.displayName), color = TextSecondary) },
            confirmButton = {
                Button(
                    onClick = {
                        onDelete(targetDelete)
                        deletingContact = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = DangerRed, contentColor = Color.White)
                ) {
                    Text(strings.delete, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                OutlinedButton(onClick = { deletingContact = null }) {
                    Text(strings.cancel, color = TextSecondary)
                }
            }
        )
    }
}

@Composable
fun CameraFreeDiscoveryDialog(
    state: TitlaniUiState,
    strings: AppStrings,
    viewModel: MainViewModel,
    onDismiss: () -> Unit
) {
    var discovering by remember { mutableStateOf(true) }

    DisposableEffect(Unit) {
        viewModel.setDiscoveringNearby(true)
        onDispose {
            viewModel.setDiscoveringNearby(false)
        }
    }

    val isDiscoverable = state.discoverableRemainingSec > 0

    Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(22.dp))
                .background(SlateCard)
                .border(1.2.dp, NeonBlue.copy(alpha = 0.6f), RoundedCornerShape(22.dp))
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(strings.discoverDialogTitle, style = MaterialTheme.typography.titleLarge, color = TextPrimary)

            // Toggle Ser descubierto (apagado por defecto, 2 minutos automatico)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(SlateElevated)
                    .border(1.dp, SlateBorder, RoundedCornerShape(14.dp))
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(strings.beDiscoverableTitle, style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                        Text(strings.beDiscoverableDesc, style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Switch(
                        checked = isDiscoverable,
                        onCheckedChange = { viewModel.setDiscoverable(it) },
                        colors = SwitchDefaults.colors(checkedThumbColor = ObsidianBg, checkedTrackColor = NeonBlue)
                    )
                }
                Text(
                    text = if (isDiscoverable) {
                        strings.discoverableCountdown(state.discoverableRemainingSec)
                    } else {
                        strings.discoverableHidden
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = if (isDiscoverable) EmeraldOk else TextSecondary,
                    fontWeight = FontWeight.Bold
                )
            }

            // Toggle Descubrir cercanos
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(SlateElevated)
                    .border(1.dp, SlateBorder, RoundedCornerShape(14.dp))
                    .padding(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(strings.discoverNearbyTitle, style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                    Text(strings.discoverNearbyDesc, style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                }
                Spacer(modifier = Modifier.width(8.dp))
                Switch(
                    checked = discovering,
                    onCheckedChange = {
                        discovering = it
                        viewModel.setDiscoveringNearby(it)
                    },
                    colors = SwitchDefaults.colors(checkedThumbColor = ObsidianBg, checkedTrackColor = NeonBlue)
                )
            }

            if (discovering) {
                if (state.nearbyDiscoverableUsers.isEmpty()) {
                    Text(
                        text = strings.noDiscoverableFound,
                        style = MaterialTheme.typography.bodySmall,
                        color = NeonBlue,
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 8.dp)
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(170.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(state.nearbyDiscoverableUsers, key = { it.directKey }) { user ->
                            val alreadySaved = state.contacts.any { it.id == user.directKey }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(ObsidianBg)
                                    .border(1.dp, NeonBlue.copy(alpha = 0.45f), RoundedCornerShape(12.dp))
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(user.displayName, style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                                    Text(
                                        text = "Bluetooth LE",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = EmeraldOk
                                    )
                                }
                                Button(
                                    onClick = { viewModel.addDiscoveredUser(user) },
                                    enabled = !alreadySaved,
                                    colors = ButtonDefaults.buttonColors(containerColor = NeonBlue, contentColor = ObsidianBg),
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                                ) {
                                    Text(
                                        text = if (alreadySaved) strings.ok else strings.addBtn,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }
                    }
                }
            }

            Button(
                onClick = onDismiss,
                colors = ButtonDefaults.buttonColors(containerColor = SlateElevated, contentColor = TextPrimary),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(strings.close, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
fun DirectChatThreadScreen(
    contact: Contact,
    messages: List<ChatMessage>,
    strings: AppStrings,
    onBack: () -> Unit,
    onSend: (String, Boolean) -> Unit,
    onDeleteChat: () -> Unit
) {
    var draft by remember { mutableStateOf("") }
    var isImportant by remember { mutableStateOf(false) }
    var showDeleteConfirm by remember { mutableStateOf(false) }
    val listState = rememberLazyListState()

    LaunchedEffect(messages.size) {
        if (messages.isNotEmpty()) {
            listState.animateScrollToItem(messages.size - 1)
        }
    }

    Column(modifier = Modifier.fillMaxSize().background(ObsidianBg)) {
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
            IconButton(onClick = { showDeleteConfirm = true }) {
                Icon(
                    Icons.Default.DeleteOutline,
                    contentDescription = strings.deleteChatBtn,
                    tint = DangerRed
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
                    isMentioningMe = false,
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

    if (showDeleteConfirm) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            containerColor = SlateCard,
            title = { Text(strings.deleteChatConfirmTitle, color = DangerRed, fontWeight = FontWeight.Bold) },
            text = { Text(strings.deleteChatConfirmBody, color = TextSecondary) },
            confirmButton = {
                Button(
                    onClick = {
                        showDeleteConfirm = false
                        onDeleteChat()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = DangerRed, contentColor = Color.White)
                ) {
                    Text(strings.deleteChatBtn, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                OutlinedButton(onClick = { showDeleteConfirm = false }) {
                    Text(strings.cancel, color = TextSecondary)
                }
            }
        )
    }
}

private val GroupSenderPalette = listOf(
    Color(0xFF38BDF8), // Cyan
    Color(0xFFC084FC), // Violet
    Color(0xFFF472B6), // Pink
    Color(0xFFFBBF24), // Gold
    Color(0xFF2DD4BF), // Teal
    Color(0xFFFB923C)  // Orange
)

private fun senderColorFor(pseudoId: String): Color {
    val idx = abs(pseudoId.hashCode()) % GroupSenderPalette.size
    return GroupSenderPalette[idx]
}

@Composable
fun MessageBubble(
    message: ChatMessage,
    strings: AppStrings,
    showSenderName: Boolean,
    isMentioningMe: Boolean = false,
    onSenderClick: (() -> Unit)?
) {
    val alignment = if (message.isOutgoing) Alignment.End else Alignment.Start
    val bubbleBg = if (message.isOutgoing) Color(0xFF0E3A54) else SlateCard
    val borderColor = when {
        message.isImportant -> AmberImportant
        isMentioningMe -> NeonBlue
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
                .border(if (isMentioningMe) 1.6.dp else 1.dp, borderColor, RoundedCornerShape(16.dp))
                .padding(horizontal = 13.dp, vertical = 9.dp)
        ) {
            if (isMentioningMe) {
                Text(
                    text = strings.mentionedYouBadge,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.ExtraBold,
                    color = NeonBlue
                )
                Spacer(modifier = Modifier.height(2.dp))
            }
            if (message.isImportant) {
                Text(
                    text = "! ${strings.importantBadge}",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.ExtraBold,
                    color = AmberImportant
                )
                Spacer(modifier = Modifier.height(2.dp))
            }
            if (showSenderName) {
                val shortTag = MeshEngine.shortGroupTag(message.senderPseudoId)
                val labelText = if (message.isOutgoing) {
                    "${strings.youPrefix} (${message.senderName}) · $shortTag"
                } else {
                    "${message.senderName} · $shortTag"
                }
                val labelColor = if (message.isOutgoing) EmeraldOk else senderColorFor(message.senderPseudoId)
                Text(
                    text = labelText,
                    style = MaterialTheme.typography.labelLarge,
                    color = labelColor,
                    modifier = if (onSenderClick != null && !message.isOutgoing) {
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
