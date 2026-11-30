package com.example.attendly

import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.cardview.widget.CardView
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

class EventCreation : AppCompatActivity() {

    private lateinit var auth: FirebaseAuth
    private lateinit var db: FirebaseFirestore

    private lateinit var tvGreetings: TextView
    private lateinit var ivEventPreview: ImageView
    private lateinit var llUploadPlaceholder: LinearLayout
    private lateinit var etEventName: EditText
    private lateinit var etCategory: EditText
    private lateinit var etDateTime: EditText
    private lateinit var etLocation: EditText
    private lateinit var etCapacity: EditText
    private lateinit var etDescription: EditText

    private var selectedImageUri: Uri? = null

    private val allowedMimeTypes = setOf(
        "image/jpeg",
        "image/jpg",
        "image/png",
        "image/webp",
        "image/heif",
        "image/heic"
    )

    private val imagePickerLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            val mimeType = contentResolver.getType(uri)
            if (mimeType != null && allowedMimeTypes.contains(mimeType.lowercase(Locale.US))) {
                selectedImageUri = uri
                ivEventPreview.setImageURI(uri)
                ivEventPreview.visibility = View.VISIBLE
                llUploadPlaceholder.visibility = View.GONE
            } else {
                Toast.makeText(
                    this,
                    "Invalid file. Please select a JPG, PNG, WEBP, or HEIF image.",
                    Toast.LENGTH_LONG
                ).show()
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_event_creation)

        auth = FirebaseAuth.getInstance()
        db = FirebaseFirestore.getInstance()

        tvGreetings = findViewById(R.id.tvGreetings)
        ivEventPreview = findViewById(R.id.ivEventPreview)
        llUploadPlaceholder = findViewById(R.id.llUploadPlaceholder)
        etEventName = findViewById(R.id.etEventName)
        etCategory = findViewById(R.id.etCategory)
        etDateTime = findViewById(R.id.etDateTime)
        etLocation = findViewById(R.id.etLocation)
        etCapacity = findViewById(R.id.etCapacity)
        etDescription = findViewById(R.id.etDescription)

        val ivProfileIcon = findViewById<ImageView>(R.id.imageView)
        val cvBackButton = findViewById<CardView>(R.id.cvBackButton)
        val cvUploadImage = findViewById<CardView>(R.id.cvUploadImage)

        ivProfileIcon.setOnClickListener {
            startActivity(Intent(this, ProfilePage::class.java))
        }

        cvBackButton.setOnClickListener {
            finish()
        }

        cvUploadImage.setOnClickListener {
            imagePickerLauncher.launch(
                arrayOf("image/jpeg", "image/png", "image/webp", "image/heif", "image/heic")
            )
        }

        etDateTime.setOnClickListener {
            showDateAndTimePickers()
        }

        setupFieldValidations()
    }

    override fun onResume() {
        super.onResume()
        loadUsername()
    }

    private fun loadUsername() {
        val currentUser = auth.currentUser
        if (currentUser == null) {
            return
        }

        db.collection("users").document(currentUser.uid).get()
            .addOnSuccessListener { document ->
                if (document != null && document.exists()) {
                    val username = document.getString("username")
                    if (username != null && username.isNotEmpty()) {
                        tvGreetings.text = "Hi, $username!"
                    } else {
                        tvGreetings.text = "Hi, User!"
                    }
                }
            }
    }

    private fun showDateAndTimePickers() {
        val calendar = Calendar.getInstance()
        val year = calendar.get(Calendar.YEAR)
        val month = calendar.get(Calendar.MONTH)
        val day = calendar.get(Calendar.DAY_OF_MONTH)

        val datePicker = DatePickerDialog(
            this,
            { _, selectedYear, selectedMonth, selectedDay ->
                val pickedDate = Calendar.getInstance()
                pickedDate.set(selectedYear, selectedMonth, selectedDay)

                val dateFormat = SimpleDateFormat("MMM. d, yyyy", Locale.US)
                val formattedDate = dateFormat.format(pickedDate.time)

                showStartTimePicker(formattedDate)
            },
            year,
            month,
            day
        )

        // Prevent selecting past dates
        datePicker.datePicker.minDate = System.currentTimeMillis() - 1000
        datePicker.show()
    }

    private fun showStartTimePicker(formattedDate: String) {
        val startPicker = TimePickerDialog(
            this,
            { _, startHour, startMinute ->
                showEndTimePicker(formattedDate, startHour, startMinute)
            },
            9,
            0,
            false
        )
        startPicker.setTitle("Select Start Time")
        startPicker.show()
    }

    private fun showEndTimePicker(formattedDate: String, startHour: Int, startMinute: Int) {
        val defaultEndHour = if (startHour < 23) startHour + 1 else 23
        val endPicker = TimePickerDialog(
            this,
            { _, endHour, endMinute ->
                val startTotalMinutes = (startHour * 60) + startMinute
                val endTotalMinutes = (endHour * 60) + endMinute

                if (endTotalMinutes <= startTotalMinutes) {
                    Toast.makeText(
                        this,
                        "End time must be later than start time",
                        Toast.LENGTH_SHORT
                    ).show()
                } else {
                    val startFormatted = formatTime(startHour, startMinute)
                    val endFormatted = formatTime(endHour, endMinute)
                    etDateTime.setText("$formattedDate | $startFormatted - $endFormatted")
                    etDateTime.error = null
                }
            },
            defaultEndHour,
            startMinute,
            false
        )
        endPicker.setTitle("Select End Time")
        endPicker.show()
    }

    private fun formatTime(hourOfDay: Int, minute: Int): String {
        val amPm: String
        val hour12: Int

        if (hourOfDay == 0) {
            hour12 = 12
            amPm = "AM"
        } else if (hourOfDay < 12) {
            hour12 = hourOfDay
            amPm = "AM"
        } else if (hourOfDay == 12) {
            hour12 = 12
            amPm = "PM"
        } else {
            hour12 = hourOfDay - 12
            amPm = "PM"
        }

        val minuteFormatted = String.format(Locale.US, "%02d", minute)
        return "$hour12:$minuteFormatted$amPm"
    }

    private fun setupFieldValidations() {
        etEventName.setOnFocusChangeListener { _, hasFocus ->
            if (!hasFocus) {
                validateEventName()
            }
        }

        etCategory.setOnFocusChangeListener { _, hasFocus ->
            if (!hasFocus) {
                validateCategory()
            }
        }

        etLocation.setOnFocusChangeListener { _, hasFocus ->
            if (!hasFocus) {
                validateLocation()
            }
        }

        etCapacity.setOnFocusChangeListener { _, hasFocus ->
            if (!hasFocus) {
                validateCapacity()
            }
        }

        etDescription.setOnFocusChangeListener { _, hasFocus ->
            if (!hasFocus) {
                validateDescription()
            }
        }
    }

    private fun validateEventName(): Boolean {
        val text = etEventName.text.toString().trim()
        if (text.length < 3) {
            etEventName.error = "Event name must be at least 3 characters long"
            return false
        }
        if (!text[0].isUpperCase()) {
            etEventName.error = "First letter must be capitalized"
            return false
        }
        etEventName.error = null
        return true
    }

    private fun validateCategory(): Boolean {
        val text = etCategory.text.toString().trim()
        if (text.isEmpty() || !text[0].isUpperCase()) {
            etCategory.error = "First letter must be capitalized"
            return false
        }
        etCategory.error = null
        return true
    }

    private fun validateLocation(): Boolean {
        val text = etLocation.text.toString().trim()
        if (text.isEmpty() || !text[0].isUpperCase()) {
            etLocation.error = "First letter must be capitalized"
            return false
        }
        etLocation.error = null
        return true
    }

    private fun validateCapacity(): Boolean {
        val text = etCapacity.text.toString().trim()
        val capacity = text.toIntOrNull()
        if (capacity == null || capacity <= 0) {
            etCapacity.error = "Capacity must be a positive whole number"
            return false
        }
        etCapacity.error = null
        return true
    }

    private fun validateDescription(): Boolean {
        val text = etDescription.text.toString().trim()
        if (text.isEmpty() || !text[0].isUpperCase()) {
            etDescription.error = "First letter must be capitalized"
            return false
        }
        if (text.length > 600) {
            etDescription.error = "Description must be 600 characters or fewer"
            return false
        }
        etDescription.error = null
        return true
    }

    // Ready to be called once Publish functionality is added
    private fun validateAllFields(): Boolean {
        val validName = validateEventName()
        val validCategory = validateCategory()
        val validDateTime = if (etDateTime.text.toString().trim().isEmpty()) {
            etDateTime.error = "Please select a date and time"
            false
        } else {
            etDateTime.error = null
            true
        }
        val validLocation = validateLocation()
        val validCapacity = validateCapacity()
        val validDescription = validateDescription()

        return validName && validCategory && validDateTime && validLocation && validCapacity && validDescription
    }
}