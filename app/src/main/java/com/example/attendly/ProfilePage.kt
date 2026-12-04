package com.example.attendly

import android.app.DatePickerDialog
import android.app.Dialog
import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.res.ResourcesCompat
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import java.util.Calendar

class ProfilePage : AppCompatActivity() {

    private lateinit var auth: FirebaseAuth
    private lateinit var db: FirebaseFirestore
    private lateinit var etFullName: EditText
    private lateinit var etUsername: EditText
    private lateinit var etDob: EditText
    private lateinit var tvProfileAge: TextView
    private lateinit var spGender: Spinner
    private lateinit var tvAccount: TextView
    private lateinit var btnSaveChanges: Button

    private var originalFullName: String = ""
    private var originalUsername: String = ""
    private var originalDob: String = ""
    private var originalGender: String = ""
    private var isProfileLoaded: Boolean = false
    private var isSaving: Boolean = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_profile_page)

        auth = FirebaseAuth.getInstance()
        db = FirebaseFirestore.getInstance()

        etFullName = findViewById(R.id.etProfileFullName)
        etUsername = findViewById(R.id.etProfileUsername)
        etDob = findViewById(R.id.etProfileDob)
        tvProfileAge = findViewById(R.id.tvProfileAge)
        spGender = findViewById(R.id.spProfileGender)
        tvAccount = findViewById(R.id.tvProfileAccount)
        btnSaveChanges = findViewById(R.id.btnSaveChanges)

        // Disable Save Changes until profile loads and an actual edit is made
        updateSaveButtonState()

        // Pre-fill cached username immediately if available
        UserSession.username?.let { etUsername.setText(it) }

        val btnLogout = findViewById<Button>(R.id.btnLogout)
        val btnBack = findViewById<Button>(R.id.btnBack)

        setupGenderSpinner(spGender)
        setupChangeListeners()
        loadUserProfile()

        etDob.setOnClickListener {
            if (!isSaving) showDobPicker()
        }

        btnSaveChanges.setOnClickListener {
            saveProfileChanges()
        }

        btnLogout.setOnClickListener {
            showLogoutDialog()
        }

        btnBack.setOnClickListener {
            finish()
        }
    }

    private fun showDobPicker() {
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
                    tvProfileAge.text = "Age: $age"
                    updateSaveButtonState()
                }
            },
            initialCal.get(Calendar.YEAR),
            initialCal.get(Calendar.MONTH),
            initialCal.get(Calendar.DAY_OF_MONTH)
        )

        val maxCal = Calendar.getInstance().apply { add(Calendar.YEAR, -1) }
        val minCal = Calendar.getInstance().apply { add(Calendar.YEAR, -120) }
        picker.datePicker.maxDate = maxCal.timeInMillis
        picker.datePicker.minDate = minCal.timeInMillis
        picker.show()
    }

    private fun setupChangeListeners() {
        val watcher = object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) {
                updateSaveButtonState()
            }
        }

        etFullName.addTextChangedListener(watcher)
        etUsername.addTextChangedListener(watcher)
        etDob.addTextChangedListener(watcher)

        spGender.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                updateSaveButtonState()
            }

            override fun onNothingSelected(parent: AdapterView<*>?) {}
        }
    }

    private fun hasUnsavedChanges(): Boolean {
        if (!isProfileLoaded) return false

        val currentFullName = etFullName.text.toString().trim().replace(Regex("\\s+"), " ")
        val currentUsername = etUsername.text.toString().trim()
        val currentDob = etDob.text.toString().trim()
        val currentGender = spGender.selectedItem?.toString() ?: ""

        return currentFullName != originalFullName ||
                currentUsername != originalUsername ||
                currentDob != originalDob ||
                !currentGender.equals(originalGender, ignoreCase = true)
    }

    private fun updateSaveButtonState() {
        val canSave = hasUnsavedChanges() && !isSaving
        btnSaveChanges.isEnabled = canSave
        btnSaveChanges.isClickable = canSave
        btnSaveChanges.alpha = if (canSave) 1f else 0.5f
    }

    private fun loadUserProfile() {
        val uid = auth.currentUser?.uid ?: return

        db.collection("users").document(uid).get()
            .addOnSuccessListener { document ->
                if (document != null && document.exists()) {
                    originalFullName = (document.getString("fullName") ?: "")
                        .trim()
                        .replace(Regex("\\s+"), " ")
                    originalUsername = (document.getString("username") ?: "").trim()
                    originalDob = (document.getString("dateOfBirth") ?: "").trim()

                    etFullName.setText(originalFullName)
                    etUsername.setText(originalUsername)
                    if (originalUsername.isNotEmpty()) {
                        UserSession.username = originalUsername
                    }
                    etDob.setText(originalDob)

                    // Dynamically compute age from dateOfBirth (or fall back to legacy age field)
                    val dynamicAge = DateOfBirthUtils.calculateAge(originalDob)
                    val legacyAge = document.getLong("age")?.toInt()
                    val displayAge = dynamicAge ?: legacyAge
                    tvProfileAge.text = if (displayAge != null) "Age: $displayAge" else "Age: --"

                    val savedGender = document.getString("gender") ?: ""
                    val genderOptions = resources.getStringArray(R.array.gender_options)
                    val genderIndex = genderOptions.indexOfFirst { it.equals(savedGender, ignoreCase = true) }
                    if (genderIndex > 0) {
                        spGender.setSelection(genderIndex, false)
                    }
                    originalGender = spGender.selectedItem?.toString() ?: ""

                    val role = document.getString("role") ?: "user"
                    UserSession.role = role
                    tvAccount.text = if (role.equals("admin", ignoreCase = true)) "Admin" else "Regular"

                    isProfileLoaded = true
                    updateSaveButtonState()
                }
            }
            .addOnFailureListener { e ->
                Toast.makeText(this, "Failed to load profile: ${e.message}", Toast.LENGTH_SHORT).show()
            }
    }

    private fun saveProfileChanges() {
        if (!hasUnsavedChanges() || isSaving) return

        val uid = auth.currentUser?.uid ?: return

        val fullName = etFullName.text.toString().trim().replace(Regex("\\s+"), " ")
        val username = etUsername.text.toString().trim()
        val dob = etDob.text.toString().trim()
        val gender = spGender.selectedItem.toString()

        // 1. Full Name validation
        val fullNameRegex = Regex("^[A-ZÑ][a-zA-ZñÑ\\s]*$")
        if (fullName.isEmpty() || !fullNameRegex.matches(fullName)) {
            etFullName.error = "Must start with a capital letter and contain letters only (ñ/Ñ allowed)"
            etFullName.requestFocus()
            return
        }

        // 2. Username validation
        val usernameRegex = Regex("^[a-zA-Z0-9]+$")
        if (username.isEmpty() || !usernameRegex.matches(username)) {
            etUsername.error = "Username must contain letters and numbers only"
            etUsername.requestFocus()
            return
        }

        // 3. Date of Birth validation
        val age = DateOfBirthUtils.calculateAge(dob)
        if (dob.isEmpty() || age == null || !DateOfBirthUtils.isValidDob(dob)) {
            etDob.error = "Please select a valid date of birth"
            Toast.makeText(this, "Please select a valid date of birth", Toast.LENGTH_SHORT).show()
            return
        }

        // 4. Gender validation
        if (spGender.selectedItemPosition == 0) {
            Toast.makeText(this, "Please select a gender option", Toast.LENGTH_SHORT).show()
            return
        }

        isSaving = true
        updateSaveButtonState()

        NetworkManager.checkRealInternet { isOnline ->
            if (isFinishing || isDestroyed) return@checkRealInternet
            if (!isOnline) {
                isSaving = false
                updateSaveButtonState()
                NetworkManager.showOfflineDialogForActivity(this)
                return@checkRealInternet
            }

            // Check other users for duplicate Full Name / Username
            db.collection("users").get()
                .addOnSuccessListener { snapshots ->
                    var fullNameTaken = false
                    var usernameTaken = false

                    for (doc in snapshots.documents) {
                        if (doc.id == uid) continue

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
                        isSaving = false
                        updateSaveButtonState()
                        if (fullNameTaken) {
                            etFullName.error = "This full name is already used by another account. Please re-enter."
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

                    val updates = mapOf(
                        "fullName" to fullName,
                        "username" to username,
                        "dateOfBirth" to dob,
                        "age" to age,
                        "gender" to gender
                    )

                    db.collection("users").document(uid)
                        .update(updates)
                        .addOnSuccessListener {
                            originalFullName = fullName
                            originalUsername = username
                            originalDob = dob
                            originalGender = gender
                            UserSession.username = username

                            isSaving = false
                            updateSaveButtonState()
                            Toast.makeText(this, "Profile updated!", Toast.LENGTH_SHORT).show()
                        }
                        .addOnFailureListener { e ->
                            isSaving = false
                            updateSaveButtonState()
                            Toast.makeText(this, "Update failed: ${e.message}", Toast.LENGTH_LONG).show()
                        }
                }
                .addOnFailureListener { e ->
                    isSaving = false
                    updateSaveButtonState()
                    Toast.makeText(this, "Could not verify profile details: ${e.message}", Toast.LENGTH_LONG).show()
                }
        }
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
                view.textSize = 24f
                view.setTextColor(if (position == 0) Color.parseColor("#4A6B7C") else Color.WHITE)
                view.setPadding(8, 0, 8, 0)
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

    private fun showLogoutDialog() {
        val dialog = Dialog(this)
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
        dialog.setContentView(R.layout.dialog_logout)

        dialog.window?.apply {
            setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        }

        val btnCancel = dialog.findViewById<Button>(R.id.btnDialogCancel)
        val btnConfirmLogout = dialog.findViewById<Button>(R.id.btnDialogLogout)

        btnCancel.setOnClickListener {
            dialog.dismiss()
        }

        btnConfirmLogout.setOnClickListener {
            auth.signOut()
            UserSession.clear()
            dialog.dismiss()
            val intent = Intent(this, MainActivity::class.java)
            intent.flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
            startActivity(intent)
            finish()
        }
        dialog.show()
    }
}