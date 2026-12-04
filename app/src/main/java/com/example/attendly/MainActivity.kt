package com.example.attendly

import android.content.Intent
import android.os.Bundle
import android.text.method.HideReturnsTransformationMethod
import android.text.method.PasswordTransformationMethod
import android.util.Patterns
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.ImageButton
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore

class MainActivity : AppCompatActivity() {
    private lateinit var auth: FirebaseAuth
    private lateinit var db: FirebaseFirestore
    private lateinit var btnSubmit: Button
    private lateinit var pbLoginLoading: ProgressBar
    private lateinit var tvNoAccount: TextView

    private var isLoggingIn: Boolean = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        auth = FirebaseAuth.getInstance()
        db = FirebaseFirestore.getInstance()

        if (auth.currentUser != null) {
            goToMainPage()
            return
        }

        setContentView(R.layout.login_activity)

        val etLoginEmail = findViewById<EditText>(R.id.etLoginEmail)
        val etLoginPassword = findViewById<EditText>(R.id.etLoginPassword)
        val btnToggleLoginPassword = findViewById<ImageButton>(R.id.btnToggleLoginPassword)
        tvNoAccount = findViewById(R.id.tvNoAccount)
        btnSubmit = findViewById(R.id.btnSubmit)
        pbLoginLoading = findViewById(R.id.pbLoginLoading)

        setupPasswordToggle(etLoginPassword, btnToggleLoginPassword)

        tvNoAccount.setOnClickListener {
            if (!isLoggingIn) {
                startActivity(Intent(this, RegisterAccount::class.java))
            }
        }

        btnSubmit.setOnClickListener {
            if (isLoggingIn) return@setOnClickListener

            val email = etLoginEmail.text.toString().trim()
            val password = etLoginPassword.text.toString()

            if (email.isEmpty() || !Patterns.EMAIL_ADDRESS.matcher(email).matches()) {
                etLoginEmail.error = "Please enter a valid email address"
                etLoginEmail.requestFocus()
                return@setOnClickListener
            }

            if (password.isEmpty()) {
                etLoginPassword.error = "Please enter your password"
                etLoginPassword.requestFocus()
                return@setOnClickListener
            }

            setLoginLoading(true)

            NetworkManager.checkRealInternet { isOnline ->
                if (isFinishing || isDestroyed) return@checkRealInternet
                if (!isOnline) {
                    setLoginLoading(false)
                    NetworkManager.showOfflineDialogForActivity(this)
                    return@checkRealInternet
                }

                auth.signInWithEmailAndPassword(email, password)
                    .addOnCompleteListener(this) { task ->
                        if (task.isSuccessful) {
                            val uid = auth.currentUser?.uid
                            if (uid != null) {
                                db.collection("users").document(uid).get()
                                    .addOnSuccessListener { doc ->
                                        val username = doc?.getString("username")
                                        UserSession.username =
                                            if (!username.isNullOrEmpty()) username else "User"
                                        Toast.makeText(this, "Login successful!", Toast.LENGTH_SHORT).show()
                                        goToMainPage()
                                    }
                                    .addOnFailureListener {
                                        Toast.makeText(this, "Login successful!", Toast.LENGTH_SHORT).show()
                                        goToMainPage()
                                    }
                            } else {
                                Toast.makeText(this, "Login successful!", Toast.LENGTH_SHORT).show()
                                goToMainPage()
                            }
                        } else {
                            setLoginLoading(false)
                            Toast.makeText(
                                this,
                                "Login failed: ${task.exception?.message}",
                                Toast.LENGTH_LONG
                            ).show()
                        }
                    }
            }
        }
    }

    private fun setLoginLoading(loading: Boolean) {
        isLoggingIn = loading
        btnSubmit.isEnabled = !loading
        btnSubmit.isClickable = !loading
        btnSubmit.text = if (loading) "" else getString(R.string.submit)
        btnSubmit.alpha = if (loading) 0.85f else 1f
        pbLoginLoading.visibility = if (loading) View.VISIBLE else View.GONE
        tvNoAccount.isEnabled = !loading
    }

    private fun setupPasswordToggle(editText: EditText, toggleButton: ImageButton) {
        var isPasswordVisible = false
        toggleButton.setOnClickListener {
            isPasswordVisible = !isPasswordVisible
            if (isPasswordVisible) {
                editText.transformationMethod = HideReturnsTransformationMethod.getInstance()
                toggleButton.setImageResource(R.drawable.ic_eye_open)
            } else {
                editText.transformationMethod = PasswordTransformationMethod.getInstance()
                toggleButton.setImageResource(R.drawable.ic_eye_closed)
            }
            editText.setSelection(editText.text?.length ?: 0)
        }
    }

    private fun goToMainPage() {
        val intent = Intent(this, MainPage::class.java)
        intent.flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
        startActivity(intent)
        finish()
    }
}