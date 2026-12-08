package com.example.myapplication.screens

import android.widget.Toast
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import com.example.myapplication.api_service.PersonDto
import com.example.myapplication.api_service.PersonRequest
import com.example.myapplication.api_service.RetrofitClient
import com.example.myapplication.ui.LoadContent
import com.example.myapplication.ui.Validators
import com.example.myapplication.ui.friendlyError
import com.example.myapplication.ui.rememberLoader
import kotlinx.coroutines.launch
import com.example.myapplication.ui.components.*
import com.example.myapplication.ui.theme.*

private val relationshipOptions = listOf("Child", "Mother", "Father", "Grandparent", "Sibling", "Student", "Others")

/**
 * Add (or edit, when [personId] is set) a person to monitor. Used in three places:
 * - right after sign-up ([onSkip] set, no back arrow),
 * - from the + button ([onBack] set),
 * - from a person's profile with a [personId] (also offers delete).
 */
@Composable
fun AddPerson(
    onSaved: (PersonDto) -> Unit,
    personId: Int? = null,
    onBack: (() -> Unit)? = null,
    onSkip: (() -> Unit)? = null,
    onDeleted: () -> Unit = {}
) {
    val isEditing = personId != null
    val title = if (isEditing) "Edit person" else "Add a Person"
    val actions: @Composable RowScope.() -> Unit = {
        if (onSkip != null) {
            TextButton(onClick = onSkip) {
                Text("Skip for now", style = MaterialTheme.typography.labelMedium, color = InkMuted)
            }
        }
    }

    if (personId == null) {
        AppScaffold(title = title, onBack = onBack, actions = actions) { padding ->
            PersonForm(null, padding, onSaved, onDeleted)
        }
    } else {
        val loader = rememberLoader(personId) { RetrofitClient.api.getPerson(personId) }
        AppScaffold(title = title, onBack = onBack, actions = actions) { padding ->
            LoadContent(loader, Modifier.padding(padding)) { person ->
                PersonForm(person, padding, onSaved, onDeleted)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PersonForm(
    existing: PersonDto?,
    padding: PaddingValues,
    onSaved: (PersonDto) -> Unit,
    onDeleted: () -> Unit
) {
    val context = LocalContext.current
    val focusManager = LocalFocusManager.current
    val scope = rememberCoroutineScope()
    val isEditing = existing != null

    val initialRelationship = existing?.relationship
    val knownRelationship = initialRelationship?.takeIf { it in relationshipOptions }

    var name by rememberSaveable { mutableStateOf(existing?.fullName.orEmpty()) }
    var address by rememberSaveable { mutableStateOf(existing?.address.orEmpty()) }
    var relationship by rememberSaveable {
        mutableStateOf(knownRelationship ?: if (initialRelationship.isNullOrBlank()) "Child" else "Others")
    }
    var otherRelationship by rememberSaveable {
        mutableStateOf(if (knownRelationship == null) initialRelationship.orEmpty() else "")
    }
    var expanded by remember { mutableStateOf(false) }
    var submitted by rememberSaveable { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var confirmDelete by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }

    val isOthers = relationship == "Others"
    fun nameError() = Validators.name(name)
    fun addressError() = Validators.required(address, "Address")
    fun otherError() = if (isOthers) Validators.required(otherRelationship, "Relationship") else null

    fun submit() {
        submitted = true
        focusManager.clearFocus()
        if (listOf(nameError(), addressError(), otherError()).any { it != null } || saving) return
        val body = PersonRequest(
            fullName = name.trim(),
            relationship = if (isOthers) otherRelationship.trim() else relationship,
            address = address.trim()
        )
        saving = true
        error = null
        scope.launch {
            try {
                val saved = if (existing == null) RetrofitClient.api.createPerson(body)
                else RetrofitClient.api.updatePerson(existing.id, body)
                if (isEditing) Toast.makeText(context, "Changes saved", Toast.LENGTH_SHORT).show()
                onSaved(saved)
            } catch (e: Exception) {
                error = friendlyError(e)
            } finally {
                saving = false
            }
        }
    }

    Column(
        Modifier
            .fillMaxSize()
            .padding(padding)
            .consumeWindowInsets(padding)
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = Dimens.ScreenPadding)
    ) {
        Text(
            if (isEditing) "Keep their details up to date so alerts reach the right people."
            else "Create a profile for a person to connect them with GABAI.",
            style = MaterialTheme.typography.bodyMedium,
            color = InkMuted
        )

        Spacer(Modifier.height(Dimens.SectionGap))
        PersonAvatar(
            name = name.ifBlank { "?" },
            size = 112.dp,
            modifier = Modifier.align(Alignment.CenterHorizontally)
        )
        Spacer(Modifier.height(Dimens.SectionGap))

        FormField(
            label = "Full name",
            value = name,
            onValueChange = { name = it },
            placeholder = "Melissa Peters",
            error = nameError().takeIf { submitted },
            capitalization = KeyboardCapitalization.Words
        )
        Spacer(Modifier.height(Dimens.FieldGap))
        FormField(
            label = "Address",
            value = address,
            onValueChange = { address = it },
            placeholder = "Street, barangay, city",
            error = addressError().takeIf { submitted },
            capitalization = KeyboardCapitalization.Words,
            imeAction = ImeAction.Done
        )
        Spacer(Modifier.height(Dimens.FieldGap))

        FieldLabel("Relationship to Person")
        ExposedDropdownMenuBox(expanded = expanded, onExpandedChange = { expanded = it }) {
            OutlinedTextField(
                value = relationship,
                onValueChange = {},
                readOnly = true,
                trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
                shape = MaterialTheme.shapes.small,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = Brand,
                    unfocusedBorderColor = Line,
                    focusedContainerColor = Surface,
                    unfocusedContainerColor = Surface
                ),
                textStyle = MaterialTheme.typography.bodyLarge,
                modifier = Modifier
                    .fillMaxWidth()
                    .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable, enabled = true)
            )
            ExposedDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                relationshipOptions.forEach { option ->
                    DropdownMenuItem(
                        text = { Text(option, style = MaterialTheme.typography.bodyLarge) },
                        onClick = {
                            relationship = option
                            expanded = false
                        }
                    )
                }
            }
        }

        if (isOthers) {
            Spacer(Modifier.height(Dimens.FieldGap))
            FormField(
                label = "Specify relationship",
                value = otherRelationship,
                onValueChange = { otherRelationship = it },
                placeholder = "e.g. Neighbour",
                error = otherError().takeIf { submitted },
                capitalization = KeyboardCapitalization.Sentences,
                imeAction = ImeAction.Done
            )
        }

        if (error != null) {
            Spacer(Modifier.height(Dimens.FieldGap))
            Text(error!!, style = MaterialTheme.typography.bodyMedium, color = Danger)
        }

        Spacer(Modifier.height(Dimens.SectionGap))
        PrimaryButton(
            if (isEditing) "Save changes" else "Next: pair smart glasses",
            onClick = ::submit,
            loading = saving
        )
        if (isEditing) {
            Spacer(Modifier.height(Dimens.ItemGap))
            SecondaryButton(
                "Remove person",
                onClick = { confirmDelete = true },
                icon = Icons.Default.Delete,
                contentColor = Danger
            )
        }
        Spacer(Modifier.height(Dimens.SectionGap))
    }

    if (confirmDelete && existing != null) {
        AppDialog(
            title = "Remove ${existing.fullName}?",
            description = "Their trips, alerts and messages will be deleted and the glasses will be unpaired. This can't be undone.",
            icon = Icons.Default.Delete,
            confirmText = "Remove",
            destructive = true,
            confirmLoading = deleting,
            onDismiss = { if (!deleting) confirmDelete = false },
            onConfirm = {
                deleting = true
                scope.launch {
                    try {
                        val res = RetrofitClient.api.deletePerson(existing.id)
                        if (!res.isSuccessful) throw retrofit2.HttpException(res)
                        Toast.makeText(context, "${existing.fullName} removed", Toast.LENGTH_SHORT).show()
                        confirmDelete = false
                        onDeleted()
                    } catch (e: Exception) {
                        error = friendlyError(e)
                        confirmDelete = false
                    } finally {
                        deleting = false
                    }
                }
            }
        )
    }
}
