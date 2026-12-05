package com.example.attendly

import android.app.DatePickerDialog
import android.app.Dialog
import android.app.TimePickerDialog
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.ImageDecoder
import android.graphics.drawable.ColorDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.text.Editable
import android.text.InputFilter
import android.text.SpannableStringBuilder
import android.text.TextWatcher
import android.annotation.SuppressLint
import android.view.MotionEvent
import android.util.Base64
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.AppCompatButton
import androidx.cardview.widget.CardView
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import com.google.android.gms.tasks.Tasks
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.QuerySnapshot
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import java.util.concurrent.Executors
import kotlin.math.abs
import kotlin.math.max

class EventCreation : AppCompatActivity() {

    private class CapacityTooLowException(val liveCount: Int) : Exception()

    private lateinit var auth: FirebaseAuth
    private lateinit var db: FirebaseFirestore

    private lateinit var svEventCreation: ScrollView
    private lateinit var tvGreetings: TextView
    private lateinit var cvUploadImage: CardView
    private lateinit var ivEventPreview: ImageView
    private lateinit var btnRemoveImage: TextView
    private lateinit var llUploadPlaceholder: LinearLayout
    private lateinit var etEventName: EditText
    private lateinit var etCategory: EditText
    private lateinit var etDateTime: EditText
    private lateinit var etLocation: EditText
    private lateinit var etCapacity: EditText
    private lateinit var etDescription: EditText

    private lateinit var cvPublishButton: CardView
    private lateinit var tvPublishText: TextView
    private lateinit var pbPublishLoading: ProgressBar

    private lateinit var llEditActions: LinearLayout
    private lateinit var cvSaveChangesButton: CardView
    private lateinit var tvSaveText: TextView
    private lateinit var pbSaveLoading: ProgressBar
    private lateinit var cvCancelEditButton: CardView

    private var editEventId: String? = null
    private var existingImageBase64: String = ""
    private var existingImageName: String = ""
    private var existingCreatorId: String = ""
    private var existingJoinedCount: Int = 0
    private var imageRemovedInEdit: Boolean = false

    private var selectedImageUri: Uri? = null
    private var isSubmitting: Boolean = false
    private val imageExecutor = Executors.newSingleThreadExecutor()

    private val allowedMimeTypes = setOf(
        "image/jpeg",
        "image/jpg",
        "image/png",
        "image/webp",
        "image/heif",
        "image/heic"
    )

    // Automatically capitalizes the first non-whitespace character typed or pasted
    private val firstLetterCapFilter = InputFilter { source, start, end, dest, dstart, _ ->
        val hasLeadingChar = (0 until dstart).any { !dest[it].isWhitespace() }
        if (hasLeadingChar) return@InputFilter null

        var targetIndex = -1
        for (i in start until end) {
            if (!source[i].isWhitespace()) {
                targetIndex = i
                break
            }
        }

        if (targetIndex == -1 || !source[targetIndex].isLowerCase()) {
            return@InputFilter null
        }

        val updated = SpannableStringBuilder(source, start, end)
        val offsetInUpdated = targetIndex - start
        updated.replace(
            offsetInUpdated,
            offsetInUpdated + 1,
            source[targetIndex].uppercaseChar().toString()
        )
        updated
    }

    private val imagePickerLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == RESULT_OK) {
            val uri = result.data?.data
            if (uri != null) {
                val mimeType = contentResolver.getType(uri)
                if (mimeType == null || allowedMimeTypes.contains(mimeType.lowercase(Locale.US))) {
                    imageExecutor.execute {
                        val bitmap = decodeSampledBitmap(uri, maxDimension = 1600)
                        runOnUiThread {
                            if (isFinishing || isDestroyed) return@runOnUiThread
                            if (bitmap != null) {
                                showImageCropDialog(bitmap)
                            } else {
                                Toast.makeText(this, "Could not load selected image.", Toast.LENGTH_SHORT).show()
                            }
                        }
                    }
                } else {
                    Toast.makeText(
                        this,
                        "Invalid file. Please select a JPG, PNG, WEBP, or HEIF image.",
                        Toast.LENGTH_LONG
                    ).show()
                }
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        setContentView(R.layout.activity_event_creation)

        auth = FirebaseAuth.getInstance()
        db = FirebaseFirestore.getInstance()

        svEventCreation = findViewById(R.id.svEventCreation)
        tvGreetings = findViewById(R.id.tvGreetings)
        UserSession.username?.let { tvGreetings.text = "Hi, $it!" }

        cvUploadImage = findViewById(R.id.cvUploadImage)
        ivEventPreview = findViewById(R.id.ivEventPreview)
        btnRemoveImage = findViewById(R.id.btnRemoveImage)
        llUploadPlaceholder = findViewById(R.id.llUploadPlaceholder)
        etEventName = findViewById(R.id.etEventName)
        etCategory = findViewById(R.id.etCategory)
        etDateTime = findViewById(R.id.etDateTime)
        etLocation = findViewById(R.id.etLocation)
        etCapacity = findViewById(R.id.etCapacity)
        etDescription = findViewById(R.id.etDescription)

        cvPublishButton = findViewById(R.id.cvPublishButton)
        tvPublishText = findViewById(R.id.tvPublishText)
        pbPublishLoading = findViewById(R.id.pbPublishLoading)

        llEditActions = findViewById(R.id.llEditActions)
        cvSaveChangesButton = findViewById(R.id.cvSaveChangesButton)
        tvSaveText = findViewById(R.id.tvSaveText)
        pbSaveLoading = findViewById(R.id.pbSaveLoading)
        cvCancelEditButton = findViewById(R.id.cvCancelEditButton)

        val ivProfileIcon = findViewById<ImageView>(R.id.imageView)
        val cvBackButton = findViewById<View>(R.id.cvBackButton)

        btnRemoveImage.setOnClickListener {
            if (isSubmitting) return@setOnClickListener
            selectedImageUri = null
            imageRemovedInEdit = true
            ivEventPreview.setImageDrawable(null)
            ivEventPreview.visibility = View.GONE
            btnRemoveImage.visibility = View.GONE
            llUploadPlaceholder.visibility = View.VISIBLE
        }

        ivProfileIcon.setOnClickListener {
            startActivity(Intent(this, ProfilePage::class.java))
        }

        cvBackButton.setOnClickListener {
            if (!isSubmitting) finish()
        }

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (isSubmitting) {
                    Toast.makeText(
                        this@EventCreation,
                        "Please wait while saving...",
                        Toast.LENGTH_SHORT
                    ).show()
                } else {
                    finish()
                }
            }
        })

        cvUploadImage.setOnClickListener {
            if (!isSubmitting) {
                val intent = Intent(Intent.ACTION_GET_CONTENT).apply {
                    type = "image/*"
                    putExtra(
                        Intent.EXTRA_MIME_TYPES,
                        arrayOf("image/jpeg", "image/png", "image/webp", "image/heif", "image/heic")
                    )
                    addCategory(Intent.CATEGORY_OPENABLE)
                }
                imagePickerLauncher.launch(Intent.createChooser(intent, "Select Event Image"))
            }
        }

        etDateTime.setOnClickListener {
            if (!isSubmitting) {
                showDateAndTimePickers()
            }
        }

        cvPublishButton.setOnClickListener {
            publishEvent()
        }

        cvSaveChangesButton.setOnClickListener {
            saveEventChanges()
        }

        cvCancelEditButton.setOnClickListener {
            if (!isSubmitting) finish()
        }

        editEventId = intent.getStringExtra("EDIT_EVENT_ID")
        if (!editEventId.isNullOrEmpty()) {
            cvPublishButton.visibility = View.GONE
            llEditActions.visibility = View.VISIBLE
            loadEventForEditing(editEventId!!)
        }

        setupKeyboardInsets()
        setupAutoCapitalize()
        setupFieldBehaviors()
        setupDescriptionInnerScroll()
    }

    override fun onResume() {
        super.onResume()
        loadUsername()
    }

    override fun onDestroy() {
        super.onDestroy()
        imageExecutor.shutdown()
    }

    private fun setSubmittingState(loading: Boolean) {
        isSubmitting = loading

        cvPublishButton.isEnabled = !loading
        cvPublishButton.isClickable = !loading
        cvPublishButton.alpha = if (loading) 0.8f else 1f
        tvPublishText.visibility = if (loading) View.INVISIBLE else View.VISIBLE
        pbPublishLoading.visibility = if (loading) View.VISIBLE else View.GONE

        cvSaveChangesButton.isEnabled = !loading
        cvSaveChangesButton.isClickable = !loading
        cvSaveChangesButton.alpha = if (loading) 0.8f else 1f
        tvSaveText.visibility = if (loading) View.INVISIBLE else View.VISIBLE
        pbSaveLoading.visibility = if (loading) View.VISIBLE else View.GONE

        cvCancelEditButton.isEnabled = !loading
        cvCancelEditButton.isClickable = !loading
        cvCancelEditButton.alpha = if (loading) 0.6f else 1f
    }

    private fun loadEventForEditing(eventId: String) {
        setSubmittingState(true)

        db.collection("events").document(eventId).get()
            .addOnSuccessListener { doc ->
                setSubmittingState(false)
                if (doc == null || !doc.exists()) {
                    Toast.makeText(this, "Event not found.", Toast.LENGTH_SHORT).show()
                    finish()
                    return@addOnSuccessListener
                }

                etEventName.setText(doc.getString("name") ?: "")
                etCategory.setText(doc.getString("category") ?: "")
                etDateTime.setText(doc.getString("dateTime") ?: "")

                val loadedDateTime = doc.getString("dateTime") ?: ""
                if (EventDateUtils.isEventEnded(loadedDateTime)) {
                    Toast.makeText(this, "Ended events cannot be modified.", Toast.LENGTH_SHORT).show()
                    finish()
                    return@addOnSuccessListener
                }

                etLocation.setText(doc.getString("location") ?: "")
                etCapacity.setText((doc.getLong("capacity")?.toInt() ?: 1).toString())
                etDescription.setText(doc.getString("description") ?: "")

                val joinedUsers = (doc.get("joinedUsers") as? List<*>)
                    ?.filterIsInstance<String>()
                    ?: emptyList()
                existingJoinedCount = joinedUsers.size
                existingCreatorId = doc.getString("creatorId") ?: ""
                existingImageName = doc.getString("imageName") ?: ""
                existingImageBase64 = doc.getString("imageBase64") ?: ""
                if (existingImageBase64.isNotEmpty()) {
                    imageExecutor.execute {
                        val bitmap = try {
                            val bytes = Base64.decode(existingImageBase64, Base64.DEFAULT)
                            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                        } catch (e: Exception) {
                            null
                        }
                        runOnUiThread {
                            if (isFinishing || isDestroyed) return@runOnUiThread
                            if (bitmap != null) {
                                ivEventPreview.setImageBitmap(bitmap)
                                ivEventPreview.visibility = View.VISIBLE
                                btnRemoveImage.visibility = View.VISIBLE
                                llUploadPlaceholder.visibility = View.GONE
                            }
                        }
                    }
                } else if (existingImageName.isNotEmpty()) {
                    val resId = resources.getIdentifier(existingImageName, "drawable", packageName)
                    if (resId != 0) {
                        ivEventPreview.setImageResource(resId)
                        ivEventPreview.visibility = View.VISIBLE
                        btnRemoveImage.visibility = View.VISIBLE
                        llUploadPlaceholder.visibility = View.GONE
                    }
                }
            }
            .addOnFailureListener {
                setSubmittingState(false)
                Toast.makeText(this, "Failed to load event details.", Toast.LENGTH_SHORT).show()
                finish()
            }
    }

    private fun checkCreatorScheduleConflict(
        uid: String,
        targetDateTime: String,
        excludeEventId: String?,
        onNoConflict: () -> Unit,
        onConflict: (conflictName: String, conflictDateTime: String) -> Unit,
        onError: () -> Unit
    ) {
        val joinedTask = db.collection("events").whereArrayContains("joinedUsers", uid).get()
        val createdTask = db.collection("events").whereEqualTo("creatorId", uid).get()

        Tasks.whenAllComplete(joinedTask, createdTask)
            .addOnSuccessListener {
                if (isFinishing || isDestroyed) return@addOnSuccessListener

                if (!joinedTask.isSuccessful && !createdTask.isSuccessful) {
                    onError()
                    return@addOnSuccessListener
                }

                val docsById = linkedMapOf<String, DocumentSnapshot>()
                if (joinedTask.isSuccessful) {
                    (joinedTask.result as? QuerySnapshot)?.documents?.forEach { docsById[it.id] = it }
                }
                if (createdTask.isSuccessful) {
                    (createdTask.result as? QuerySnapshot)?.documents?.forEach { docsById[it.id] = it }
                }

                val conflictDoc = docsById.values.firstOrNull { doc ->
                    doc.id != excludeEventId &&
                            EventDateUtils.hasTimeConflict(targetDateTime, doc.getString("dateTime") ?: "")
                }

                if (conflictDoc != null) {
                    val conflictName = conflictDoc.getString("name") ?: "another event"
                    val conflictTime = conflictDoc.getString("dateTime") ?: ""
                    onConflict(conflictName, conflictTime)
                } else {
                    onNoConflict()
                }
            }
            .addOnFailureListener {
                if (isFinishing || isDestroyed) return@addOnFailureListener
                onError()
            }
    }

    private fun publishEvent() {
        if (isSubmitting) return

        val currentUid = auth.currentUser?.uid
        if (currentUid == null) {
            Toast.makeText(this, "Failed to publish event. Please log in again.", Toast.LENGTH_SHORT).show()
            return
        }

        if (!validateAllFields()) {
            focusFirstInvalidField()
            return
        }

        val name = etEventName.text.toString().trim()
        val category = etCategory.text.toString().trim()
        val dateTime = etDateTime.text.toString().trim()
        val location = etLocation.text.toString().trim()
        val capacity = etCapacity.text.toString().trim().toInt()
        val description = etDescription.text.toString().trim()
        val imageUriToEncode = selectedImageUri

        setSubmittingState(true)

        NetworkManager.checkRealInternet { isOnline ->
            if (isFinishing || isDestroyed) return@checkRealInternet
            if (!isOnline) {
                setSubmittingState(false)
                NetworkManager.showOfflineDialogForActivity(this)
                return@checkRealInternet
            }

            checkCreatorScheduleConflict(
                uid = currentUid,
                targetDateTime = dateTime,
                excludeEventId = null,
                onConflict = { conflictName, conflictTime ->
                    setSubmittingState(false)
                    etDateTime.error = "Time conflicts with \"$conflictName\" ($conflictTime)"
                    svEventCreation.post { scrollToField(etDateTime) }
                    Toast.makeText(
                        this,
                        "Schedule conflict with \"$conflictName\" ($conflictTime)",
                        Toast.LENGTH_LONG
                    ).show()
                },
                onError = {
                    setSubmittingState(false)
                    Toast.makeText(
                        this,
                        "Could not verify schedule conflicts. Please try again.",
                        Toast.LENGTH_SHORT
                    ).show()
                },
                onNoConflict = {
                    imageExecutor.execute {
                        val imageBase64 = if (imageUriToEncode != null) {
                            encodeImageToBase64(imageUriToEncode)
                        } else {
                            ""
                        }

                        runOnUiThread {
                            if (isFinishing || isDestroyed) return@runOnUiThread

                            if (imageBase64 == null) {
                                setSubmittingState(false)
                                Toast.makeText(
                                    this,
                                    "Failed to process the selected image. Please re-select or remove it.",
                                    Toast.LENGTH_LONG
                                ).show()
                                return@runOnUiThread
                            }

                            val eventData = hashMapOf(
                                "name" to name,
                                "category" to category,
                                "dateTime" to dateTime,
                                "location" to location,
                                "description" to description,
                                "capacity" to capacity,
                                "joinedUsers" to listOf(currentUid),
                                "creatorId" to currentUid,
                                "imageName" to "",
                                "imageBase64" to imageBase64
                            )

                            db.collection("events")
                                .add(eventData)
                                .addOnSuccessListener {
                                    Toast.makeText(this, "Event published!", Toast.LENGTH_SHORT).show()
                                    val intent = Intent(this, MainPage::class.java).apply {
                                        putExtra("OPEN_TAB", "CREATED")
                                        flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
                                    }
                                    startActivity(intent)
                                    finish()
                                }
                                .addOnFailureListener {
                                    setSubmittingState(false)
                                    Toast.makeText(this, "Failed to publish event. Please try again.", Toast.LENGTH_SHORT).show()
                                }
                        }
                    }
                }
            )
        }
    }

    private fun saveEventChanges() {
        if (isSubmitting) return
        val id = editEventId ?: return

        if (!validateAllFields()) {
            focusFirstInvalidField()
            return
        }

        val name = etEventName.text.toString().trim()
        val category = etCategory.text.toString().trim()
        val dateTime = etDateTime.text.toString().trim()
        val location = etLocation.text.toString().trim()
        val capacity = etCapacity.text.toString().trim().toInt()
        val description = etDescription.text.toString().trim()
        val imageUriToEncode = selectedImageUri

        setSubmittingState(true)

        NetworkManager.checkRealInternet { isOnline ->
            if (isFinishing || isDestroyed) return@checkRealInternet
            if (!isOnline) {
                setSubmittingState(false)
                NetworkManager.showOfflineDialogForActivity(this)
                return@checkRealInternet
            }

            val currentUid = auth.currentUser?.uid
            if (currentUid == null) {
                setSubmittingState(false)
                Toast.makeText(this, "Please log in again.", Toast.LENGTH_SHORT).show()
                return@checkRealInternet
            }

            val performSave = {
                imageExecutor.execute {
                    val updatedImageBase64 = when {
                        imageUriToEncode != null -> encodeImageToBase64(imageUriToEncode)
                        imageRemovedInEdit -> ""
                        else -> existingImageBase64
                    }

                    runOnUiThread {
                        if (isFinishing || isDestroyed) return@runOnUiThread

                        if (updatedImageBase64 == null) {
                            setSubmittingState(false)
                            Toast.makeText(
                                this,
                                "Failed to process the selected image. Please re-select or remove it.",
                                Toast.LENGTH_LONG
                            ).show()
                            return@runOnUiThread
                        }

                        val updatedImageName =
                            if (imageUriToEncode != null || imageRemovedInEdit) "" else existingImageName

                        val updates = mapOf(
                            "name" to name,
                            "category" to category,
                            "dateTime" to dateTime,
                            "location" to location,
                            "description" to description,
                            "capacity" to capacity,
                            "imageName" to updatedImageName,
                            "imageBase64" to updatedImageBase64
                        )

                        val docRef = db.collection("events").document(id)
                        db.runTransaction { transaction ->
                            val snapshot = transaction.get(docRef)
                            if (!snapshot.exists()) {
                                throw IllegalStateException("Event no longer exists.")
                            }

                            val liveDateTime = snapshot.getString("dateTime") ?: ""
                            if (EventDateUtils.isEventEnded(liveDateTime)) {
                                throw IllegalStateException("This event has already ended and can no longer be modified.")
                            }

                            val liveJoinedCount = (snapshot.get("joinedUsers") as? List<*>)
                                ?.filterIsInstance<String>()
                                ?.size ?: 0

                            if (capacity < liveJoinedCount) {
                                throw CapacityTooLowException(liveJoinedCount)
                            }

                            transaction.update(docRef, updates)
                            null
                        }.addOnSuccessListener {
                            Toast.makeText(this, "Event updated!", Toast.LENGTH_SHORT).show()
                            finish()
                        }.addOnFailureListener { e ->
                            setSubmittingState(false)
                            if (e is CapacityTooLowException) {
                                existingJoinedCount = e.liveCount
                                etCapacity.error =
                                    "Capacity cannot be less than current attendees (${e.liveCount})"
                                etCapacity.requestFocus()
                                svEventCreation.post { scrollToField(etCapacity) }
                            } else {
                                val message = e.message ?: "Failed to save changes. Please try again."
                                Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
                            }
                        }
                    }
                }
            }

            // Skip personal schedule conflict check when an Admin edits someone else's or a premade event
            if (UserSession.isAdmin && existingCreatorId != currentUid) {
                performSave()
            } else {
                checkCreatorScheduleConflict(
                    uid = currentUid,
                    targetDateTime = dateTime,
                    excludeEventId = id,
                    onConflict = { conflictName, conflictTime ->
                        setSubmittingState(false)
                        etDateTime.error = "Time conflicts with \"$conflictName\" ($conflictTime)"
                        svEventCreation.post { scrollToField(etDateTime) }
                        Toast.makeText(
                            this,
                            "Schedule conflict with \"$conflictName\" ($conflictTime)",
                            Toast.LENGTH_LONG
                        ).show()
                    },
                    onError = {
                        setSubmittingState(false)
                        Toast.makeText(
                            this,
                            "Could not verify schedule conflicts. Please try again.",
                            Toast.LENGTH_SHORT
                        ).show()
                    },
                    onNoConflict = performSave
                )
            }
        }
    }

    private fun focusFirstInvalidField() {
        val fields = listOf(etEventName, etCategory, etDateTime, etLocation, etCapacity, etDescription)
        val firstInvalid = fields.firstOrNull { it.error != null } ?: return
        firstInvalid.requestFocus()
        svEventCreation.post { scrollToField(firstInvalid) }
    }

    private fun encodeImageToBase64(uri: Uri): String? {
        return try {
            val bitmap = decodeSampledBitmap(uri, maxDimension = 800) ?: return null
            val outputStream = ByteArrayOutputStream()
            val compressed = bitmap.compress(Bitmap.CompressFormat.JPEG, 75, outputStream)
            if (!compressed) return null
            Base64.encodeToString(outputStream.toByteArray(), Base64.NO_WRAP)
        } catch (e: Exception) {
            null
        }
    }

    private fun setupKeyboardInsets() {
        ViewCompat.setOnApplyWindowInsetsListener(svEventCreation) { view, insets ->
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

    private fun setupAutoCapitalize() {
        listOf(etEventName, etCategory, etLocation, etDescription).forEach { editText ->
            // Prepend filter while keeping existing XML filters (such as maxLength=600 on etDescription)
            editText.filters = arrayOf(firstLetterCapFilter, *editText.filters)
        }
    }

    private fun setupFieldBehaviors() {
        bindFocusAndTypingScroll(etEventName) { validateEventName() }
        bindFocusAndTypingScroll(etCategory) { validateCategory() }
        bindFocusAndTypingScroll(etLocation) { validateLocation() }
        bindFocusAndTypingScroll(etCapacity) { validateCapacity() }
        bindFocusAndTypingScroll(etDescription) { validateDescription() }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun setupDescriptionInnerScroll() {
        etDescription.setOnTouchListener { view, event ->
            val canScroll = view.canScrollVertically(-1) || view.canScrollVertically(1)
            if (canScroll) {
                view.parent.requestDisallowInterceptTouchEvent(true)
            }
            if (event.actionMasked == MotionEvent.ACTION_UP ||
                event.actionMasked == MotionEvent.ACTION_CANCEL
            ) {
                view.parent.requestDisallowInterceptTouchEvent(false)
            }
            false
        }
    }

    private fun bindFocusAndTypingScroll(editText: EditText, onFocusLostValidate: () -> Unit) {
        editText.setOnFocusChangeListener { _, hasFocus ->
            if (hasFocus) {
                svEventCreation.post { scrollToField(editText) }
            } else {
                onFocusLostValidate()
            }
        }

        editText.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) {
                if (editText.hasFocus()) {
                    svEventCreation.post { scrollToField(editText, onlyIfNeeded = true) }
                }
            }
        })
    }

    private fun scrollToField(editText: EditText, onlyIfNeeded: Boolean = false) {
        val contentChild = svEventCreation.getChildAt(0) ?: return
        val visibleHeight =
            svEventCreation.height - svEventCreation.paddingTop - svEventCreation.paddingBottom
        if (visibleHeight <= 0) return

        val scrollViewLoc = IntArray(2)
        val fieldLoc = IntArray(2)
        svEventCreation.getLocationInWindow(scrollViewLoc)
        editText.getLocationInWindow(fieldLoc)

        val currentFieldTop = fieldLoc[1] - scrollViewLoc[1]
        val fieldTopInContent = currentFieldTop + svEventCreation.scrollY

        // Keep enough space above the EditText so its label is visible below the status bar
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
            val isFarFromTarget = abs(svEventCreation.scrollY - targetScrollY) > dpToPx(24)
            if (!isBlockedByKeyboard && !isTooHigh && !isFarFromTarget) return
        }

        svEventCreation.smoothScrollTo(0, targetScrollY)
    }

    private fun dpToPx(dp: Int): Int {
        return (dp * resources.displayMetrics.density).toInt()
    }

    private fun loadUsername() {
        val cached = UserSession.username
        if (!cached.isNullOrEmpty()) {
            tvGreetings.text = "Hi, $cached!"
            return
        }

        val uid = auth.currentUser?.uid ?: return
        db.collection("users").document(uid).get()
            .addOnSuccessListener { document ->
                if (document != null && document.exists()) {
                    val username = document.getString("username")
                    if (!username.isNullOrEmpty()) {
                        UserSession.username = username
                        UserSession.role = document.getString("role") ?: "user"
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

                val today = Calendar.getInstance()
                val isToday = selectedYear == today.get(Calendar.YEAR) &&
                        selectedMonth == today.get(Calendar.MONTH) &&
                        selectedDay == today.get(Calendar.DAY_OF_MONTH)

                val dateFormat = SimpleDateFormat("MMM. d, yyyy", Locale.US)
                val formattedDate = dateFormat.format(pickedDate.time)

                showStartTimePicker(formattedDate, isToday)
            },
            year,
            month,
            day
        )

        // Prevent selecting past dates
        datePicker.datePicker.minDate = System.currentTimeMillis() - 1000
        datePicker.show()
    }

    private fun showStartTimePicker(formattedDate: String, isToday: Boolean) {
        val now = Calendar.getInstance()
        val defaultHour = if (isToday) now.get(Calendar.HOUR_OF_DAY) else 9
        val defaultMinute = if (isToday) (now.get(Calendar.MINUTE) + 1).coerceAtMost(59) else 0

        val startPicker = TimePickerDialog(
            this,
            { _, startHour, startMinute ->
                if (isToday) {
                    val currentNow = Calendar.getInstance()
                    val currentTotalMinutes =
                        (currentNow.get(Calendar.HOUR_OF_DAY) * 60) + currentNow.get(Calendar.MINUTE)
                    val selectedTotalMinutes = (startHour * 60) + startMinute

                    if (selectedTotalMinutes <= currentTotalMinutes) {
                        Toast.makeText(
                            this,
                            "Start time must be later than the current time",
                            Toast.LENGTH_SHORT
                        ).show()
                        showStartTimePicker(formattedDate, true)
                        return@TimePickerDialog
                    }
                }

                if (startHour == 23 && startMinute == 59) {
                    Toast.makeText(
                        this,
                        "Please choose an earlier start time so an end time can be set",
                        Toast.LENGTH_SHORT
                    ).show()
                    showStartTimePicker(formattedDate, isToday)
                    return@TimePickerDialog
                }

                showEndTimePicker(formattedDate, startHour, startMinute)
            },
            defaultHour,
            defaultMinute,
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
                    val selectedDateTime = "$formattedDate | $startFormatted - $endFormatted"
                    etDateTime.setText(selectedDateTime)
                    etDateTime.error = null

                    // Immediately warn the user if this time overlaps with an existing event
                    val currentUid = auth.currentUser?.uid
                    val isAdminEditingOthersEvent =
                        UserSession.isAdmin && !editEventId.isNullOrEmpty() && existingCreatorId != currentUid
                    if (currentUid != null && !isAdminEditingOthersEvent) {
                        checkCreatorScheduleConflict(
                            uid = currentUid,
                            targetDateTime = selectedDateTime,
                            excludeEventId = editEventId,
                            onNoConflict = {
                                if (etDateTime.text.toString().trim() == selectedDateTime) {
                                    etDateTime.error = null
                                }
                            },
                            onConflict = { conflictName, conflictTime ->
                                if (etDateTime.text.toString().trim() == selectedDateTime) {
                                    etDateTime.error = "Time conflicts with \"$conflictName\" ($conflictTime)"
                                    Toast.makeText(
                                        this,
                                        "Schedule conflict with \"$conflictName\" ($conflictTime)",
                                        Toast.LENGTH_LONG
                                    ).show()
                                }
                            },
                            onError = { /* Final check still runs on Publish / Save */ }
                        )
                    }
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

    private fun validateEventName(): Boolean {
        val text = etEventName.text.toString().trim()
        if (text.length < 3) {
            etEventName.error = "Event name must be at least 3 characters long"
            return false
        }
        etEventName.error = null
        return true
    }

    private fun validateCategory(): Boolean {
        val text = etCategory.text.toString().trim()
        if (text.length < 3) {
            etCategory.error = "Category must be at least 3 characters long"
            return false
        }
        etCategory.error = null
        return true
    }

    private fun validateLocation(): Boolean {
        val text = etLocation.text.toString().trim()
        if (text.length < 3) {
            etLocation.error = "Location must be at least 3 characters long"
            return false
        }
        etLocation.error = null
        return true
    }

    private fun validateCapacity(): Boolean {
        val text = etCapacity.text.toString().trim()
        val capacity = text.toIntOrNull()
        if (capacity == null || capacity < 5) {
            etCapacity.error = "Capacity must be at least 5"
            return false
        }
        if (editEventId != null && capacity < existingJoinedCount) {
            etCapacity.error = "Capacity cannot be less than current attendees ($existingJoinedCount)"
            return false
        }
        etCapacity.error = null
        return true
    }

    private fun validateDescription(): Boolean {
        val text = etDescription.text.toString().trim()
        if (text.isEmpty()) {
            etDescription.error = "Please enter a description"
            return false
        }
        if (text.length > 600) {
            etDescription.error = "Description must be 600 characters or fewer"
            return false
        }
        etDescription.error = null
        return true
    }

    private fun validateAllFields(): Boolean {
        val validName = validateEventName()
        val validCategory = validateCategory()
        val dateTimeText = etDateTime.text.toString().trim()
        val validDateTime = when {
            dateTimeText.isEmpty() -> {
                etDateTime.error = "Please select a date and time"
                false
            }
            EventDateUtils.isEventEnded(dateTimeText) -> {
                etDateTime.error = "This event date and time has already ended"
                false
            }
            EventDateUtils.isStartInPast(dateTimeText) -> {
                etDateTime.error = "Event start time must be in the future"
                false
            }
            else -> {
                etDateTime.error = null
                true
            }
        }
        val validLocation = validateLocation()
        val validCapacity = validateCapacity()
        val validDescription = validateDescription()

        return validName && validCategory && validDateTime && validLocation && validCapacity && validDescription
    }

    private fun decodeSampledBitmap(uri: Uri, maxDimension: Int): Bitmap? {
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                val source = ImageDecoder.createSource(contentResolver, uri)
                ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                    decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                    val width = info.size.width
                    val height = info.size.height
                    val largest = max(width, height)
                    if (largest > maxDimension) {
                        val scale = maxDimension.toFloat() / largest
                        decoder.setTargetSize((width * scale).toInt(), (height * scale).toInt())
                    }
                }
            } else {
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }

                var sampleSize = 1
                while (bounds.outWidth / sampleSize > maxDimension || bounds.outHeight / sampleSize > maxDimension) {
                    sampleSize *= 2
                }

                val options = BitmapFactory.Options().apply { inSampleSize = sampleSize }
                contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) }
            }
        } catch (e: Exception) {
            null
        }
    }

    private fun showImageCropDialog(bitmap: Bitmap) {
        val dialog = Dialog(this)
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
        dialog.setContentView(R.layout.dialog_crop_image)
        dialog.window?.apply {
            setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        }

        val cropView = dialog.findViewById<BannerCropView>(R.id.bannerCropView)
        val btnCancel = dialog.findViewById<AppCompatButton>(R.id.btnCropCancel)
        val btnApply = dialog.findViewById<AppCompatButton>(R.id.btnCropApply)

        // Match the exact aspect ratio of the banner box on screen
        val bannerAspectRatio = if (cvUploadImage.width > 0 && cvUploadImage.height > 0) {
            cvUploadImage.width.toFloat() / cvUploadImage.height.toFloat()
        } else {
            2f
        }
        cropView.setImage(bitmap, bannerAspectRatio)

        btnCancel.setOnClickListener {
            dialog.dismiss()
        }

        btnApply.setOnClickListener {
            val cropped = cropView.getCroppedBitmap()
            if (cropped != null) {
                btnApply.isEnabled = false
                imageExecutor.execute {
                    val savedUri = saveCroppedBitmapToCache(cropped)
                    runOnUiThread {
                        if (isFinishing || isDestroyed) return@runOnUiThread
                        if (savedUri != null) {
                            selectedImageUri = savedUri
                            imageRemovedInEdit = false
                            ivEventPreview.setImageBitmap(cropped)
                            ivEventPreview.visibility = View.VISIBLE
                            btnRemoveImage.visibility = View.VISIBLE
                            llUploadPlaceholder.visibility = View.GONE
                        } else {
                            Toast.makeText(this, "Failed to save cropped image.", Toast.LENGTH_SHORT).show()
                        }
                        dialog.dismiss()
                    }
                }
            } else {
                dialog.dismiss()
            }
        }

        dialog.show()
    }

    private fun saveCroppedBitmapToCache(bitmap: Bitmap): Uri? {
        return try {
            val file = File(cacheDir, "cropped_event_banner_${System.currentTimeMillis()}.jpg")
            FileOutputStream(file).use { out ->
                bitmap.compress(Bitmap.CompressFormat.JPEG, 90, out)
            }
            Uri.fromFile(file)
        } catch (e: Exception) {
            null
        }
    }
}