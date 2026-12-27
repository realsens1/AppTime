package com.realsens1.apptime

import android.content.Context
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.SetOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class FriendsActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (FirebaseApp.getApps(this).isEmpty()) {
            FirebaseApp.initializeApp(this, FirebaseOptions.Builder()
                .setProjectId("apptime-383be")
                .setApplicationId("1:221254587084:android:c46046abac15c87f576869")
                .setApiKey("AIzaSyB0Y2WvsSSrRknge-XxokrULyysfQrszmc")
                .build())
        }
        setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                Surface(Modifier.fillMaxSize()) {
                    Column(Modifier.safeDrawingPadding().verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        var uid by remember { mutableStateOf(FirebaseAuth.getInstance().currentUser?.uid) }
                        var name by remember { mutableStateOf("") }
                        val id = uid
                        if (id == null) SignIn(name, { name = it }) { uid = it }
                        else Social(id, name) { FirebaseAuth.getInstance().signOut(); uid = null }
                    }
                }
            }
        }
    }
}

private fun toast(context: Context, text: String?) = Toast.makeText(context, text ?: "Something went wrong", Toast.LENGTH_LONG).show()

@Composable
private fun SignIn(name: String, onName: (String) -> Unit, done: (String) -> Unit) {
    val context = LocalContext.current
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    fun go(create: Boolean) {
        if (email.isBlank() || password.length < 6 || (create && name.isBlank())) {
            toast(context, "Enter email, a 6+ character password, and a username for new accounts")
            return
        }
        val auth = FirebaseAuth.getInstance()
        val task = if (create) auth.createUserWithEmailAndPassword(email.trim(), password) else auth.signInWithEmailAndPassword(email.trim(), password)
        task.addOnSuccessListener { result -> result.user?.let { done(it.uid) } }
            .addOnFailureListener { toast(context, it.message) }
    }
    Text("Join the leaderboard", fontSize = 28.sp, fontWeight = FontWeight.Bold)
    OutlinedTextField(name, { onName(it.take(20)) }, label = { Text("Username (new accounts)") }, singleLine = true)
    OutlinedTextField(email, { email = it }, label = { Text("Email") }, singleLine = true)
    OutlinedTextField(password, { password = it }, label = { Text("Password") }, singleLine = true, visualTransformation = PasswordVisualTransformation())
    Button(onClick = { go(false) }) { Text("Sign in") }
    OutlinedButton(onClick = { go(true) }) { Text("Create account") }
}

@Composable
private fun Social(uid: String, newName: String, signOut: () -> Unit) {
    val context = LocalContext.current
    val db = remember { FirebaseFirestore.getInstance() }
    val users = db.collection("users")
    var me by remember { mutableStateOf<DocumentSnapshot?>(null) }
    var links by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    var profiles by remember { mutableStateOf<Map<String, DocumentSnapshot>>(emptyMap()) }
    var code by remember { mutableStateOf("") }
    var open by remember { mutableStateOf<String?>(null) }
    val fail = { e: Exception -> toast(context, e.message) }

    LaunchedEffect(uid) {
        val today = withContext(Dispatchers.IO) { readToday(context) }
        val score = withContext(Dispatchers.IO) { readScore(context, today.total) }
        val stats = mapOf("level" to score.level, "streak" to score.streak, "best" to score.best)
        users.document(uid).get().addOnSuccessListener { doc ->
            val save = db.batch()
            if (!doc.exists()) {
                val newCode = (1..8).map { "ABCDEFGHJKLMNPQRSTUVWXYZ23456789".random() }.joinToString("")
                save.set(users.document(uid), stats + mapOf("name" to newName.ifBlank { "Player" }, "code" to newCode))
                save.set(db.collection("codes").document(newCode), mapOf("uid" to uid))
            } else save.set(users.document(uid), stats, SetOptions.merge())
            save.commit().addOnSuccessListener { users.document(uid).get().addOnSuccessListener { me = it } }.addOnFailureListener(fail)
        }.addOnFailureListener(fail)
    }
    DisposableEffect(uid) {
        val listener = users.document(uid).collection("friends").addSnapshotListener { snap, error ->
            if (error != null) toast(context, error.message)
            val found = snap?.documents?.associate { it.id to (it.getString("status") ?: "") }.orEmpty()
            links = found
            found.keys.forEach { id -> users.document(id).get().addOnSuccessListener { profiles = profiles + (id to it) } }
        }
        onDispose { listener.remove() }
    }

    fun mine(id: String) = users.document(uid).collection("friends").document(id)
    fun theirs(id: String) = users.document(id).collection("friends").document(uid)
    fun add() {
        db.collection("codes").document(code.trim().uppercase().ifBlank { "-" }).get().addOnSuccessListener { doc ->
            val id = doc.getString("uid")
            if (id == null || id == uid || id in links) toast(context, "No new player with that code")
            else db.batch().set(mine(id), mapOf("status" to "sent")).set(theirs(id), mapOf("status" to "incoming"))
                .commit().addOnSuccessListener { code = ""; toast(context, "Request sent") }.addOnFailureListener(fail)
        }.addOnFailureListener(fail)
    }
    fun remove(id: String, block: Boolean) {
        val batch = db.batch().delete(mine(id)).delete(theirs(id))
        if (block) batch.set(users.document(uid).collection("blocked").document(id), mapOf("blocked" to true))
        batch.commit().addOnFailureListener(fail)
        open = null
    }

    Text(me?.getString("name") ?: "Loading\u2026", fontSize = 28.sp, fontWeight = FontWeight.Bold)
    Text("Your friend code: ${me?.getString("code") ?: ""}")
    OutlinedTextField(code, { code = it.take(8) }, label = { Text("Friend code") }, singleLine = true)
    Button(onClick = { add() }) { Text("Add friend") }

    links.filterValues { it == "incoming" }.keys.forEach { id ->
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp)) {
                Text("${profiles[id]?.getString("name") ?: "Someone"} wants to be friends")
                Row {
                    TextButton(onClick = {
                        db.batch().set(mine(id), mapOf("status" to "friend")).update(theirs(id), "status", "friend").commit().addOnFailureListener(fail)
                    }) { Text("Accept") }
                    TextButton(onClick = { remove(id, false) }) { Text("Decline") }
                    TextButton(onClick = { remove(id, true) }) { Text("Block") }
                }
            }
        }
    }

    Text("\uD83C\uDFC6 Friends leaderboard", fontSize = 20.sp, fontWeight = FontWeight.Bold)
    val friends = links.filterValues { it == "friend" }.keys.mapNotNull { profiles[it] }
    (friends + listOfNotNull(me))
        .sortedWith(compareByDescending<DocumentSnapshot> { it.getLong("level") ?: 0L }.thenByDescending { it.getLong("streak") ?: 0L })
        .forEachIndexed { index, p ->
            Card(Modifier.fillMaxWidth().clickable { if (p.id != uid) open = p.id }) {
                Text("${index + 1}. ${p.getString("name")}${if (p.id == uid) " (you)" else ""}  \u00B7  Level ${p.getLong("level")}  \u00B7  \uD83D\uDD25 ${p.getLong("streak")}", Modifier.padding(14.dp))
            }
        }
    TextButton(onClick = signOut) { Text("Sign out") }

    open?.let { id ->
        val p = profiles[id]
        AlertDialog(
            onDismissRequest = { open = null },
            title = { Text(p?.getString("name") ?: "Profile") },
            text = { Text("Level ${p?.getLong("level")}\nStreak: ${p?.getLong("streak")} days\nBest day: ${formatDuration(p?.getLong("best") ?: 0L)}") },
            confirmButton = { TextButton(onClick = { remove(id, false) }) { Text("Remove") } },
            dismissButton = { TextButton(onClick = { remove(id, true) }) { Text("Block") } }
        )
    }
}
