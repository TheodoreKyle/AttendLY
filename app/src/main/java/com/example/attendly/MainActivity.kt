package com.example.attendly

import android.content.Intent
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.text.method.HideReturnsTransformationMethod
import android.text.method.PasswordTransformationMethod
import android.util.Patterns
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.ImageButton
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import kotlin.math.abs

class MainActivity : AppCompatActivity() {
    private lateinit var auth: FirebaseAuth
    private lateinit var db: FirebaseFirestore
    private lateinit var svLogin: ScrollView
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

        WindowCompat.setDecorFitsSystemWindows(window, false)
        setContentView(R.layout.login_activity)

        svLogin = findViewById(R.id.svLogin)
        val etLoginEmail = findViewById<EditText>(R.id.etLoginEmail)
        val etLoginPassword = findViewById<EditText>(R.id.etLoginPassword)
        val btnToggleLoginPassword = findViewById<ImageButton>(R.id.btnToggleLoginPassword)
        tvNoAccount = findViewById(R.id.tvNoAccount)
        btnSubmit = findViewById(R.id.btnSubmit)
        pbLoginLoading = findViewById(R.id.pbLoginLoading)

        setupPasswordToggle(etLoginPassword, btnToggleLoginPassword)
        setupKeyboardInsets()
        bindFocusAndTypingScroll(etLoginEmail)
        bindFocusAndTypingScroll(etLoginPassword)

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
                                        UserSession.role = doc?.getString("role") ?: "user"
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

    private fun setupKeyboardInsets() {
        ViewCompat.setOnApplyWindowInsetsListener(svLogin) { view, insets ->
            val imeInsets = insets.getInsets(WindowInsetsCompat.Type.ime())
            val navInsets = insets.getInsets(WindowInsetsCompat.Type.navigationBars())
            val bottomPadding = if (imeInsets.bottom > 0) {
                imeInsets.bottom + dpToPx(32)
            } else {
                navInsets.bottom
            }

            view.setPadding(view.paddingLeft, view.paddingTop, view.paddingRight, bottomPadding)

            if (imeInsets.bottom > 0) {
                view.post {
                    val focused = currentFocus
                    if (focused is EditText) {
                        scrollToField(focused)
                    }
                }
            }
            insets
        }
    }

    private fun bindFocusAndTypingScroll(editText: EditText) {
        editText.setOnFocusChangeListener { _, hasFocus ->
            if (hasFocus) {
                svLogin.post { scrollToField(editText) }
            }
        }

        editText.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) {
                if (editText.hasFocus()) {
                    svLogin.post { scrollToField(editText, onlyIfNeeded = true) }
                }
            }
        })
    }

    private fun scrollToField(editText: EditText, onlyIfNeeded: Boolean = false) {
        val contentChild = svLogin.getChildAt(0) ?: return
        val visibleHeight = svLogin.height - svLogin.paddingTop - svLogin.paddingBottom
        if (visibleHeight <= 0) return

        val scrollViewLoc = IntArray(2)
        val fieldLoc = IntArray(2)
        svLogin.getLocationInWindow(scrollViewLoc)
        editText.getLocationInWindow(fieldLoc)

        val currentFieldTop = fieldLoc[1] - scrollViewLoc[1]
        val currentFieldBottom = currentFieldTop + editText.height
        val bottomMargin = dpToPx(24)
        val topMargin = dpToPx(64)

        val maxScrollY = (contentChild.height - visibleHeight).coerceAtLeast(0)

        // Only scroll if the keyboard actually blocks the field (or it scrolled off the top)
        val targetScrollY = when {
            currentFieldBottom + bottomMargin > visibleHeight -> {
                val overlap = (currentFieldBottom + bottomMargin) - visibleHeight
                (svLogin.scrollY + overlap).coerceIn(0, maxScrollY)
            }
            currentFieldTop < topMargin -> {
                val above = topMargin - currentFieldTop
                (svLogin.scrollY - above).coerceIn(0, maxScrollY)
            }
            else -> return
        }

        if (abs(svLogin.scrollY - targetScrollY) > dpToPx(4)) {
            svLogin.smoothScrollTo(0, targetScrollY)
        }
    }

    private fun dpToPx(dp: Int): Int {
        return (dp * resources.displayMetrics.density).toInt()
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