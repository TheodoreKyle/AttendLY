package com.example.attendly

import android.app.DatePickerDialog
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.text.method.HideReturnsTransformationMethod
import android.text.method.PasswordTransformationMethod
import android.util.Patterns
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.ImageButton
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.res.ResourcesCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import java.util.Calendar
import kotlin.math.abs

class RegisterAccount : AppCompatActivity() {

    private lateinit var auth: FirebaseAuth
    private lateinit var db: FirebaseFirestore
    private lateinit var svRegisterAccount: ScrollView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        setContentView(R.layout.register_account)

        auth = FirebaseAuth.getInstance()
        db = FirebaseFirestore.getInstance()

        svRegisterAccount = findViewById(R.id.svRegisterAccount)
        val etFullName = findViewById<EditText>(R.id.etFullName)
        val etUsername = findViewById<EditText>(R.id.etUsername)
        val etDob = findViewById<EditText>(R.id.etDob)
        val tvCalculatedAge = findViewById<TextView>(R.id.tvCalculatedAge)
        val spGender = findViewById<Spinner>(R.id.spGender)
        val etEmail = findViewById<EditText>(R.id.etEmail)
        val etPassword = findViewById<EditText>(R.id.etPassword)
        val etConfirmPassword = findViewById<EditText>(R.id.etConfirmPassword)
        val btnTogglePassword = findViewById<ImageButton>(R.id.btnTogglePassword)
        val btnToggleConfirmPassword = findViewById<ImageButton>(R.id.btnToggleConfirmPassword)

        setupPasswordToggle(etPassword, btnTogglePassword)
        setupPasswordToggle(etConfirmPassword, btnToggleConfirmPassword)
        setupKeyboardInsets()
        listOf(etFullName, etUsername, etEmail, etPassword, etConfirmPassword).forEach {
            bindFocusAndTypingScroll(it)
        }

        val btnCreate = findViewById<Button>(R.id.createAccount)
        val btnLogin = findViewById<TextView>(R.id.btnLogin)

        setupGenderSpinner(spGender)

        etDob.setOnClickListener {
            showDobPicker(etDob, tvCalculatedAge)
        }

        btnLogin.setOnClickListener {
            startActivity(Intent(this, MainActivity::class.java))
            finish()
        }

        btnCreate.setOnClickListener {
            val fullName = etFullName.text.toString().trim().replace(Regex("\\s+"), " ")
            val username = etUsername.text.toString().trim()
            val dob = etDob.text.toString().trim()
            val gender = spGender.selectedItem.toString()
            val email = etEmail.text.toString().trim()
            val password = etPassword.text.toString()
            val confirmPassword = etConfirmPassword.text.toString()

            // 1. Full Name validation (letters, spaces, ñ/Ñ only; must start with uppercase)
            val fullNameRegex = Regex("^[A-ZÑ][a-zA-ZñÑ\\s]*$")
            if (fullName.isEmpty() || !fullNameRegex.matches(fullName)) {
                etFullName.error = "Must start with a capital letter and contain letters only (ñ/Ñ allowed)"
                etFullName.requestFocus()
                return@setOnClickListener
            }

            // 2. Username validation (letters and numbers only)
            val usernameRegex = Regex("^[a-zA-Z0-9]+$")
            if (username.isEmpty() || !usernameRegex.matches(username)) {
                etUsername.error = "Username must contain letters and numbers only"
                etUsername.requestFocus()
                return@setOnClickListener
            }

            // 3. Date of Birth validation (must produce valid age 1..120)
            val age = DateOfBirthUtils.calculateAge(dob)
            if (dob.isEmpty() || age == null || !DateOfBirthUtils.isValidDob(dob)) {
                etDob.error = "Please select a valid date of birth"
                Toast.makeText(this, "Please select a valid date of birth", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }

            // 4. Gender validation
            if (spGender.selectedItemPosition == 0) {
                Toast.makeText(this, "Please select a gender option", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }

            // 5. Email validation
            if (email.isEmpty() || !Patterns.EMAIL_ADDRESS.matcher(email).matches()) {
                etEmail.error = "Please enter a valid email address"
                etEmail.requestFocus()
                return@setOnClickListener
            }

            // 6. Password validation
            if (password.length < 6) {
                etPassword.error = "Password must be at least 6 characters"
                etPassword.requestFocus()
                return@setOnClickListener
            }

            // 6b. Confirm Password validation
            if (confirmPassword.isEmpty()) {
                etConfirmPassword.error = "Please confirm your password"
                etConfirmPassword.requestFocus()
                return@setOnClickListener
            }

            if (confirmPassword != password) {
                etConfirmPassword.error = "Passwords do not match. Please re-enter."
                etConfirmPassword.requestFocus()
                return@setOnClickListener
            }

            btnCreate.isEnabled = false

            // 7. Verify internet and check for duplicate Full Name / Username before creating Auth account
            NetworkManager.checkRealInternet { isOnline ->
                if (isFinishing || isDestroyed) return@checkRealInternet
                if (!isOnline) {
                    btnCreate.isEnabled = true
                    NetworkManager.showOfflineDialogForActivity(this)
                    return@checkRealInternet
                }

                db.collection("users").get()
                    .addOnSuccessListener { snapshots ->
                        var fullNameTaken = false
                        var usernameTaken = false

                        for (doc in snapshots.documents) {
                            val existingFullName = doc.getString("fullName")
                                ?.trim()
                                ?.replace(Regex("\\s+"), " ")
                            val existingUsername = doc.getString("username")?.trim()

                            if (existingFullName.equals(fullName, ignoreCase = true)) {
                                fullNameTaken = true
                            }
                            if (existingUsername.equals(username, ignoreCase = true)) {
                                usernameTaken = true
                            }
                        }

                        if (fullNameTaken || usernameTaken) {
                            btnCreate.isEnabled = true
                            if (fullNameTaken) {
                                etFullName.error = "This full name is already registered. Please re-enter."
                            }
                            if (usernameTaken) {
                                etUsername.error = "This username is already taken. Please enter another."
                            }
                            if (fullNameTaken) {
                                etFullName.requestFocus()
                            } else {
                                etUsername.requestFocus()
                            }
                            return@addOnSuccessListener
                        }

                        // 8. Create Firebase Auth account
                        auth.createUserWithEmailAndPassword(email, password)
                            .addOnCompleteListener(this) { task ->
                                if (task.isSuccessful) {
                                    val createdUser = auth.currentUser
                                    val uid = createdUser?.uid
                                    if (createdUser != null && uid != null) {
                                        val userData = hashMapOf(
                                            "fullName" to fullName,
                                            "username" to username,
                                            "dateOfBirth" to dob,
                                            "age" to age,
                                            "gender" to gender,
                                            "email" to email,
                                            "role" to "user"
                                        )

                                        // 9. Save profile to Firestore under users/{uid}
                                        db.collection("users").document(uid)
                                            .set(userData)
                                            .addOnSuccessListener {
                                                UserSession.username = username
                                                UserSession.role = "user"
                                                Toast.makeText(this, "Account created!", Toast.LENGTH_SHORT).show()
                                                val intent = Intent(this, MainPage::class.java)
                                                intent.flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
                                                startActivity(intent)
                                                finish()
                                            }
                                            .addOnFailureListener { e ->
                                                createdUser.delete().addOnCompleteListener {
                                                    auth.signOut()
                                                    UserSession.clear()
                                                    btnCreate.isEnabled = true
                                                    Toast.makeText(
                                                        this,
                                                        "Failed to save profile. Please try again. (${e.message})",
                                                        Toast.LENGTH_LONG
                                                    ).show()
                                                }
                                            }
                                    } else {
                                        btnCreate.isEnabled = true
                                        Toast.makeText(this, "Registration failed. Please try again.", Toast.LENGTH_LONG).show()
                                    }
                                } else {
                                    btnCreate.isEnabled = true
                                    Toast.makeText(this, "Registration failed: ${task.exception?.message}", Toast.LENGTH_LONG).show()
                                }
                            }
                    }
                    .addOnFailureListener { e ->
                        btnCreate.isEnabled = true
                        Toast.makeText(this, "Could not verify account details: ${e.message}", Toast.LENGTH_LONG).show()
                    }
            }
        }
    }

    private fun setupKeyboardInsets() {
        ViewCompat.setOnApplyWindowInsetsListener(svRegisterAccount) { view, insets ->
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
                svRegisterAccount.post { scrollToField(editText) }
            }
        }

        editText.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) {
                if (editText.hasFocus()) {
                    svRegisterAccount.post { scrollToField(editText, onlyIfNeeded = true) }
                }
            }
        })
    }

    private fun scrollToField(editText: EditText, onlyIfNeeded: Boolean = false) {
        val contentChild = svRegisterAccount.getChildAt(0) ?: return
        val visibleHeight =
            svRegisterAccount.height - svRegisterAccount.paddingTop - svRegisterAccount.paddingBottom
        if (visibleHeight <= 0) return

        val scrollViewLoc = IntArray(2)
        val fieldLoc = IntArray(2)
        svRegisterAccount.getLocationInWindow(scrollViewLoc)
        editText.getLocationInWindow(fieldLoc)

        val currentFieldTop = fieldLoc[1] - scrollViewLoc[1]
        val fieldTopInContent = currentFieldTop + svRegisterAccount.scrollY

        var desiredTopOffset = maxOf((visibleHeight * 0.25f).toInt(), dpToPx(84))
        val bottomMargin = dpToPx(16)
        if (desiredTopOffset + editText.height + bottomMargin > visibleHeight) {
            desiredTopOffset =
                (visibleHeight - editText.height - bottomMargin).coerceAtLeast(dpToPx(42))
        }

        val maxScrollY = (contentChild.height - visibleHeight).coerceAtLeast(0)
        val targetScrollY = (fieldTopInContent - desiredTopOffset).coerceIn(0, maxScrollY)

        if (onlyIfNeeded) {
            val isBlockedByKeyboard = currentFieldTop + editText.height + bottomMargin > visibleHeight
            val isTooHigh = currentFieldTop < dpToPx(48)
            val isFarFromTarget = abs(svRegisterAccount.scrollY - targetScrollY) > dpToPx(24)
            if (!isBlockedByKeyboard && !isTooHigh && !isFarFromTarget) return
        }

        svRegisterAccount.smoothScrollTo(0, targetScrollY)
    }

    private fun dpToPx(dp: Int): Int {
        return (dp * resources.displayMetrics.density).toInt()
    }

    private fun showDobPicker(etDob: EditText, tvAge: TextView) {
        val existingCal = DateOfBirthUtils.parseDob(etDob.text.toString())
        val initialCal = existingCal ?: Calendar.getInstance().apply {
            add(Calendar.YEAR, -18)
        }

        val picker = DatePickerDialog(
            this,
            { _, selectedYear, selectedMonth, selectedDay ->
                val formatted = DateOfBirthUtils.formatDob(selectedYear, selectedMonth, selectedDay)
                val age = DateOfBirthUtils.calculateAge(formatted)
                if (age == null || !DateOfBirthUtils.isValidDob(formatted)) {
                    Toast.makeText(this, "Please select a valid date of birth", Toast.LENGTH_SHORT).show()
                } else {
                    etDob.setText(formatted)
                    etDob.error = null
                    tvAge.text = "Age: $age"
                }
            },
            initialCal.get(Calendar.YEAR),
            initialCal.get(Calendar.MONTH),
            initialCal.get(Calendar.DAY_OF_MONTH)
        )

        // Allow ages between 1 and 120 years old
        val maxCal = Calendar.getInstance().apply { add(Calendar.YEAR, -1) }
        val minCal = Calendar.getInstance().apply { add(Calendar.YEAR, -120) }
        picker.datePicker.maxDate = maxCal.timeInMillis
        picker.datePicker.minDate = minCal.timeInMillis
        picker.show()
    }

    private fun setupGenderSpinner(spinner: Spinner) {
        val options = resources.getStringArray(R.array.gender_options)
        val jerseyFont = ResourcesCompat.getFont(this, R.font.jersey10)

        val adapter = object : ArrayAdapter<String>(this, android.R.layout.simple_spinner_item, options) {
            override fun isEnabled(position: Int): Boolean {
                return position != 0
            }

            override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
                val view = super.getView(position, convertView, parent) as TextView
                view.typeface = jerseyFont
                view.textSize = 22f
                view.setTextColor(if (position == 0) Color.parseColor("#4A6B7C") else Color.WHITE)
                view.setPadding(24, 0, 24, 0)
                return view
            }

            override fun getDropDownView(position: Int, convertView: View?, parent: ViewGroup): View {
                val view = super.getDropDownView(position, convertView, parent) as TextView
                view.typeface = jerseyFont
                view.textSize = 22f
                view.setPadding(32, 24, 32, 24)
                view.setTextColor(if (position == 0) Color.parseColor("#4A6B7C") else Color.WHITE)
                return view
            }
        }
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
        spinner.adapter = adapter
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
}