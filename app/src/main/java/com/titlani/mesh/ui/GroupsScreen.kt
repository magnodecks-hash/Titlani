package com.titlani.mesh.ui

import androidx.compose.foundation.Image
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ExitToApp
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.NotificationsOff
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.titlani.mesh.mesh.MeshEngine
import com.titlani.mesh.model.ChatMessage
import com.titlani.mesh.model.Contact
import com.titlani.mesh.model.GroupInfo
import com.titlani.mesh.qr.QrGenerator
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

@Composable
fun GroupsScreen(
    state: TitlaniUiState,
    strings: AppStrings,
    viewModel: MainViewModel
) {
    var showCreateDialog by remember { mutableStateOf(false) }
    var showJoinDialog by remember { mutableStateOf(false) }
    var showQrScanner by remember { mutableStateOf(false) }
    var newGroupName by remember { mutableStateOf("") }
    var joinCodeInput by remember { mutableStateOf("") }
    var joinError by remember { mutableStateOf<String?>(null) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp)
    ) {
        Spacer(modifier = Modifier.height(14.dp))
        Text(
            text = strings.communityGroupsTitle,
            style = MaterialTheme.typography.headlineSmall,
            color = TextPrimary
        )
        Spacer(modifier = Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Button(
                onClick = {
                    newGroupName = ""
                    showCreateDialog = true
                },
                colors = ButtonDefaults.buttonColors(containerColor = NeonBlue, contentColor = ObsidianBg),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.weight(1f)
            ) {
                Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text(strings.createGroup, fontWeight = FontWeight.Bold)
            }
            OutlinedButton(
                onClick = {
                    joinCodeInput = ""
                    joinError = null
                    showQrScanner = true
                },
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.weight(1f)
            ) {
                Icon(Icons.Default.QrCodeScanner, contentDescription = null, tint = NeonBlue, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text(strings.joinGroupQr, color = NeonBlue, fontWeight = FontWeight.Bold)
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            contentPadding = PaddingValues(bottom = 20.dp)
        ) {
            if (state.groups.isEmpty()) {
                item {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 32.dp)
                            .clip(RoundedCornerShape(20.dp))
                            .background(SlateCard)
                            .border(1.dp, SlateBorder, RoundedCornerShape(20.dp))
                            .padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Icon(Icons.Default.Groups, contentDescription = null, tint = NeonBlue, modifier = Modifier.size(46.dp))
                        Spacer(modifier = Modifier.height(12.dp))
                        Text(strings.noGroupsTitle, style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = strings.noGroupsSubtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            } else {
                items(state.groups, key = { it.id }) { group ->
                    val lastMsg = state.messages.lastOrNull { it.isGroup && it.conversationId == group.id }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(SlateCard)
                            .border(
                                1.dp,
                                if (group.hasUnreadMention) NeonBlue else SlateBorder,
                                RoundedCornerShape(16.dp)
                            )
                            .clickable { viewModel.openGroup(group.id) }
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
                            Icon(Icons.Default.Groups, contentDescription = null, tint = NeonBlue)
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = group.name,
                                    style = MaterialTheme.typography.titleMedium,
                                    color = TextPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f, fill = false)
                                )
                                if (group.hasUnreadMention) {
                                    Text(
                                        text = "@",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = ObsidianBg,
                                        modifier = Modifier
                                            .clip(CircleShape)
                                            .background(NeonBlue)
                                            .padding(horizontal = 6.dp, vertical = 1.dp)
                                    )
                                }
                                if (group.muted) {
                                    Text(
                                        text = strings.mutedBadge,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = AmberImportant
                                    )
                                }
                            }
                            Text(
                                text = if (lastMsg != null) {
                                    "${lastMsg.senderName} · ${MeshEngine.shortGroupTag(lastMsg.senderPseudoId)}: ${lastMsg.text}"
                                } else {
                                    strings.groupPrivacyNotice
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = TextSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        if (group.unreadCount > 0) {
                            Box(
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(if (group.muted) SlateBorder else NeonBlue)
                                    .padding(horizontal = 8.dp, vertical = 3.dp)
                            ) {
                                Text(
                                    text = group.unreadCount.toString(),
                                    color = if (group.muted) TextPrimary else ObsidianBg,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.ExtraBold
                                )
                            }
                            Spacer(modifier = Modifier.width(4.dp))
                        }
                        IconButton(
                            onClick = { viewModel.toggleGroupMuted(group) },
                            modifier = Modifier.size(36.dp)
                        ) {
                            Icon(
                                imageVector = if (group.muted) Icons.Default.NotificationsOff else Icons.Default.NotificationsActive,
                                contentDescription = strings.mutedBadge,
                                tint = if (group.muted) AmberImportant else TextSecondary,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }
            }
        }
    }

    if (showCreateDialog) {
        AlertDialog(
            onDismissRequest = { showCreateDialog = false },
            containerColor = SlateCard,
            title = { Text(strings.createGroup, color = TextPrimary, fontWeight = FontWeight.Bold) },
            text = {
                OutlinedTextField(
                    value = newGroupName,
                    onValueChange = { newGroupName = it },
                    label = { Text(strings.groupNameLabel) },
                    singleLine = true,
                    colors = titlaniTextFieldColors(),
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (newGroupName.isNotBlank()) {
                            viewModel.createGroup(newGroupName)
                            showCreateDialog = false
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = NeonBlue, contentColor = ObsidianBg)
                ) {
                    Text(strings.save, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                OutlinedButton(onClick = { showCreateDialog = false }) {
                    Text(strings.cancel, color = TextSecondary)
                }
            }
        )
    }

    if (showJoinDialog) {
        AlertDialog(
            onDismissRequest = { showJoinDialog = false },
            containerColor = SlateCard,
            title = { Text(strings.joinGroupQr, color = TextPrimary, fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = joinCodeInput,
                        onValueChange = {
                            joinCodeInput = it
                            joinError = null
                        },
                        label = { Text(strings.groupInviteCodeLabel) },
                        maxLines = 3,
                        colors = titlaniTextFieldColors(),
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (joinError != null) {
                        Text(joinError!!, color = DangerRed, style = MaterialTheme.typography.bodySmall)
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val ok = viewModel.joinGroupFromCode(joinCodeInput)
                        if (ok) showJoinDialog = false else joinError = strings.invalidGroupCode
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = NeonBlue, contentColor = ObsidianBg)
                ) {
                    Text(strings.save, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                OutlinedButton(onClick = { showJoinDialog = false }) {
                    Text(strings.cancel, color = TextSecondary)
                }
            }
        )
    }

    if (showQrScanner) {
        Dialog(onDismissRequest = { showQrScanner = false }) {
            QrScannerDialogContent(
                title = strings.scanGroupQrTitle,
                hint = strings.scanGroupQrHint,
                permissionRationale = strings.cameraPermissionRationale,
                grantPermissionLabel = strings.grantCameraPermission,
                cancelLabel = strings.cancel,
                onQrScanned = { scanned ->
                    showQrScanner = false
                    if (!viewModel.joinGroupFromCode(scanned)) {
                        joinCodeInput = scanned.trim()
                        joinError = strings.invalidGroupCode
                        showJoinDialog = true
                    }
                },
                onDismiss = {
                    showQrScanner = false
                    showJoinDialog = true
                }
            )
        }
    }
}

@Composable
fun GroupChatThreadScreen(
    group: GroupInfo,
    myDisplayName: String,
    myGroupPseudo: String,
    contacts: List<Contact>,
    messages: List<ChatMessage>,
    strings: AppStrings,
    onBack: () -> Unit,
    onSend: (String, Boolean) -> Unit,
    onToggleMute: () -> Unit,
    onInviteContact: (Contact) -> Unit,
    onLeaveGroup: () -> Unit,
    onRequestDirectContact: (pseudoId: String, displayName: String) -> Unit
) {
    var draft by remember { mutableStateOf("") }
    var isImportant by remember { mutableStateOf(false) }
    var showInviteQr by remember { mutableStateOf(false) }
    var showInviteContactsDialog by remember { mutableStateOf(false) }
    var showLeaveConfirm by remember { mutableStateOf(false) }
    var selectedMember by remember { mutableStateOf<Pair<String, String>?>(null) }
    var confirmRequestMember by remember { mutableStateOf<Pair<String, String>?>(null) }
    val listState = rememberLazyListState()
    val clipboard = LocalClipboardManager.current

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
                .padding(horizontal = 4.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = null, tint = NeonBlue)
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = group.name,
                    style = MaterialTheme.typography.titleMedium,
                    color = TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = strings.groupPrivacyNotice,
                    style = MaterialTheme.typography.labelSmall,
                    color = EmeraldOk,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            IconButton(onClick = { showInviteContactsDialog = true }) {
                Icon(Icons.Default.PersonAdd, contentDescription = strings.addContactsToGroupTitle, tint = NeonBlue)
            }
            IconButton(onClick = onToggleMute) {
                Icon(
                    imageVector = if (group.muted) Icons.Default.NotificationsOff else Icons.Default.NotificationsActive,
                    contentDescription = strings.mutedBadge,
                    tint = if (group.muted) AmberImportant else TextSecondary
                )
            }
            IconButton(onClick = { showInviteQr = true }) {
                Icon(Icons.Default.QrCode2, contentDescription = "QR", tint = NeonBlue)
            }
            IconButton(onClick = { showLeaveConfirm = true }) {
                Icon(Icons.AutoMirrored.Filled.ExitToApp, contentDescription = strings.leaveGroupBtn, tint = DangerRed)
            }
        }

        Text(
            text = strings.tapMemberToRequestHint,
            style = MaterialTheme.typography.labelSmall,
            color = TextSecondary,
            modifier = Modifier
                .fillMaxWidth()
                .background(ObsidianBg)
                .padding(horizontal = 14.dp, vertical = 6.dp)
        )

        LazyColumn(
            state = listState,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(horizontal = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = PaddingValues(vertical = 8.dp)
        ) {
            items(messages, key = { it.id }) { msg ->
                val mentionedMe = !msg.isOutgoing &&
                    MeshEngine.isMentioningUser(msg.text, myDisplayName, myGroupPseudo)
                MessageBubble(
                    message = msg,
                    strings = strings,
                    showSenderName = true,
                    isMentioningMe = mentionedMe,
                    onSenderClick = if (!msg.isOutgoing && msg.senderPseudoId.isNotEmpty()) {
                        { selectedMember = msg.senderPseudoId to msg.senderName }
                    } else null
                )
            }
        }

        MessageComposer(
            draft = draft,
            placeholder = strings.typeGroupMessage,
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

    // Dialogo: Agregar contactos directos al grupo (disponible para creador y miembros)
    if (showInviteContactsDialog) {
        Dialog(onDismissRequest = { showInviteContactsDialog = false }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(22.dp))
                    .background(SlateCard)
                    .border(1.dp, NeonBlue.copy(alpha = 0.55f), RoundedCornerShape(22.dp))
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(strings.addContactsToGroupTitle, style = MaterialTheme.typography.titleLarge, color = TextPrimary)
                Text(strings.addContactsToGroupHint, style = MaterialTheme.typography.bodySmall, color = TextSecondary)

                if (contacts.isEmpty()) {
                    Text(
                        text = strings.noDirectContactsForGroup,
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextSecondary,
                        modifier = Modifier.padding(vertical = 12.dp)
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(260.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(contacts, key = { it.id }) { contact ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(SlateElevated)
                                    .border(1.dp, SlateBorder, RoundedCornerShape(14.dp))
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = contact.displayName,
                                    style = MaterialTheme.typography.titleMedium,
                                    color = TextPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                Button(
                                    onClick = { onInviteContact(contact) },
                                    colors = ButtonDefaults.buttonColors(containerColor = NeonBlue, contentColor = ObsidianBg),
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                                ) {
                                    Text(strings.inviteBtn, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                }

                Button(
                    onClick = { showInviteContactsDialog = false },
                    colors = ButtonDefaults.buttonColors(containerColor = SlateElevated, contentColor = TextPrimary),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(strings.close, fontWeight = FontWeight.Bold)
                }
            }
        }
    }

    // Confirmar salida del grupo
    if (showLeaveConfirm) {
        AlertDialog(
            onDismissRequest = { showLeaveConfirm = false },
            containerColor = SlateCard,
            title = { Text(strings.leaveGroupConfirmTitle, color = DangerRed, fontWeight = FontWeight.Bold) },
            text = { Text(strings.leaveGroupConfirmBody(group.name), color = TextSecondary) },
            confirmButton = {
                Button(
                    onClick = {
                        showLeaveConfirm = false
                        onLeaveGroup()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = DangerRed, contentColor = Color.White)
                ) {
                    Text(strings.leaveGroupBtn, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                OutlinedButton(onClick = { showLeaveConfirm = false }) {
                    Text(strings.cancel, color = TextSecondary)
                }
            }
        )
    }

    if (showInviteQr) {
        val qrBitmap = remember(group.inviteCode) { QrGenerator.generateBitmap(group.inviteCode, 540) }
        AlertDialog(
            onDismissRequest = { showInviteQr = false },
            containerColor = SlateCard,
            title = { Text(strings.shareGroupQrTitle, color = TextPrimary, fontWeight = FontWeight.Bold) },
            text = {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = strings.shareGroupQrHint,
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary,
                        textAlign = TextAlign.Center
                    )
                    Spacer(modifier = Modifier.height(14.dp))
                    if (qrBitmap != null) {
                        Image(
                            bitmap = qrBitmap.asImageBitmap(),
                            contentDescription = "Group QR",
                            modifier = Modifier
                                .size(220.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .border(2.dp, NeonBlue, RoundedCornerShape(14.dp))
                        )
                    }
                    Spacer(modifier = Modifier.height(12.dp))
                    OutlinedButton(
                        onClick = { clipboard.setText(AnnotatedString(group.inviteCode)) },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(strings.copy, color = NeonBlue, fontWeight = FontWeight.Bold)
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = { showInviteQr = false },
                    colors = ButtonDefaults.buttonColors(containerColor = NeonBlue, contentColor = ObsidianBg)
                ) {
                    Text(strings.close, fontWeight = FontWeight.Bold)
                }
            }
        )
    }

    val chosen = selectedMember
    if (chosen != null) {
        val shortTag = MeshEngine.shortGroupTag(chosen.first)
        AlertDialog(
            onDismissRequest = { selectedMember = null },
            containerColor = SlateCard,
            title = {
                Text(strings.memberActionTitle("${chosen.second} · $shortTag"), color = TextPrimary, fontWeight = FontWeight.Bold)
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(
                        onClick = {
                            val mentionToken = "@${chosen.second} $shortTag "
                            draft = if (draft.isBlank()) mentionToken else "$draft $mentionToken"
                            selectedMember = null
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = NeonBlue, contentColor = ObsidianBg),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(strings.mentionAction, fontWeight = FontWeight.Bold)
                    }
                    OutlinedButton(
                        onClick = {
                            confirmRequestMember = chosen
                            selectedMember = null
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(strings.requestPrivateAction, color = NeonBlue, fontWeight = FontWeight.Bold)
                    }
                }
            },
            confirmButton = {
                OutlinedButton(onClick = { selectedMember = null }) {
                    Text(strings.cancel, color = TextSecondary)
                }
            }
        )
    }

    val pendingTarget = confirmRequestMember
    if (pendingTarget != null) {
        AlertDialog(
            onDismissRequest = { confirmRequestMember = null },
            containerColor = SlateCard,
            title = {
                Text(strings.requestDirectContactTitle(pendingTarget.second), color = TextPrimary, fontWeight = FontWeight.Bold)
            },
            text = {
                Text(strings.requestDirectContactBody(pendingTarget.second), color = TextSecondary)
            },
            confirmButton = {
                Button(
                    onClick = {
                        onRequestDirectContact(pendingTarget.first, pendingTarget.second)
                        confirmRequestMember = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = NeonBlue, contentColor = ObsidianBg)
                ) {
                    Text(strings.sendPrivateRequest, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                OutlinedButton(onClick = { confirmRequestMember = null }) {
                    Text(strings.cancel, color = TextSecondary)
                }
            }
        )
    }
}
