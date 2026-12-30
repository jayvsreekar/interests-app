package app.interests

import android.content.ActivityNotFoundException
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import coil3.compose.AsyncImage
import java.io.File

private const val UNSORTED = "Unsorted"

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val store = Store.get(this)
        setContent {
            MaterialTheme(colorScheme = colors()) {
                HomeScreen(
                    store = store,
                    onOpen = ::open,
                    onRetry = { SaveWorker.start(this, it.id) },
                )
            }
        }
    }

    private fun open(item: Item) {
        try {
            startActivity(Intent(Intent.ACTION_VIEW, item.url.toUri()))
        } catch (e: ActivityNotFoundException) {
            Toast.makeText(this, "No app can open this link", Toast.LENGTH_SHORT).show()
        }
    }
}

@Composable
private fun colors() = when {
    Build.VERSION.SDK_INT >= 31 && isSystemInDarkTheme() -> dynamicDarkColorScheme(LocalContext.current)
    Build.VERSION.SDK_INT >= 31 -> dynamicLightColorScheme(LocalContext.current)
    isSystemInDarkTheme() -> darkColorScheme()
    else -> lightColorScheme()
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun HomeScreen(store: Store, onOpen: (Item) -> Unit, onRetry: (Item) -> Unit) {
    val items by store.items.collectAsState()
    val categories by store.categories.collectAsState()
    var selected by remember { mutableStateOf<String?>(null) }
    var editing by remember { mutableStateOf<Item?>(null) }
    var showSettings by remember { mutableStateOf(false) }

    val counts = items.groupingBy { it.category ?: UNSORTED }.eachCount().toSortedMap()
    // The filter goes back to "All" when its last link moves to a different category.
    val filter = selected?.takeIf { it in counts }
    val visible = items.filter { filter == null || (it.category ?: UNSORTED) == filter }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Interests") },
                actions = { TextButton(onClick = { showSettings = true }) { Text("Settings") } },
            )
        },
    ) { padding ->
        Column(Modifier.padding(padding).fillMaxSize()) {
            if (items.isEmpty()) {
                Text(
                    "No links yet. In Instagram, YouTube or your browser, tap Share and select Interests.",
                    Modifier.padding(24.dp),
                )
            } else {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    item {
                        FilterChip(filter == null, { selected = null }, { Text("All (${items.size})") })
                    }
                    items(counts.toList()) { (name, count) ->
                        FilterChip(filter == name, { selected = name }, { Text("$name ($count)") })
                    }
                }
                LazyColumn(
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    items(visible, key = { it.id }) { item ->
                        LinkCard(
                            item = item,
                            onOpen = { onOpen(item) },
                            onEdit = { editing = item },
                            onRetry = { onRetry(item) },
                            onDelete = { store.delete(item) },
                        )
                    }
                }
            }
        }
    }

    editing?.let { item ->
        CategoryDialog(
            current = item.category,
            categories = categories.keys.toList(),
            onSelect = {
                store.setCategory(item.id, it)
                editing = null
            },
            onDismiss = { editing = null },
        )
    }
    if (showSettings) {
        SettingsDialog(
            savedKey = store.apiKey,
            onSave = { key ->
                store.apiKey = key
                showSettings = false
                if (key.isNotEmpty()) items.filter { it.category == null }.forEach(onRetry)
            },
            onDismiss = { showSettings = false },
        )
    }
}

@Composable
private fun LinkCard(
    item: Item,
    onOpen: () -> Unit,
    onEdit: () -> Unit,
    onRetry: () -> Unit,
    onDelete: () -> Unit,
) {
    var menuOpen by remember { mutableStateOf(false) }
    Card(onClick = onOpen, modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            AsyncImage(
                model = item.image?.let(::File),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(88.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(MaterialTheme.colorScheme.surfaceDim),
            )
            Column(Modifier.weight(1f).padding(start = 12.dp)) {
                Text(
                    item.title ?: item.url,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    "${sourceOf(item.url)} · ${item.category ?: UNSORTED}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                item.error?.let {
                    Text(
                        it,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
            Box {
                TextButton(
                    onClick = { menuOpen = true },
                    modifier = Modifier.semantics { contentDescription = "More options" },
                ) { Text("⋮") }
                DropdownMenu(menuOpen, { menuOpen = false }) {
                    DropdownMenuItem({ Text("Change category") }, { menuOpen = false; onEdit() })
                    if (item.category == null) {
                        DropdownMenuItem({ Text("Try again") }, { menuOpen = false; onRetry() })
                    }
                    DropdownMenuItem({ Text("Delete") }, { menuOpen = false; onDelete() })
                }
            }
        }
    }
}

@Composable
private fun CategoryDialog(
    current: String?,
    categories: List<String>,
    onSelect: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var newName by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Change category") },
        text = {
            Column {
                OutlinedTextField(
                    value = newName,
                    onValueChange = { newName = it },
                    label = { Text("New category") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                LazyColumn(Modifier.heightIn(max = 320.dp).padding(top = 8.dp)) {
                    items(categories) { name ->
                        Text(
                            if (name == current) "$name ✓" else name,
                            Modifier.fillMaxWidth().clickable { onSelect(name) }.padding(vertical = 12.dp),
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onSelect(newName.trim()) }, enabled = newName.isNotBlank()) {
                Text("Add")
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
private fun SettingsDialog(savedKey: String, onSave: (String) -> Unit, onDismiss: () -> Unit) {
    var key by remember { mutableStateOf(savedKey) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Settings") },
        text = {
            Column {
                Text("Get an API key from openrouter.ai/settings/keys. The key stays on this phone.")
                OutlinedTextField(
                    value = key,
                    onValueChange = { key = it },
                    label = { Text("OpenRouter API key") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                )
            }
        },
        confirmButton = { TextButton(onClick = { onSave(key.trim()) }) { Text("Save") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
