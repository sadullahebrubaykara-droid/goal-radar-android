package com.goalradar.app

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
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
fun MatchChatScreen(match: MatchItem, onPremiumRequired: () -> Unit = {}) {
    val context = LocalContext.current
    val premium = MembershipService.isPremium(context)
    val user = FirebaseAuth.getInstance().currentUser
    val db = remember { FirebaseFirestore.getInstance() }
    val messages = remember(match.id) { mutableStateListOf<MatchChatMessage>() }
    val pendingMessages = remember(match.id) { mutableStateListOf<MatchChatMessage>() }
    var draft by remember(match.id) { mutableStateOf("") }
    var sending by remember(match.id) { mutableStateOf(false) }
    var status by remember(match.id) { mutableStateOf("") }
    var isModerator by remember(user?.uid) { mutableStateOf(false) }
    val listState = rememberLazyListState()

    LaunchedEffect(user?.uid) {
        isModerator = false
        user?.getIdTokenResult(true)
            ?.addOnSuccessListener { token -> isModerator = token.claims["moderator"] == true }
            ?.addOnFailureListener { isModerator = false }
    }

    DisposableEffect(match.id, user?.uid, isModerator) {
        if (user == null) {
            status = "Sohbete katılmak için önce Giriş / Kayıt bölümünden hesabına giriş yap."
            onDispose { }
        } else {
            val registrations = mutableListOf<ListenerRegistration>()
            val room = db.collection("matchRooms").document(match.id).collection("messages")

            registrations += room.whereEqualTo("status", "approved")
                .orderBy("createdAt", Query.Direction.ASCENDING)
                .limit(100)
                .addSnapshotListener { snapshot, error ->
                    if (error != null) {
                        status = "Sohbet yüklenemedi. Firestore güvenlik kurallarını kontrol edin."
                    } else {
                        messages.clear()
                        snapshot?.documents?.forEach { document ->
                            messages.add(MatchChatMessage(
                                document.id,
                                document.getString("userId").orEmpty(),
                                document.getString("userName").orEmpty().ifBlank { "Kullanıcı" },
                                document.getString("text").orEmpty(),
                                document.getTimestamp("createdAt")?.toDate()
                            ))
                        }
                        if (messages.isEmpty() && status.isBlank()) {
                            status = "Bu odada henüz onaylanmış mesaj yok. İlk mesajı sen yaz."
                        } else if (messages.isNotEmpty() && status.startsWith("Bu odada")) {
                            status = ""
                        }
                    }
                }

            if (isModerator) {
                registrations += room.whereEqualTo("status", "pending")
                    .orderBy("createdAt", Query.Direction.ASCENDING)
                    .limit(100)
                    .addSnapshotListener { snapshot, error ->
                        if (error == null) {
                            pendingMessages.clear()
                            snapshot?.documents?.forEach { document ->
                                pendingMessages.add(MatchChatMessage(
                                    document.id,
                                    document.getString("userId").orEmpty(),
                                    document.getString("userName").orEmpty().ifBlank { "Kullanıcı" },
                                    document.getString("text").orEmpty(),
                                    document.getTimestamp("createdAt")?.toDate()
                                ))
                            }
                        }
                    }
            } else {
                pendingMessages.clear()
            }
            onDispose { registrations.forEach { it.remove() } }
        }
    }

    LaunchedEffect(messages.size) {
        if (messages.isNotEmpty()) listState.animateScrollToItem(messages.lastIndex)
    }

    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("${match.home} - ${match.away}", style = MaterialTheme.typography.titleMedium)
        Text("Bu oda yalnızca bu maça aittir. Mesajlar moderatör onayından sonra yayımlanır.",
            style = MaterialTheme.typography.bodySmall)

        if (isModerator && pendingMessages.isNotEmpty()) {
            Text("MODERATÖR ONAY KUYRUĞU (${pendingMessages.size})",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.primary)
            pendingMessages.forEach { item ->
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(item.userName, style = MaterialTheme.typography.labelMedium)
                        Text(item.text)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(onClick = { roomMessageUpdate(db, match.id, item.id, user.uid, "approved") }) {
                                Text("Onayla")
                            }
                            OutlinedButton(onClick = { roomMessageUpdate(db, match.id, item.id, user.uid, "rejected") }) {
                                Text("Reddet")
                            }
                        }
                    }
                }
            }
        }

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
                                Text(SimpleDateFormat("HH:mm", Locale.getDefault()).format(it),
                                    style = MaterialTheme.typography.labelSmall)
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
                        if (text.isNotEmpty() && !premium) {
                            status = "Mesaj göndermek için Premium üyelik gerekiyor."
                            onPremiumRequired()
                        } else if (text.isNotEmpty()) {
                            sending = true
                            status = ""
                            val payload = hashMapOf(
                                "userId" to user.uid,
                                "userName" to (user.displayName?.takeIf { it.isNotBlank() } ?: "Kullanıcı"),
                                "text" to text,
                                "status" to "pending",
                                "createdAt" to FieldValue.serverTimestamp()
                            )
                            db.collection("matchRooms").document(match.id)
                                .collection("messages").add(payload)
                                .addOnSuccessListener {
                                    draft = ""
                                    sending = false
                                    status = "Mesajın moderatör onayına gönderildi. Onaylanmadan yayımlanmaz."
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

private fun roomMessageUpdate(
    db: FirebaseFirestore,
    matchId: String,
    messageId: String,
    moderatorUid: String,
    decision: String
) {
    db.collection("matchRooms").document(matchId).collection("messages")
        .document(messageId)
        .update(mapOf(
            "status" to decision,
            "moderatedAt" to FieldValue.serverTimestamp(),
            "moderatedBy" to moderatorUid
        ))
}
