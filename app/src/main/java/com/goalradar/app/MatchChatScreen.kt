package com.goalradar.app

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private data class MatchChatMessage(
    val id: String,
    val userId: String,
    val userName: String,
    val text: String,
    val createdAt: Date?
)

@Composable
fun LiveChatLobbyScreen(
    matches: List<MatchItem>,
    onSelect: (MatchItem) -> Unit,
    onRefresh: () -> Unit
) {
    Column(
        Modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("Canlı maç sohbetleri", style = MaterialTheme.typography.titleLarge)
        Text("Her karşılaşmanın kendine ait sohbet odası vardır.")
        if (matches.isEmpty()) {
            Text("Şu anda listelenmiş canlı maç yok.")
            OutlinedButton(onClick = onRefresh) { Text("Maçları yenile") }
        } else {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(matches, key = { it.id }) { match ->
                    Card(
                        onClick = { onSelect(match) },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            Modifier.fillMaxWidth().padding(14.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(match.league, style = MaterialTheme.typography.labelSmall)
                                Text("${match.home} - ${match.away}", style = MaterialTheme.typography.titleSmall)
                                Text(chatMatchTimeLabel(match), style = MaterialTheme.typography.bodySmall)
                            }
                            Text("Sohbete katıl  ›", color = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun MatchChatScreen(match: MatchItem) {
    val user = FirebaseAuth.getInstance().currentUser
    val db = remember { FirebaseFirestore.getInstance() }
    val messages = remember(match.id) { mutableStateListOf<MatchChatMessage>() }
    var draft by remember(match.id) { mutableStateOf("") }
    var sending by remember(match.id) { mutableStateOf(false) }
    var status by remember(match.id) { mutableStateOf("") }
    val listState = rememberLazyListState()

    DisposableEffect(match.id, user?.uid) {
        if (user == null) {
            status = "Sohbete katılmak için önce Giriş / Kayıt bölümünden hesabına giriş yap."
            onDispose { }
        } else {
            val registration = db.collection("matchRooms")
                .document(match.id)
                .collection("messages")
                .orderBy("createdAt", Query.Direction.ASCENDING)
                .limit(100)
                .addSnapshotListener { snapshot, error ->
                    if (error != null) {
                        status = "Sohbet yüklenemedi. Firebase Firestore ayarlarını kontrol edin."
                    } else {
                        messages.clear()
                        snapshot?.documents?.forEach { document ->
                            messages.add(
                                MatchChatMessage(
                                    id = document.id,
                                    userId = document.getString("userId").orEmpty(),
                                    userName = document.getString("userName").orEmpty().ifBlank { "Kullanıcı" },
                                    text = document.getString("text").orEmpty(),
                                    createdAt = document.getTimestamp("createdAt")?.toDate()
                                )
                            )
                        }
                        status = if (messages.isEmpty()) "Bu odada henüz mesaj yok. İlk mesajı sen yaz." else ""
                    }
                }
            onDispose { registration.remove() }
        }
    }

    LaunchedEffect(messages.size) {
        if (messages.isNotEmpty()) listState.animateScrollToItem(messages.lastIndex)
    }

    Column(
        Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text("${match.home} - ${match.away}", style = MaterialTheme.typography.titleMedium)
        Text("Bu oda yalnızca bu maça aittir.", style = MaterialTheme.typography.bodySmall)
        if (user == null) {
            Text(status, color = MaterialTheme.colorScheme.error)
        } else {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxWidth().heightIn(min = 100.dp, max = 300.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                items(messages, key = { it.id }) { item ->
                    val mine = item.userId == user.uid
                    Surface(
                        color = if (mine) MaterialTheme.colorScheme.primaryContainer
                            else MaterialTheme.colorScheme.surfaceVariant,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(Modifier.padding(10.dp)) {
                            Text(if (mine) "Sen" else item.userName, style = MaterialTheme.typography.labelSmall)
                            Text(item.text)
                            item.createdAt?.let {
                                Text(
                                    SimpleDateFormat("HH:mm", Locale.getDefault()).format(it),
                                    style = MaterialTheme.typography.labelSmall
                                )
                            }
                        }
                    }
                }
            }
            if (status.isNotBlank()) Text(status, style = MaterialTheme.typography.bodySmall)
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = draft,
                    onValueChange = { if (it.length <= 1000) draft = it },
                    modifier = Modifier.weight(1f),
                    placeholder = { Text("Mesaj yaz...") },
                    maxLines = 3,
                    enabled = !sending
                )
                Button(
                    enabled = draft.isNotBlank() && !sending,
                    onClick = {
                        val text = draft.trim()
                        if (text.isNotEmpty()) {
                            sending = true
                            status = ""
                            val payload = hashMapOf(
                                "userId" to user.uid,
                                "userName" to (user.displayName?.takeIf { it.isNotBlank() } ?: "Kullanıcı"),
                                "text" to text,
                                "createdAt" to FieldValue.serverTimestamp()
                            )
                            db.collection("matchRooms").document(match.id)
                                .collection("messages").add(payload)
                                .addOnSuccessListener {
                                    draft = ""
                                    sending = false
                                }
                                .addOnFailureListener { error ->
                                    sending = false
                                    status = error.localizedMessage ?: "Mesaj gönderilemedi."
                                }
                        }
                    }
                ) { Text(if (sending) "..." else "Gönder") }
            }
        }
    }
}

private fun chatMatchTimeLabel(match: MatchItem): String {
    val status = match.status.uppercase(Locale.ROOT)
    return when {
        match.live || status in setOf("LIVE", "1H", "2H", "HT", "ET", "P", "INPLAY") ->
            "CANLI • ${match.minute.ifBlank { "Canlı" }}"
        status in setOf("FT", "AET", "PEN", "FINISHED") -> "BİTTİ"
        match.kickoff.isNotBlank() -> "Başlangıç: ${match.kickoff}"
        else -> match.status.ifBlank { "Durum bekleniyor" }
    }
}
