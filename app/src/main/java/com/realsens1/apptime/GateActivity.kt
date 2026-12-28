package com.realsens1.apptime

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.SetOptions

class GateActivity : ComponentActivity() {
    private var step by mutableStateOf("loading")
    private var message by mutableStateOf("")
    private var admin by mutableStateOf(false)
    private var users by mutableStateOf<List<DocumentSnapshot>>(emptyList())
    private val auth get() = FirebaseAuth.getInstance()
    private val db get() = FirebaseFirestore.getInstance()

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
                    Column(Modifier.safeDrawingPadding().verticalScroll(rememberScrollState()).padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text("AppTime", fontSize = 32.sp, fontWeight = FontWeight.Black)
                        if (message.isNotEmpty()) Text(message, color = MaterialTheme.colorScheme.primary)
                        when (step) {
                            "login" -> Login()
                            "verify" -> {
                                Text("Open the link we emailed you (check spam), then come back.")
                                Button(onClick = { check() }) { Text("I verified") }
                                TextButton(onClick = { auth.currentUser?.sendEmailVerification(); message = "Email sent" }) { Text("Resend email") }
                            }
                            "username" -> Username()
                            "admin" -> Panel()
                            "ready" -> {
                                Button(onClick = { enter() }) { Text("Continue") }
                                Button(onClick = { loadUsers() }) { Text("\uD83D\uDEE1\uFE0F Security panel") }
                            }
                            "retry" -> Button(onClick = { check() }) { Text("Try again") }
                            "banned" -> {}
                            else -> CircularProgressIndicator()
                        }
                        if (step != "login" && step != "loading") TextButton(onClick = { auth.signOut(); message = ""; step = "login" }) { Text("Sign out") }
                    }
                }
            }
        }
        check()
    }

    private fun enter() {
        startActivity(Intent(this, HomeActivity::class.java))
        finish()
    }

    private fun fail(e: Exception) {
        message = e.message ?: "Something went wrong"
        step = "retry"
    }

    private fun check() {
        val user = auth.currentUser ?: run { step = "login"; return }
        step = "loading"
        message = ""
        user.reload().addOnCompleteListener {
            val current = auth.currentUser ?: run { step = "login"; return@addOnCompleteListener }
            if (!current.isEmailVerified) {
                step = "verify"
                return@addOnCompleteListener
            }
            current.getIdToken(true).addOnCompleteListener {
                db.collection("bans").document(current.uid).get().addOnSuccessListener { ban ->
                    val until = ban.getLong("until") ?: 0L
                    if (until > System.currentTimeMillis()) {
                        message = if (until > 4_000_000_000_000L) "You are banned." else "Timed out until ${java.util.Date(until)}"
                        step = "banned"
                    } else db.collection("users").document(current.uid).get().addOnSuccessListener { profile ->
                        if (profile.getBoolean("claimed") != true) step = "username"
                        else db.collection("admins").document(current.uid).get().addOnSuccessListener {
                            admin = it.exists()
                            if (admin) step = "ready" else enter()
                        }.addOnFailureListener(::fail)
                    }.addOnFailureListener(::fail)
                }.addOnFailureListener(::fail)
            }
        }
    }

    @Composable
    private fun Login() {
        var email by remember { mutableStateOf("") }
        var password by remember { mutableStateOf("") }
        var visible by remember { mutableStateOf(false) }
        OutlinedTextField(email, { email = it }, label = { Text("Email") }, singleLine = true)
        OutlinedTextField(password, { password = it }, label = { Text("Password") }, singleLine = true,
            visualTransformation = if (visible) VisualTransformation.None else PasswordVisualTransformation(),
            trailingIcon = { TextButton(onClick = { visible = !visible }) { Text(if (visible) "Hide" else "Show") } })
        if (password.isNotEmpty()) Text(if (password.length >= 6) "\u2705 Long enough" else "\u26D4 At least 6 characters")
        val ready = email.isNotBlank() && password.length >= 6
        Button(enabled = ready, onClick = {
            auth.signInWithEmailAndPassword(email.trim(), password)
                .addOnSuccessListener { check() }
                .addOnFailureListener { message = "Wrong email or password, or no connection" }
        }) { Text("Sign in") }
        OutlinedButton(enabled = ready, onClick = {
            auth.createUserWithEmailAndPassword(email.trim(), password)
                .addOnSuccessListener { it.user?.sendEmailVerification(); check() }
                .addOnFailureListener { message = it.message ?: "Could not create the account" }
        }) { Text("Create account") }
        TextButton(enabled = email.isNotBlank(), onClick = {
            auth.sendPasswordResetEmail(email.trim())
            message = "If that account exists, a reset email is on its way"
        }) { Text("Forgot password?") }
    }

    @Composable
    private fun Username() {
        var name by remember { mutableStateOf("") }
        val valid = name.matches(Regex("[A-Za-z0-9_]{3,20}"))
        OutlinedTextField(name, { name = it.trim() }, label = { Text("Make a username") }, singleLine = true)
        Text(if (valid) "\u2705 Looks good" else "\u26D4 3 to 20 letters, numbers or _")
        Button(enabled = valid, onClick = { claim(name) }) { Text("Save username") }
    }

    private fun claim(name: String) {
        val uid = auth.currentUser?.uid ?: return
        // Stored in lowercase so Medromal and medromal count as the same name
        val taken = db.collection("usernames").document(name.lowercase(java.util.Locale.ROOT))
        val profile = db.collection("users").document(uid)
        taken.get().addOnSuccessListener { found ->
            if (found.exists() && found.getString("uid") != uid) message = "\u26D4 Already taken"
            else profile.get().addOnSuccessListener { old ->
                val batch = db.batch()
                if (!found.exists()) batch.set(taken, mapOf("uid" to uid))
                val data = mutableMapOf<String, Any>("name" to name, "claimed" to true)
                if (old.getString("code") == null) {
                    val code = (1..8).map { "ABCDEFGHJKLMNPQRSTUVWXYZ23456789".random() }.joinToString("")
                    data["code"] = code
                    data["level"] = 1
                    data["streak"] = 0
                    data["best"] = 0
                    batch.set(db.collection("codes").document(code), mapOf("uid" to uid))
                }
                batch.set(profile, data, SetOptions.merge())
                batch.commit().addOnSuccessListener { check() }.addOnFailureListener { message = "Could not save. That name may be taken." }
            }.addOnFailureListener(::fail)
        }.addOnFailureListener(::fail)
    }

    private fun loadUsers() {
        db.collection("users").limit(100).get()
            .addOnSuccessListener { users = it.documents; step = "admin" }
            .addOnFailureListener(::fail)
    }

    private fun punish(id: String, until: Long) {
        db.collection("bans").document(id).set(mapOf("until" to until))
            .addOnSuccessListener { message = if (until == 0L) "Unbanned" else "Done" }
            .addOnFailureListener { message = it.message ?: "Failed" }
    }

    @Composable
    private fun Panel() {
        Button(onClick = { message = ""; step = "ready" }) { Text("Back") }
        users.filter { it.id != auth.currentUser?.uid }.forEach { user ->
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp)) {
                    Text(user.getString("name") ?: "Player", fontWeight = FontWeight.Bold)
                    Row {
                        TextButton(onClick = { punish(user.id, System.currentTimeMillis() + 3_600_000L) }) { Text("1h") }
                        TextButton(onClick = { punish(user.id, System.currentTimeMillis() + 86_400_000L) }) { Text("24h") }
                        TextButton(onClick = { punish(user.id, 4_102_444_800_000L) }) { Text("Ban") }
                        TextButton(onClick = { punish(user.id, 0L) }) { Text("Unban") }
                    }
                }
            }
        }
    }
}
