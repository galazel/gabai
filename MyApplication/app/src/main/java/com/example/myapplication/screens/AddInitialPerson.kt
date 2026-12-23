package com.example.myapplication.screens

import com.example.myapplication.ui.AppLanguage
import com.example.myapplication.ui.Language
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
import com.example.myapplication.models.GeoPoint
import com.example.myapplication.models.PersonDto
import com.example.myapplication.models.PersonRequest
import com.example.myapplication.api_service.RetrofitClient
import com.example.myapplication.ui.LoadContent
import com.example.myapplication.ui.Validators
import com.example.myapplication.ui.friendlyError
import com.example.myapplication.ui.rememberLoader
import com.example.myapplication.ui.reverseGeocode
import kotlinx.coroutines.launch
import com.example.myapplication.ui.components.*
import com.example.myapplication.ui.theme.*
import com.example.myapplication.ui.tr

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
    val title = if (isEditing) tr("Edit person") else tr("Add a Person")
    val actions: @Composable RowScope.() -> Unit = {
        if (onSkip != null) {
            TextButton(onClick = onSkip) {
                Text(tr("Skip for now"), style = MaterialTheme.typography.labelMedium, color = InkMuted)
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
    // Asked for only after picking a place: a saved address already has it.
    var unit by rememberSaveable { mutableStateOf("") }
    var pickedNow by rememberSaveable { mutableStateOf(false) }
    // Two plain numbers, so they survive rotation.
    var homeLatitude by rememberSaveable { mutableStateOf(existing?.homeLatitude) }
    var homeLongitude by rememberSaveable { mutableStateOf(existing?.homeLongitude) }
    val home = GeoPoint.of(homeLatitude, homeLongitude)
    var searchingHome by rememberSaveable { mutableStateOf(false) }
    var pinningHome by rememberSaveable { mutableStateOf(false) }
    var typedPlace by rememberSaveable { mutableStateOf("") }
    var movingPin by rememberSaveable { mutableStateOf(false) }
    var relationship by rememberSaveable {
        mutableStateOf(knownRelationship ?: if (initialRelationship.isNullOrBlank()) "Child" else "Others")
    }
    var otherRelationship by rememberSaveable {
        mutableStateOf(if (knownRelationship == null) initialRelationship.orEmpty() else "")
    }
    var glassesLanguage by rememberSaveable { mutableStateOf(AppLanguage.from(existing?.language) ?: Language.current) }
    var submitted by rememberSaveable { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var confirmDelete by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }

    val isOthers = relationship == "Others"
    fun nameError() = Validators.name(name)
    fun addressError() = when {
        // People added before addresses were picked on a map can still be edited.
        home == null && existing?.home == null && isEditing && address == existing?.address -> null
        home == null -> tr("Search for the address, or choose it on the map")
        else -> null
    }
    fun setHome(place: PickedPlace) {
        homeLatitude = place.point.latitude
        homeLongitude = place.point.longitude
        if (!movingPin) unit = ""      // another address
        pickedNow = true
        searchingHome = false
        pinningHome = false
        fun coordinates() = "%.5f, %.5f".format(java.util.Locale.US, place.point.latitude, place.point.longitude)
        val name = place.name
        address = name ?: typedPlace.ifBlank { coordinates() }
        if (name == null || ',' !in name) scope.launch {
            // Confirmed before the map could say which street this is.
            val found = reverseGeocode(context, place.point.latitude, place.point.longitude) ?: return@launch
            if (homeLatitude == place.point.latitude && homeLongitude == place.point.longitude) {
                address = if (name == null || found.startsWith(name)) found else "$name, $found"
            }
        }
    }
    fun otherError() = if (isOthers) Validators.required(otherRelationship, tr("Relationship")) else null

    fun submit() {
        submitted = true
        focusManager.clearFocus()
        if (listOf(nameError(), addressError(), otherError()).any { it != null } || saving) return
        val body = PersonRequest(
            fullName = name.trim(),
            relationship = if (isOthers) otherRelationship.trim() else relationship,
            address = listOf(unit.trim(), address.trim()).filter { it.isNotEmpty() }.joinToString(", ").take(100).trim(' ', ','),
            homeLatitude = homeLatitude,
            homeLongitude = homeLongitude,
            language = glassesLanguage.code
        )
        saving = true
        error = null
        scope.launch {
            try {
                val saved = if (existing == null) RetrofitClient.api.createPerson(body)
                else RetrofitClient.api.updatePerson(existing.id, body)
                if (isEditing) Toast.makeText(context, tr("Changes saved"), Toast.LENGTH_SHORT).show()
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
            if (isEditing) tr("Keep their details up to date so alerts reach the right people.")
            else tr("Create a profile for a person to connect them with GABAI."),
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
            label = tr("Full name"),
            value = name,
            onValueChange = { name = it },
            placeholder = "Juan Cruz",
            error = nameError().takeIf { submitted },
            capitalization = KeyboardCapitalization.Words,
            imeAction = ImeAction.Done
        )
        Spacer(Modifier.height(Dimens.FieldGap))
        PlaceField(
            label = tr("Home address"),
            text = address,
            detail = if (address.isNotBlank() && home == null) tr("Not on the map yet. Tap to find it.") else null,
            pinned = home != null,
            placeholder = tr("Search a street, barangay or building"),
            error = addressError().takeIf { submitted },
            maxLines = 3,
            onClick = {
                focusManager.clearFocus()
                movingPin = false
                searchingHome = true
            }
        )
        if (home != null) {
            Spacer(Modifier.height(Dimens.ItemGap))
            HomeMap(home, onMovePin = {
                movingPin = true
                typedPlace = ""
                pinningHome = true
            })
        }
        if (pickedNow) {
            Spacer(Modifier.height(Dimens.FieldGap))
            FormField(
                label = tr("House, floor or unit number (optional)"),
                value = unit,
                onValueChange = { unit = it.take(30) },
                placeholder = tr("e.g. Block 4 Lot 12"),
                capitalization = KeyboardCapitalization.Words,
                imeAction = ImeAction.Done
            )
        }
        Spacer(Modifier.height(Dimens.FieldGap))

        ChoiceField(
            label = tr("Relationship to Person"),
            selected = relationship,
            options = relationshipOptions,
            onSelect = { relationship = it },
            text = { tr(it) }
        )

        if (isOthers) {
            Spacer(Modifier.height(Dimens.FieldGap))
            FormField(
                label = tr("Specify relationship"),
                value = otherRelationship,
                onValueChange = { otherRelationship = it },
                placeholder = tr("e.g. Neighbour"),
                error = otherError().takeIf { submitted },
                capitalization = KeyboardCapitalization.Sentences,
                imeAction = ImeAction.Done
            )
        }

        Spacer(Modifier.height(Dimens.FieldGap))
        ChoiceField(
            label = tr("Language the glasses speak"),
            selected = glassesLanguage,
            options = AppLanguage.entries,
            onSelect = { glassesLanguage = it },
            text = { it.label },
            supportingText = tr("They can also ask the glasses to change it, e.g. \"Speak Bisaya\".")
        )

        if (error != null) {
            Spacer(Modifier.height(Dimens.FieldGap))
            Text(error!!, style = MaterialTheme.typography.bodyMedium, color = Danger)
        }

        Spacer(Modifier.height(Dimens.SectionGap))
        PrimaryButton(
            if (isEditing) tr("Save changes") else tr("Next: pair smart glasses"),
            onClick = ::submit,
            loading = saving
        )
        if (isEditing) {
            Spacer(Modifier.height(Dimens.ItemGap))
            SecondaryButton(
                tr("Remove person"),
                onClick = { confirmDelete = true },
                icon = Icons.Default.Delete,
                contentColor = Danger
            )
        }
        Spacer(Modifier.height(Dimens.SectionGap))
    }

    if (searchingHome) {
        PlaceSearchDialog(
            initialQuery = if (home == null) address else "",
            onDismiss = { searchingHome = false },
            onPicked = ::setHome,
            onUseMap = { query ->
                typedPlace = query.trim()
                searchingHome = false
                pinningHome = true
            },
            placeholder = tr("Search the home address"),
            hint = tr("Type a street, barangay, subdivision or building near their home."),
            forHome = true
        )
    }
    if (pinningHome) {
        LocationPickerDialog(
            initialQuery = if (home != null) address else typedPlace,
            initial = home,
            onDismiss = { pinningHome = false },
            onPicked = ::setHome,
            forHome = true
        )
    }

    if (confirmDelete && existing != null) {
        AppDialog(
            title = tr("Remove {0}?", existing.fullName),
            description = tr("Their trips, alerts and messages will be deleted and the glasses will be unpaired. This can't be undone."),
            icon = Icons.Default.Delete,
            confirmText = tr("Remove"),
            destructive = true,
            confirmLoading = deleting,
            onDismiss = { if (!deleting) confirmDelete = false },
            onConfirm = {
                deleting = true
                scope.launch {
                    try {
                        val res = RetrofitClient.api.deletePerson(existing.id)
                        if (!res.isSuccessful) throw retrofit2.HttpException(res)
                        Toast.makeText(context, tr("{0} removed", existing.fullName), Toast.LENGTH_SHORT).show()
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
