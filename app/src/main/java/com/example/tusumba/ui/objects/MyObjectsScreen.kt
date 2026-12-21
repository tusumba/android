package com.example.tusumba.ui.objects

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.tusumba.ui.components.NavigationButton

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MyObjectsScreen(
    userId: String?,
    onBack: () -> Unit,
    onSignIn: () -> Unit,
    onOpen: (String, Boolean) -> Unit,
    viewModel: MyObjectsViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    LifecycleResumeEffect(userId) {
        viewModel.account(userId)
        if (userId != null && viewModel.state.value.loaded) viewModel.load()
        onPauseOrDispose { }
    }
    Scaffold(topBar = {
        TopAppBar(title = { Text("Мои секции и мероприятия") }, navigationIcon = { NavigationButton(onBack) },
            windowInsets = WindowInsets(0, 0, 0, 0))
    }, contentWindowInsets = WindowInsets(0, 0, 0, 0)) { padding ->
        LazyColumn(Modifier.fillMaxSize().padding(padding), contentPadding = PaddingValues(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (userId == null || state.signInRequired) {
                item { Button(onClick = onSignIn) { Text("Войти") } }
            } else {
                if (state.loading) item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
                state.error?.let { message -> item { Text(message, color = MaterialTheme.colorScheme.error) } }
                item { OutlinedButton(onClick = viewModel::load, enabled = !state.loading) { Text("Обновить") } }
                item { Text("Удаление секций и мероприятий пока недоступно.", style = MaterialTheme.typography.bodySmall) }
                item { Text("Мероприятия", style = MaterialTheme.typography.titleLarge) }
                if (state.loaded && state.events.isEmpty()) item { Text("У вас пока нет мероприятий.") }
                items(state.events, key = { "event-${it.id}" }) { event ->
                    ObjectCard(event.title, "${event.date} · ${event.placeAddress}") {
                        onOpen(event.id.toString(), true)
                    }
                }
                item { Text("Секции", style = MaterialTheme.typography.titleLarge) }
                if (state.loaded && state.clubs.isEmpty()) item { Text("У вас пока нет секций.") }
                items(state.clubs, key = { "club-${it.id}" }) { club ->
                    ObjectCard(club.name, club.description) { onOpen(club.id.toString(), false) }
                }
            }
        }
    }
}

@Composable
private fun ObjectCard(title: String, description: String, open: () -> Unit) {
    OutlinedCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(description, maxLines = 3)
            TextButton(onClick = open) { Text("Открыть") }
        }
    }
}
