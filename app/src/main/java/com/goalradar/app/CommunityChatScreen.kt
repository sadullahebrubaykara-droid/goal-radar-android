package com.goalradar.app

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import java.text.SimpleDateFormat
import java.util.Locale

private data class CommunityMessage(
    val id: String, val userId: String, val userName: String,
    val text: String, val createdAt: java.util.Date?
)

@Composable
fun CommunityChatScreen(onLoginRequired: () -> Unit = {}) {
    val user = FirebaseAuth.getInstance().currentUser
    val db = remember { FirebaseFirestore.getInstance() }
    val messages = remember { mutableStateListOf<CommunityMessage>() }
    val listState = rememberLazyListState()
    var draft by remember { mutableStateOf("") }
    var sending by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("") }

    DisposableEffect(user?.uid) {
        if (user == null) {
            status = "Topluluk sohbetine katılmak için hesabına giriş yap."
            onDispose { }
        } else {
            val registration = db.collection("communityRoom").document("general")
                .collection("messages")
                .orderBy("createdAt", Query.Direction.DESCENDING).limit(100)
                .addSnapshotListener { snapshot, error ->
                    if (error != null) {
                        status = "Sohbet yüklenemedi. Firestore kurallarını ve bağlantıyı kontrol edin."
                    } else {
                        messages.clear()
                        snapshot?.documents?.asReversed()?.forEach { doc ->
                            messages.add(CommunityMessage(
                                id = doc.id,
                                userId = doc.getString("userId").orEmpty(),
                                userName = doc.getString("userName").orEmpty().ifBlank { "Gol Radarı kullanıcısı" },
                                text = doc.getString("text").orEmpty(),
                                createdAt = doc.getTimestamp("createdAt")?.toDate()
                            ))
                        }
                        status = if (messages.isEmpty()) "Henüz mesaj yok. Sohbeti sen başlat." else ""
                    }
                }
            onDispose { registration.remove() }
        }
    }

    LaunchedEffect(messages.size) {
        if (messages.isNotEmpty()) listState.animateScrollToItem(messages.lastIndex)
    }

    Column(Modifier.fillMaxSize().padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Card(
            Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = Color(0xFF151E2B)),
            shape = RoundedCornerShape(20.dp)
        ) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Text("GOL RADARI • TOPLULUK", color = Color(0xFFD6B46A), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                Text("Futbolu birlikte konuşalım.", color = Color.White, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.ExtraBold)
                Text("Canlı maçlar, takımlar ve futbol gündemi. Gerçek kullanıcılarla sohbet; yapay zekâ sohbeti değildir.", color = Color(0xFFCAD3DF), style = MaterialTheme.typography.bodySmall)
            }
        }
        if (user == null) {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(status)
                    Button(onClick = onLoginRequired, modifier = Modifier.fillMaxWidth()) { Text("Giriş yap / Hesap oluştur") }
                }
            }
        } else {
            if (status.isNotBlank()) Text(status, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            LazyColumn(
                state = listState, modifier = Modifier.weight(1f).fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(vertical = 4.dp)
            ) {
                items(messages, key = { it.id }) { item ->
                    val mine = item.userId == user.uid
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = if (mine) Arrangement.End else Arrangement.Start) {
                        Surface(
                            Modifier.fillMaxWidth(0.88f),
                            color = if (mine) Color(0xFF173D32) else Color(0xFF1A2636),
                            shape = RoundedCornerShape(16.dp)
                        ) {
                            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(if (mine) "Sen" else item.userName,
                                    color = if (mine) Color(0xFF73D8AA) else Color(0xFFD6B46A),
                                    style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                                Text(item.text, color = Color(0xFFF2F5F8))
                                item.createdAt?.let {
                                    Text(SimpleDateFormat("HH:mm", Locale.getDefault()).format(it),
                                        color = Color(0xFF9EACBC), style = MaterialTheme.typography.labelSmall,
                                        modifier = Modifier.align(Alignment.End))
                                }
                            }
                        }
                    }
                }
            }
            Row(
                Modifier.fillMaxWidth().background(Color(0xFF121A27), RoundedCornerShape(18.dp)).padding(8.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = draft, onValueChange = { if (it.length <= 500) draft = it },
                    modifier = Modifier.weight(1f), placeholder = { Text("Mesajını yaz…") },
                    maxLines = 3, enabled = !sending, shape = RoundedCornerShape(14.dp)
                )
                Button(
                    enabled = draft.isNotBlank() && !sending,
                    onClick = {
                        val clean = draft.trim()
                        if (clean.isNotEmpty()) {
                            sending = true
                            status = ""
                            val payload = hashMapOf(
                                "userId" to user.uid,
                                "userName" to (user.displayName?.takeIf { it.isNotBlank() } ?: "Gol Radarı kullanıcısı"),
                                "text" to clean,
                                "createdAt" to FieldValue.serverTimestamp()
                            )
                            db.collection("communityRoom").document("general").collection("messages")
                                .add(payload)
                                .addOnSuccessListener { draft = ""; sending = false }
                                .addOnFailureListener { error ->
                                    sending = false
                                    status = error.localizedMessage ?: "Mesaj gönderilemedi."
                                }
                        }
                    },
                    shape = RoundedCornerShape(14.dp)
                ) { Text(if (sending) "…" else "Gönder") }
            }
            Text("Saygılı ol. Kişisel bilgi, hakaret ve spam paylaşma.",
                color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelSmall)
        }
    }
}
