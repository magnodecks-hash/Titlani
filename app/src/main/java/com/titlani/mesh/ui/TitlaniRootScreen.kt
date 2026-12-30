package com.titlani.mesh.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Badge
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.titlani.mesh.R
import com.titlani.mesh.crypto.CryptoEngine
import com.titlani.mesh.model.AppLanguage
import com.titlani.mesh.ui.theme.AmberImportant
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
fun TitlaniRootScreen(
    state: TitlaniUiState,
    viewModel: MainViewModel,
    hasMeshPermissions: Boolean = true,
    isBluetoothEnabled: Boolean = true,
    onRequestMeshPermissions: () -> Unit = {},
    onTurnOnBluetooth: () -> Unit = {},
    onOpenBatterySettings: () -> Unit = {}
) {
    val s = stringsFor(state.settings.language)
    var selectedTab by rememberSaveable { mutableIntStateOf(0) }
    var showMeshDialog by remember { mutableStateOf(false) }
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(state.toastMessage) {
        val msg = state.toastMessage
        if (msg != null) {
            snackbarHostState.showSnackbar(msg)
            viewModel.clearToast()
        }
    }

    val openContact = state.contacts.firstOrNull { it.id == state.openContactId }
    val openGroup = state.groups.firstOrNull { it.id == state.openGroupId }
    val isInConversation = openContact != null || openGroup != null

    // 1) Boton / gesto Atras dentro de un chat o grupo vuelve a la lista
    BackHandler(enabled = isInConversation) {
        if (openContact != null) {
            viewModel.openContact(null)
        } else if (openGroup != null) {
            viewModel.openGroup(null)
        }
    }

    // 2) Boton / gesto Atras desde Grupos, Mi ID o Ajustes lleva a Chats (Inicio); en Chats si sale de la app
    BackHandler(enabled = !isInConversation && selectedTab != 0) {
        selectedTab = 0
    }

    val totalChatsBadge = state.contacts.sumOf { it.unreadCount } + state.pendingRequests.size
    val totalGroupsBadge = state.groups.sumOf { it.unreadCount }

    Scaffold(
        containerColor = ObsidianBg,
        snackbarHost = {
            SnackbarHost(hostState = snackbarHostState) { data ->
                Snackbar(
                    modifier = Modifier
                        .padding(horizontal = 16.dp, vertical = 10.dp)
                        .border(1.3.dp, EmeraldOk, RoundedCornerShape(14.dp)),
                    shape = RoundedCornerShape(14.dp),
                    containerColor = SlateElevated,
                    contentColor = TextPrimary
                ) {
                    Text(
                        text = data.visuals.message,
                        color = EmeraldOk,
                        fontWeight = FontWeight.Bold,
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
            }
        },
        topBar = {
            if (!isInConversation) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(SlateCard)
                        .statusBarsPadding()
                ) {
                    TitlaniTopBar(
                        language = state.settings.language,
                        nearbyCount = state.nearbyPeers,
                        strings = s,
                        onToggleLanguage = { viewModel.toggleLanguage() },
                        onMeshStatusClick = { showMeshDialog = true }
                    )
                    if (!hasMeshPermissions) {
                        StatusActionBanner(
                            title = s.permMissingTitle,
                            body = s.permMissingBody,
                            actionLabel = s.grantMeshPermissionsBtn,
                            accentColor = AmberImportant,
                            onAction = onRequestMeshPermissions
                        )
                    } else if (!isBluetoothEnabled) {
                        StatusActionBanner(
                            title = s.btOffTitle,
                            body = s.btOffBody,
                            actionLabel = s.turnOnBtBtn,
                            accentColor = NeonBlue,
                            onAction = onTurnOnBluetooth
                        )
                    }
                }
            }
        },
        bottomBar = {
            if (!isInConversation) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(SlateCard)
                        .navigationBarsPadding()
                ) {
                    NavigationBar(
                        containerColor = SlateCard,
                        tonalElevation = 0.dp
                    ) {
                        NavigationBarItem(
                            selected = selectedTab == 0,
                            onClick = { selectedTab = 0 },
                            icon = {
                                BadgedBox(
                                    badge = {
                                        if (totalChatsBadge > 0) {
                                            Badge(containerColor = NeonBlue, contentColor = ObsidianBg) {
                                                Text(totalChatsBadge.toString(), fontWeight = FontWeight.Bold)
                                            }
                                        }
                                    }
                                ) {
                                    Icon(Icons.Outlined.ChatBubbleOutline, contentDescription = s.tabChats)
                                }
                            },
                            label = { Text(s.tabChats, maxLines = 1) },
                            colors = navItemColors()
                        )
                        NavigationBarItem(
                            selected = selectedTab == 1,
                            onClick = { selectedTab = 1 },
                            icon = {
                                BadgedBox(
                                    badge = {
                                        if (totalGroupsBadge > 0) {
                                            Badge(containerColor = NeonBlue, contentColor = ObsidianBg) {
                                                Text(totalGroupsBadge.toString(), fontWeight = FontWeight.Bold)
                                            }
                                        }
                                    }
                                ) {
                                    Icon(Icons.Outlined.Groups, contentDescription = s.tabGroups)
                                }
                            },
                            label = { Text(s.tabGroups, maxLines = 1) },
                            colors = navItemColors()
                        )
                        NavigationBarItem(
                            selected = selectedTab == 2,
                            onClick = { selectedTab = 2 },
                            icon = { Icon(Icons.Outlined.Badge, contentDescription = s.tabMyId) },
                            label = { Text(s.tabMyId, maxLines = 1) },
                            colors = navItemColors()
                        )
                        NavigationBarItem(
                            selected = selectedTab == 3,
                            onClick = { selectedTab = 3 },
                            icon = { Icon(Icons.Outlined.Settings, contentDescription = s.tabSettings) },
                            label = { Text(s.tabSettings, maxLines = 1) },
                            colors = navItemColors()
                        )
                    }
                }
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .background(ObsidianBg)
        ) {
            when {
                openContact != null -> {
                    DirectChatThreadScreen(
                        contact = openContact,
                        messages = state.messages.filter { !it.isGroup && it.conversationId == openContact.id },
                        strings = s,
                        onBack = { viewModel.openContact(null) },
                        onSend = { text, important -> viewModel.sendDirectMessage(openContact, text, important) },
                        onDeleteChat = { viewModel.clearDirectChat(openContact.id) }
                    )
                }
                openGroup != null -> {
                    val myGroupPseudo = remember(state.identity.ed25519PrivateHex, openGroup.id) {
                        CryptoEngine.deriveGroupPseudonym(state.identity, openGroup.id)
                    }
                    GroupChatThreadScreen(
                        group = openGroup,
                        myDisplayName = state.identity.displayName,
                        myGroupPseudo = myGroupPseudo,
                        contacts = state.contacts,
                        messages = state.messages.filter { it.isGroup && it.conversationId == openGroup.id },
                        strings = s,
                        onBack = { viewModel.openGroup(null) },
                        onSend = { text, important -> viewModel.sendGroupMessage(openGroup, text, important) },
                        onToggleMute = { viewModel.toggleGroupMuted(openGroup) },
                        onInviteContact = { contact -> viewModel.inviteContactToGroup(openGroup, contact) },
                        onLeaveGroup = { viewModel.leaveGroup(openGroup.id) },
                        onRequestDirectContact = { pseudoId, displayName ->
                            viewModel.sendGroupContactRequest(openGroup, pseudoId, displayName)
                        }
                    )
                }
                else -> {
                    Crossfade(
                        targetState = selectedTab,
                        animationSpec = tween(durationMillis = 180),
                        label = "tabCrossfade"
                    ) { tab ->
                        when (tab) {
                            0 -> ChatsScreen(state = state, strings = s, viewModel = viewModel)
                            1 -> GroupsScreen(state = state, strings = s, viewModel = viewModel)
                            2 -> MyIdScreen(state = state, strings = s, viewModel = viewModel)
                            3 -> SettingsScreen(
                                state = state,
                                strings = s,
                                viewModel = viewModel,
                                onOpenBatterySettings = onOpenBatterySettings
                            )
                        }
                    }
                }
            }
        }
    }

    if (showMeshDialog) {
        AlertDialog(
            onDismissRequest = { showMeshDialog = false },
            containerColor = SlateCard,
            title = {
                Text(s.meshModalTitle, color = TextPrimary, fontWeight = FontWeight.Bold)
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(s.meshModalBody, color = TextSecondary, style = MaterialTheme.typography.bodyMedium)
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = if (hasMeshPermissions && isBluetoothEnabled) s.meshReadyLabel else if (!hasMeshPermissions) s.permMissingTitle else s.btOffTitle,
                        color = if (hasMeshPermissions && isBluetoothEnabled) EmeraldOk else AmberImportant,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = s.bleStatusLine(state.bleActive && isBluetoothEnabled, state.blePeersCount),
                        color = NeonBlue,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = s.classicBridgeStatusLine(
                            state.settings.classicBridgeEnabled && state.classicBridgeActive && isBluetoothEnabled,
                            state.classicPeersCount
                        ),
                        color = NeonBlue
                    )
                    Text(
                        text = s.wifiStatusLine(state.settings.wifiDirectEnabled, state.wifiPeersCount),
                        color = TextPrimary
                    )
                    Text(
                        text = s.meshPendingCount(state.pendingOutgoingCount),
                        color = TextSecondary
                    )
                    if (!hasMeshPermissions) {
                        Button(
                            onClick = {
                                showMeshDialog = false
                                onRequestMeshPermissions()
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = AmberImportant, contentColor = ObsidianBg),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(s.grantMeshPermissionsBtn, fontWeight = FontWeight.Bold)
                        }
                    } else if (!isBluetoothEnabled) {
                        Button(
                            onClick = {
                                showMeshDialog = false
                                onTurnOnBluetooth()
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = NeonBlue, contentColor = ObsidianBg),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(s.turnOnBtBtn, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = { showMeshDialog = false },
                    colors = ButtonDefaults.buttonColors(containerColor = NeonBlue, contentColor = ObsidianBg)
                ) {
                    Text(s.close, fontWeight = FontWeight.Bold)
                }
            }
        )
    }
}

@Composable
private fun StatusActionBanner(
    title: String,
    body: String,
    actionLabel: String,
    accentColor: androidx.compose.ui.graphics.Color,
    onAction: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(ObsidianBg)
            .padding(horizontal = 14.dp, vertical = 10.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(accentColor.copy(alpha = 0.14f))
            .border(1.dp, accentColor.copy(alpha = 0.6f), RoundedCornerShape(14.dp))
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                color = accentColor
            )
            Text(
                text = body,
                style = MaterialTheme.typography.labelSmall,
                color = TextPrimary
            )
        }
        Button(
            onClick = onAction,
            colors = ButtonDefaults.buttonColors(containerColor = accentColor, contentColor = ObsidianBg),
            shape = RoundedCornerShape(10.dp)
        ) {
            Text(actionLabel, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.ExtraBold)
        }
    }
}

@Composable
private fun TitlaniTopBar(
    language: AppLanguage,
    nearbyCount: Int,
    strings: AppStrings,
    onToggleLanguage: () -> Unit,
    onMeshStatusClick: () -> Unit
) {
    // Pulso sutil en el punto verde cuando hay celulares cercanos
    val dotAlpha = if (nearbyCount > 0) {
        val pulse = rememberInfiniteTransition(label = "nearbyDotPulse")
        pulse.animateFloat(
            initialValue = 0.45f,
            targetValue = 1.0f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1200),
                repeatMode = RepeatMode.Reverse
            ),
            label = "dotAlpha"
        ).value
    } else {
        1.0f
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(SlateCard)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Image(
                painter = painterResource(id = R.drawable.titlani_logo),
                contentDescription = strings.appName,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .border(1.2.dp, NeonBlue.copy(alpha = 0.65f), RoundedCornerShape(10.dp))
            )
            Spacer(modifier = Modifier.width(10.dp))
            Text(
                text = strings.appName,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.ExtraBold,
                color = TextPrimary
            )
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .background(SlateElevated)
                    .border(1.dp, SlateBorder, RoundedCornerShape(999.dp))
                    .clickable(onClick = onToggleLanguage)
                    .padding(horizontal = 11.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "ES",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = if (language == AppLanguage.ES) FontWeight.ExtraBold else FontWeight.Medium,
                    color = if (language == AppLanguage.ES) NeonBlue else TextSecondary
                )
                Text(
                    text = " | ",
                    style = MaterialTheme.typography.labelSmall,
                    color = SlateBorder
                )
                Text(
                    text = "EN",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = if (language == AppLanguage.EN) FontWeight.ExtraBold else FontWeight.Medium,
                    color = if (language == AppLanguage.EN) NeonBlue else TextSecondary
                )
            }

            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .background(NeonGlowBg)
                    .border(1.dp, NeonBlue.copy(alpha = 0.55f), RoundedCornerShape(999.dp))
                    .clickable(onClick = onMeshStatusClick)
                    .padding(horizontal = 11.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .alpha(dotAlpha)
                        .clip(CircleShape)
                        .background(if (nearbyCount > 0) EmeraldOk else NeonBlue)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = strings.nearbyLabel(nearbyCount),
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = NeonBlue
                )
            }
        }
    }
}

@Composable
private fun navItemColors() = NavigationBarItemDefaults.colors(
    selectedIconColor = NeonBlue,
    selectedTextColor = NeonBlue,
    unselectedIconColor = TextSecondary,
    unselectedTextColor = TextSecondary,
    indicatorColor = NeonGlowBg
)
