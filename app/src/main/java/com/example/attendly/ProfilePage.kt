package com.example.attendly

import android.app.Dialog
import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.view.Window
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

class ProfilePage : AppCompatActivity() {

    private lateinit var auth: FirebaseAuth
    private lateinit var db: FirebaseFirestore
    private lateinit var etFullName: EditText
    private lateinit var etUsername: EditText
    private lateinit var etAge: EditText
    private lateinit var spGender: Spinner
    private lateinit var tvAccount: TextView
    private lateinit var btnSaveChanges: Button

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_profile_page)

        auth = FirebaseAuth.getInstance()
        db = FirebaseFirestore.getInstance()

        etFullName = findViewById(R.id.etProfileFullName)
        etUsername = findViewById(R.id.etProfileUsername)
        etAge = findViewById(R.id.etProfileAge)
        spGender = findViewById(R.id.spProfileGender)
        tvAccount = findViewById(R.id.tvProfileAccount)
        btnSaveChanges = findViewById(R.id.btnSaveChanges)

        // Pre-fill cached username immediately if available
        UserSession.username?.let { etUsername.setText(it) }

        val btnLogout = findViewById<Button>(R.id.btnLogout)
        val btnBack = findViewById<Button>(R.id.btnBack)

        setupGenderSpinner(spGender)
        loadUserProfile()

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

    private fun loadUserProfile() {
        val uid = auth.currentUser?.uid ?: return

        db.collection("users").document(uid).get()
            .addOnSuccessListener { document ->
                if (document != null && document.exists()) {
                    etFullName.setText(document.getString("fullName") ?: "")

                    val username = document.getString("username") ?: ""
                    etUsername.setText(username)
                    if (username.isNotEmpty()) {
                        UserSession.username = username
                    }

                    val age = document.getLong("age")
                    etAge.setText(age?.toString() ?: "")

                    val savedGender = document.getString("gender") ?: ""
                    val genderOptions = resources.getStringArray(R.array.gender_options)
                    val genderIndex = genderOptions.indexOfFirst { it.equals(savedGender, ignoreCase = true) }
                    if (genderIndex > 0) {
                        spGender.setSelection(genderIndex)
                    }

                    val role = document.getString("role") ?: "user"
                    tvAccount.text = if (role.equals("admin", ignoreCase = true)) "Admin" else "Regular"
                }
            }
            .addOnFailureListener { e ->
                Toast.makeText(this, "Failed to load profile: ${e.message}", Toast.LENGTH_SHORT).show()
            }
    }

    private fun saveProfileChanges() {
        val uid = auth.currentUser?.uid ?: return

        val fullName = etFullName.text.toString().trim()
        val username = etUsername.text.toString().trim()
        val ageText = etAge.text.toString().trim()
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

        // 3. Age validation
        val age = ageText.toIntOrNull()
        if (age == null || age <= 0 || age > 120) {
            etAge.error = "Please enter a valid positive age"
            etAge.requestFocus()
            return
        }

        // 4. Gender validation
        if (spGender.selectedItemPosition == 0) {
            Toast.makeText(this, "Please select a gender option", Toast.LENGTH_SHORT).show()
            return
        }

        btnSaveChanges.isEnabled = false

        val updates = mapOf(
            "fullName" to fullName,
            "username" to username,
            "age" to age,
            "gender" to gender
        )

        db.collection("users").document(uid)
            .update(updates)
            .addOnSuccessListener {
                UserSession.username = username
                btnSaveChanges.isEnabled = true
                Toast.makeText(this, "Profile updated!", Toast.LENGTH_SHORT).show()
            }
            .addOnFailureListener { e ->
                btnSaveChanges.isEnabled = true
                Toast.makeText(this, "Update failed: ${e.message}", Toast.LENGTH_LONG).show()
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
            UserSession.username = null
            dialog.dismiss()
            val intent = Intent(this, MainActivity::class.java)
            intent.flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
            startActivity(intent)
            finish()
        }
        dialog.show()
    }
}