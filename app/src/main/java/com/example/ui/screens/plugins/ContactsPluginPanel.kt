package com.example.ui.screens.plugins

import android.Manifest
import android.app.Activity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Message
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.Contacts
import androidx.compose.material.icons.rounded.Email
import androidx.compose.material.icons.rounded.PersonAdd
import androidx.compose.material.icons.rounded.PersonSearch
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.plugins.ContactsPluginManager
import com.example.data.plugins.DeviceContact
import com.example.ui.theme.ChampagneGold
import com.example.ui.theme.CobaltElectric
import com.example.ui.theme.EmeraldVerified
import com.example.ui.theme.ObsidianVoid
import kotlinx.coroutines.launch

@Composable
fun ContactsPluginPanel(
    onSearchGoogle: (String) -> Unit,
    onStatusMessage: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var hasPermission by remember(context) {
        mutableStateOf(ContactsPluginManager.hasReadContactsPermission(context))
    }
    var pickedContacts by remember { mutableStateOf<List<DeviceContact>>(emptyList()) }
    var directoryContacts by remember { mutableStateOf<List<DeviceContact>>(emptyList()) }
    var searchQuery by remember { mutableStateOf("") }
    var isLoadingDirectory by remember { mutableStateOf(false) }

    // Zero-permission Android Phone Contact Picker
    val pickContactLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val uri = result.data?.data ?: return@rememberLauncherForActivityResult
            scope.launch {
                val resolved = ContactsPluginManager.resolvePickedPhoneUri(context, uri)
                if (resolved != null) {
                    pickedContacts = listOf(resolved) + pickedContacts.filterNot { it.id == resolved.id }
                    onStatusMessage("Selected contact: ${resolved.displayName}")
                } else {
                    onStatusMessage("Could not read selected contact details.")
                }
            }
        }
    }

    // Optional runtime READ_CONTACTS permission for browsing full directory
    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasPermission = granted
        if (granted) {
            onStatusMessage("Contacts access granted — loading directory.")
        } else {
            onStatusMessage("Contacts permission declined. You can still use Pick a Contact anytime.")
        }
    }

    LaunchedEffect(hasPermission, searchQuery) {
        if (hasPermission) {
            isLoadingDirectory = true
            directoryContacts = ContactsPluginManager.queryDeviceContacts(context, searchQuery)
            isLoadingDirectory = false
        }
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // 1. Zero-Permission Quick Actions Card
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surfaceVariant,
            border = BorderStroke(1.dp, CobaltElectric.copy(alpha = 0.45f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(38.dp)
                            .clip(CircleShape)
                            .background(CobaltElectric.copy(alpha = 0.18f))
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Contacts,
                            contentDescription = "Contacts Plugin",
                            tint = CobaltElectric,
                            modifier = Modifier.size(21.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                    Column {
                        Text("Contacts Plugin", style = MaterialTheme.typography.titleLarge)
                        Text(
                            text = "Pick, Call, SMS, Email & Search on Google",
                            style = MaterialTheme.typography.labelSmall,
                            color = CobaltElectric
                        )
                    }
                }

                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Button(
                        onClick = {
                            try {
                                pickContactLauncher.launch(ContactsPluginManager.createPickPhoneContactIntent())
                            } catch (_: Exception) {
                                onStatusMessage("No Contacts picker found on this device.")
                            }
                        },
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = ChampagneGold,
                            contentColor = ObsidianVoid
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("contacts_pick_button")
                    ) {
                        Icon(Icons.Rounded.PersonSearch, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Pick Contact", maxLines = 1)
                    }

                    OutlinedButton(
                        onClick = {
                            onStatusMessage(ContactsPluginManager.openAddNewContact(context))
                        },
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("contacts_add_new_button")
                    ) {
                        Icon(Icons.Rounded.PersonAdd, contentDescription = null, tint = CobaltElectric, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("New Contact", maxLines = 1)
                    }
                }
            }
        }

        // 2. Recently Picked Contacts (Zero-Permission)
        if (pickedContacts.isNotEmpty()) {
            Text(
                text = "Selected Contacts (${pickedContacts.size})",
                style = MaterialTheme.typography.titleMedium
            )
            pickedContacts.forEach { contact ->
                ContactActionCard(
                    contact = contact,
                    onCall = { onStatusMessage(ContactsPluginManager.dialContact(context, contact.phoneNumber)) },
                    onSms = { onStatusMessage(ContactsPluginManager.smsContact(context, contact.phoneNumber)) },
                    onEmail = { onStatusMessage(ContactsPluginManager.emailContact(context, contact.email)) },
                    onSearchGoogle = {
                        onSearchGoogle(contact.displayName)
                    }
                )
            }
        }

        // 3. Optional Full Device Contacts Search
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surfaceVariant,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text("Device Contact Directory", style = MaterialTheme.typography.titleMedium)

                if (!hasPermission) {
                    Text(
                        text = "Grant optional Contacts access to search your address book directly inside PiersonGPT, or use \"Pick Contact\" above with zero permissions.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Button(
                        onClick = { permissionLauncher.launch(Manifest.permission.READ_CONTACTS) },
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = CobaltElectric,
                            contentColor = ObsidianVoid
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("contacts_grant_permission_button")
                    ) {
                        Icon(Icons.Rounded.Contacts, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Allow Directory Search")
                    }
                } else {
                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        placeholder = { Text("Search contacts by name or phone…") },
                        leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = CobaltElectric),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("contacts_search_input")
                    )

                    if (isLoadingDirectory) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.padding(vertical = 8.dp)
                        ) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = ChampagneGold)
                            Text("Loading contacts…", style = MaterialTheme.typography.bodySmall)
                        }
                    } else if (directoryContacts.isEmpty()) {
                        Text(
                            text = if (searchQuery.isBlank()) {
                                "No contacts with phone numbers found on this device. Tap \"New Contact\" above to add one."
                            } else {
                                "No contacts matched \"$searchQuery\"."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        directoryContacts.take(25).forEach { contact ->
                            ContactActionCard(
                                contact = contact,
                                onCall = { onStatusMessage(ContactsPluginManager.dialContact(context, contact.phoneNumber)) },
                                onSms = { onStatusMessage(ContactsPluginManager.smsContact(context, contact.phoneNumber)) },
                                onEmail = { onStatusMessage(ContactsPluginManager.emailContact(context, contact.email)) },
                                onSearchGoogle = {
                                    onSearchGoogle(contact.displayName)
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ContactActionCard(
    contact: DeviceContact,
    onCall: () -> Unit,
    onSms: () -> Unit,
    onEmail: () -> Unit,
    onSearchGoogle: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(ChampagneGold.copy(alpha = 0.2f))
                ) {
                    Text(
                        text = contact.displayName.firstOrNull()?.uppercase() ?: "?",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = ChampagneGold
                    )
                }
                Spacer(modifier = Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = contact.displayName,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    val detail = listOfNotNull(
                        contact.phoneNumber.takeIf { it.isNotBlank() },
                        contact.email.takeIf { it.isNotBlank() }
                    ).joinToString(" · ")
                    if (detail.isNotBlank()) {
                        Text(
                            text = detail,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                if (contact.phoneNumber.isNotBlank()) {
                    IconButton(onClick = onCall, modifier = Modifier.size(44.dp)) {
                        Icon(Icons.Rounded.Call, contentDescription = "Call ${contact.displayName}", tint = EmeraldVerified)
                    }
                    IconButton(onClick = onSms, modifier = Modifier.size(44.dp)) {
                        Icon(Icons.AutoMirrored.Rounded.Message, contentDescription = "SMS ${contact.displayName}", tint = CobaltElectric)
                    }
                }
                if (contact.email.isNotBlank()) {
                    IconButton(onClick = onEmail, modifier = Modifier.size(44.dp)) {
                        Icon(Icons.Rounded.Email, contentDescription = "Email ${contact.displayName}", tint = ChampagneGold)
                    }
                }
                Spacer(modifier = Modifier.weight(1f))
                OutlinedButton(
                    onClick = onSearchGoogle,
                    shape = CircleShape,
                    border = BorderStroke(1.dp, CobaltElectric.copy(alpha = 0.6f))
                ) {
                    Icon(Icons.Rounded.Search, contentDescription = null, tint = CobaltElectric, modifier = Modifier.size(15.dp))
                    Spacer(modifier = Modifier.width(5.dp))
                    Text("Search Google", style = MaterialTheme.typography.labelSmall, color = CobaltElectric)
                }
            }
        }
    }
}
