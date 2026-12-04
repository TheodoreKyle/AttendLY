package com.example.attendly

import android.app.Dialog
import android.content.Intent
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.os.Bundle
import android.util.Base64
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import android.widget.ScrollView
import android.view.Gravity
import androidx.appcompat.app.AlertDialog
import androidx.core.content.res.ResourcesCompat
import com.google.android.gms.tasks.Tasks
import com.google.firebase.firestore.DocumentSnapshot
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.AppCompatButton
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import java.util.concurrent.Executors

class EventsPage : AppCompatActivity() {
    private lateinit var auth: FirebaseAuth
    private lateinit var db: FirebaseFirestore

    private lateinit var tvGreetings: TextView
    private lateinit var ivEventBanner: ImageView
    private lateinit var tvNoImagePlaceholder: TextView
    private lateinit var tvEventTitle: TextView
    private lateinit var tvCategory: TextView
    private lateinit var tvLocation: TextView
    private lateinit var tvDateTime: TextView
    private lateinit var tvCapacity: TextView
    private lateinit var tvEventDescription: TextView

    private lateinit var flJoinContainer: FrameLayout
    private lateinit var btnJoin: AppCompatButton
    private lateinit var pbJoinLoading: ProgressBar

    private lateinit var llCreatorActions: LinearLayout
    private lateinit var btnDeleteEvent: AppCompatButton
    private lateinit var btnModifyEvent: AppCompatButton
    private lateinit var tvViewAttendees: TextView

    private var currentJoinedUserIds: List<String> = emptyList()
    private var currentCreatorId: String = ""
    private var currentEventDateTime: String = ""
    private var conflictingEventName: String? = null
    private var conflictingEventTime: String? = null
    private var eventId: String? = null
    private var eventListener: ListenerRegistration? = null
    private var isUserJoined: Boolean = false
    private var isCreator: Boolean = false
    private var isEventEnded: Boolean = false
    private var currentCount: Int = 0
    private var maxCapacity: Int = 0
    private var isUpdatingJoin: Boolean = false
    private var isDeletingEvent: Boolean = false
    private var isOpeningModify: Boolean = false
    private var hasLoadedEvent: Boolean = false

    private var lastBannerKey: String? = null
    private val imageExecutor = Executors.newSingleThreadExecutor()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_events_page)

        auth = FirebaseAuth.getInstance()
        db = FirebaseFirestore.getInstance()

        tvGreetings = findViewById(R.id.tvGreetings)
        UserSession.username?.let { tvGreetings.text = "Hi, $it!" }

        ivEventBanner = findViewById(R.id.ivEventBanner)
        tvNoImagePlaceholder = findViewById(R.id.tvNoImagePlaceholder)
        tvEventTitle = findViewById(R.id.tvEventTitle)
        tvCategory = findViewById(R.id.tvCategory)
        tvLocation = findViewById(R.id.tvLocation)
        tvDateTime = findViewById(R.id.tvDateTime)
        tvCapacity = findViewById(R.id.tvCapacity)
        tvEventDescription = findViewById(R.id.tvEventDescription)

        flJoinContainer = findViewById(R.id.flJoinContainer)
        btnJoin = findViewById(R.id.btnJoin)
        pbJoinLoading = findViewById(R.id.pbJoinLoading)

        llCreatorActions = findViewById(R.id.llCreatorActions)
        btnDeleteEvent = findViewById(R.id.btnDeleteEvent)
        btnModifyEvent = findViewById(R.id.btnModifyEvent)

        val btnBack = findViewById<ImageButton>(R.id.Back)
        val ivProfileIcon = findViewById<ImageView>(R.id.imageView)

        btnBack.setOnClickListener { finish() }

        ivProfileIcon.setOnClickListener {
            startActivity(Intent(this, ProfilePage::class.java))
        }

        eventId = intent.getStringExtra("EVENT_ID")
        if (eventId.isNullOrEmpty()) {
            Toast.makeText(this, "Event not found", Toast.LENGTH_SHORT).show()
            finish()
            return
        }

        tvViewAttendees = findViewById(R.id.tvViewAttendees)

        val openAttendees = {
            if ((isCreator || UserSession.isAdmin) && hasLoadedEvent) {
                showAttendeesDialog()
            }
        }
        tvViewAttendees.setOnClickListener { openAttendees() }
        tvCapacity.setOnClickListener { openAttendees() }

        // Show loading state until initial event data arrives
        setJoinLoading(true)
        listenToEventDetails(eventId!!)

        btnJoin.setOnClickListener {
            toggleJoinEvent()
        }

        btnDeleteEvent.setOnClickListener {
            if (!isDeletingEvent && !isOpeningModify && (isCreator || UserSession.isAdmin)) {
                showDeleteConfirmationDialog()
            }
        }

        btnModifyEvent.setOnClickListener {
            val canModify = UserSession.isAdmin || (isCreator && !isEventEnded)
            if (!isDeletingEvent && !isOpeningModify && canModify && !eventId.isNullOrEmpty()) {
                isOpeningModify = true
                btnModifyEvent.isEnabled = false
                val intent = Intent(this, EventCreation::class.java)
                intent.putExtra("EDIT_EVENT_ID", eventId)
                startActivity(intent)
            }
        }
    }

    override fun onResume() {
        super.onResume()
        isOpeningModify = false
        btnModifyEvent.isEnabled = true
        loadUsername()
    }

    override fun onDestroy() {
        super.onDestroy()
        eventListener?.remove()
        imageExecutor.shutdown()
    }

    private fun loadUsername() {
        val cached = UserSession.username
        UserSession.role = document.getString("role") ?: "user"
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
                        tvGreetings.text = "Hi, $username!"
                    } else {
                        tvGreetings.text = "Hi, User!"
                    }
                }
            }
    }

    private fun showNoImagePlaceholder() {
        ivEventBanner.setImageDrawable(null)
        ivEventBanner.visibility = View.GONE
        tvNoImagePlaceholder.visibility = View.VISIBLE
    }

    private fun updateEventBanner(imageBase64: String, imageName: String) {
        val bannerKey = if (imageBase64.isNotEmpty()) "b64:$imageBase64" else "res:$imageName"
        if (bannerKey == lastBannerKey) return
        lastBannerKey = bannerKey

        if (imageBase64.isNotEmpty()) {
            imageExecutor.execute {
                val bitmap = try {
                    val bytes = Base64.decode(imageBase64, Base64.DEFAULT)
                    BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                } catch (_: Exception) {
                    null
                }
                runOnUiThread {
                    if (isFinishing || isDestroyed || lastBannerKey != bannerKey) return@runOnUiThread
                    if (bitmap != null) {
                        ivEventBanner.setImageBitmap(bitmap)
                        ivEventBanner.visibility = View.VISIBLE
                        tvNoImagePlaceholder.visibility = View.GONE
                    } else {
                        showNoImagePlaceholder()
                    }
                }
            }
        } else {
            val resId = if (imageName.isNotEmpty()) {
                resources.getIdentifier(imageName, "drawable", packageName)
            } else 0

            if (resId != 0) {
                ivEventBanner.setImageResource(resId)
                ivEventBanner.visibility = View.VISIBLE
                tvNoImagePlaceholder.visibility = View.GONE
            } else {
                showNoImagePlaceholder()
            }
        }
    }

    private fun listenToEventDetails(id: String) {
        val currentUid = auth.currentUser?.uid

        eventListener = db.collection("events").document(id)
            .addSnapshotListener { doc, error ->
                if (error != null) {
                    setJoinLoading(false)
                    if (!hasLoadedEvent) {
                        btnJoin.text = "Unavailable"
                        btnJoin.isEnabled = false
                    }
                    Toast.makeText(
                        this,
                        "Failed to load event: ${error.localizedMessage ?: "Please try again."}",
                        Toast.LENGTH_LONG
                    ).show()
                    return@addSnapshotListener
                }

                if (doc == null || !doc.exists()) {
                    setJoinLoading(false)
                    if (!isDeletingEvent) {
                        Toast.makeText(this, "This event is no longer available", Toast.LENGTH_SHORT).show()
                        finish()
                    }
                    return@addSnapshotListener
                }

                val name = doc.getString("name") ?: ""
                val category = doc.getString("category") ?: ""
                val location = doc.getString("location").takeUnless { it.isNullOrEmpty() } ?: "TBA"
                val dateTime = doc.getString("dateTime") ?: ""
                currentEventDateTime = dateTime
                val description = doc.getString("description").takeUnless { it.isNullOrEmpty() }
                    ?: "No description provided."
                val imageName = doc.getString("imageName") ?: ""
                val imageBase64 = doc.getString("imageBase64") ?: ""
                val creatorId = doc.getString("creatorId") ?: ""
                currentCreatorId = creatorId

                val joinedUsers = (doc.get("joinedUsers") as? List<*>)
                    ?.filterIsInstance<String>()
                    ?: emptyList()

                currentCount = joinedUsers.size
                currentJoinedUserIds = joinedUsers
                maxCapacity = doc.getLong("capacity")?.toInt() ?: 0
                isUserJoined = currentUid != null && joinedUsers.contains(currentUid)
                isCreator = currentUid != null && creatorId == currentUid
                isEventEnded = EventDateUtils.isEventEnded(dateTime)
                hasLoadedEvent = true

                tvEventTitle.text = name
                tvCategory.text = category
                tvLocation.text = location
                tvDateTime.text = dateTime
                tvCapacity.text = "$currentCount/$maxCapacity"
                tvEventDescription.text = description

                updateEventBanner(imageBase64, imageName)

                val isAdmin = UserSession.isAdmin
                val canManageEvent = isCreator || isAdmin

                if (canManageEvent) {
                    llCreatorActions.visibility = View.VISIBLE
                    btnModifyEvent.visibility = if (!isEventEnded || isAdmin) View.VISIBLE else View.GONE
                    btnDeleteEvent.visibility = View.VISIBLE
                    tvViewAttendees.visibility = View.VISIBLE
                } else {
                    llCreatorActions.visibility = View.GONE
                    tvViewAttendees.visibility = View.GONE
                }

                // Regular users (and Admins on events they didn't create) can still Join/Leave active events
                if (!isCreator) {
                    flJoinContainer.visibility = View.VISIBLE
                    if (!isUpdatingJoin) {
                        setJoinLoading(false)
                        updateJoinButtonState()
                        if (!isUserJoined && !isEventEnded) {
                            checkUserJoinConflict(id, dateTime)
                        } else {
                            conflictingEventName = null
                            conflictingEventTime = null
                        }
                    }
                } else {
                    flJoinContainer.visibility = View.GONE
                }
            }
    }

    private data class AttendeeItem(
        val uid: String,
        val username: String,
        val isHost: Boolean
    )

    private fun showAttendeesDialog() {
        val dialog = Dialog(this)
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
        dialog.setContentView(R.layout.dialog_attendees)
        dialog.window?.apply {
            setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        }

        val tvSubtitle = dialog.findViewById<TextView>(R.id.tvAttendeesSubtitle)
        val pbLoading = dialog.findViewById<ProgressBar>(R.id.pbAttendeesLoading)
        val tvEmpty = dialog.findViewById<TextView>(R.id.tvNoAttendees)
        val svList = dialog.findViewById<ScrollView>(R.id.svAttendeesList)
        val llList = dialog.findViewById<LinearLayout>(R.id.llAttendeesList)
        val btnClose = dialog.findViewById<AppCompatButton>(R.id.btnCloseAttendees)

        tvSubtitle.text = "$currentCount / $maxCapacity joined"
        btnClose.setOnClickListener { dialog.dismiss() }
        dialog.show()

        val uids = currentJoinedUserIds
        if (uids.isEmpty()) {
            pbLoading.visibility = View.GONE
            tvEmpty.visibility = View.VISIBLE
            return
        }

        NetworkManager.checkRealInternet { isOnline ->
            if (isFinishing || isDestroyed || !dialog.isShowing) return@checkRealInternet
            if (!isOnline) {
                dialog.dismiss()
                NetworkManager.showOfflineDialogForActivity(this)
                return@checkRealInternet
            }

            val fetchTasks = uids.map { uid ->
                db.collection("users").document(uid).get()
            }

            Tasks.whenAllComplete(fetchTasks)
                .addOnSuccessListener { completedTasks ->
                    if (isFinishing || isDestroyed || !dialog.isShowing) return@addOnSuccessListener

                    val hostEntries = mutableListOf<AttendeeItem>()
                    val attendeeEntries = mutableListOf<AttendeeItem>()

                    completedTasks.forEachIndexed { index, task ->
                        val uid = uids[index]
                        val doc = if (task.isSuccessful) task.result as? DocumentSnapshot else null
                        val username = doc?.getString("username")
                            ?.takeUnless { it.isBlank() }
                            ?: "Unknown User"
                        val isHost = uid == currentCreatorId

                        val item = AttendeeItem(uid, username, isHost)
                        if (isHost) hostEntries.add(item) else attendeeEntries.add(item)
                    }

                    val orderedAttendees =
                        (hostEntries + attendeeEntries.sortedBy { it.username.lowercase() }).toMutableList()
                    pbLoading.visibility = View.GONE

                    fun renderList() {
                        llList.removeAllViews()
                        tvSubtitle.text = "${orderedAttendees.size} / $maxCapacity joined"

                        if (orderedAttendees.isEmpty()) {
                            svList.visibility = View.GONE
                            tvEmpty.text = "No attendees yet."
                            tvEmpty.visibility = View.VISIBLE
                            return
                        }

                        val jerseyFont = ResourcesCompat.getFont(this, R.font.jersey10)
                        val density = resources.displayMetrics.density
                        val padH = (12 * density).toInt()
                        val padV = (8 * density).toInt()
                        val marginBottom = (8 * density).toInt()
                        val isAdmin = UserSession.isAdmin

                        orderedAttendees.forEachIndexed { idx, item ->
                            val rowLayout = LinearLayout(this).apply {
                                orientation = LinearLayout.HORIZONTAL
                                gravity = Gravity.CENTER_VERTICAL
                                setBackgroundResource(R.drawable.edittext_box)
                                setPadding(padH, padV, padH, padV)
                                layoutParams = LinearLayout.LayoutParams(
                                    LinearLayout.LayoutParams.MATCH_PARENT,
                                    LinearLayout.LayoutParams.WRAP_CONTENT
                                ).apply {
                                    bottomMargin = marginBottom
                                }
                            }

                            val displayName = if (item.isHost) "${item.username} (Host)" else item.username
                            val tvName = TextView(this).apply {
                                text = "${idx + 1}.  $displayName"
                                typeface = jerseyFont
                                textSize = 22f
                                setTextColor(
                                    if (item.isHost) Color.parseColor("#C7C589") else Color.WHITE
                                )
                                layoutParams = LinearLayout.LayoutParams(
                                    0,
                                    LinearLayout.LayoutParams.WRAP_CONTENT,
                                    1f
                                )
                            }
                            rowLayout.addView(tvName)

                            if (isAdmin) {
                                val btnRemove = TextView(this).apply {
                                    text = "Remove"
                                    typeface = jerseyFont
                                    textSize = 16f
                                    setTextColor(Color.parseColor("#F5D0D2"))
                                    setBackgroundResource(R.drawable.btn_leave_bg)
                                    setPadding((10 * density).toInt(), (4 * density).toInt(), (10 * density).toInt(), (4 * density).toInt())
                                    isClickable = true
                                    isFocusable = true
                                    layoutParams = LinearLayout.LayoutParams(
                                        LinearLayout.LayoutParams.WRAP_CONTENT,
                                        LinearLayout.LayoutParams.WRAP_CONTENT
                                    ).apply {
                                        marginStart = (8 * density).toInt()
                                    }
                                    setOnClickListener {
                                        confirmAndRemoveAttendee(item, this) {
                                            orderedAttendees.removeAll { it.uid == item.uid }
                                            renderList()
                                        }
                                    }
                                }
                                rowLayout.addView(btnRemove)
                            }

                            llList.addView(rowLayout)
                        }

                        tvEmpty.visibility = View.GONE
                        svList.visibility = View.VISIBLE
                    }

                    renderList()
                }
                .addOnFailureListener {
                    if (isFinishing || isDestroyed || !dialog.isShowing) return@addOnFailureListener
                    pbLoading.visibility = View.GONE
                    tvEmpty.text = "Failed to load attendees."
                    tvEmpty.visibility = View.VISIBLE
                }
        }
    }

    private fun confirmAndRemoveAttendee(
        item: AttendeeItem,
        removeButton: TextView,
        onRemoved: () -> Unit
    ) {
        val id = eventId ?: return
        val message = if (item.isHost) {
            "Remove ${item.username} (Host) from this event? This will also remove their creator ownership of this event."
        } else {
            "Remove ${item.username} from this event?"
        }

        AlertDialog.Builder(this)
            .setTitle("Remove Participant")
            .setMessage(message)
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Remove") { _, _ ->
                removeButton.isEnabled = false
                removeButton.text = "..."

                NetworkManager.checkRealInternet { isOnline ->
                    if (isFinishing || isDestroyed) return@checkRealInternet
                    if (!isOnline) {
                        removeButton.isEnabled = true
                        removeButton.text = "Remove"
                        NetworkManager.showOfflineDialogForActivity(this)
                        return@checkRealInternet
                    }

                    val docRef = db.collection("events").document(id)
                    db.runTransaction { transaction ->
                        val snapshot = transaction.get(docRef)
                        if (!snapshot.exists()) {
                            throw IllegalStateException("Event no longer exists.")
                        }

                        val joinedUsers = (snapshot.get("joinedUsers") as? List<*>)
                            ?.filterIsInstance<String>()
                            ?.toMutableList()
                            ?: mutableListOf()

                        joinedUsers.remove(item.uid)

                        val updates = mutableMapOf<String, Any>("joinedUsers" to joinedUsers)
                        if (snapshot.getString("creatorId") == item.uid) {
                            updates["creatorId"] = ""
                        }

                        transaction.update(docRef, updates)
                        null
                    }.addOnSuccessListener {
                        Toast.makeText(
                            this,
                            "Removed ${item.username} from the event.",
                            Toast.LENGTH_SHORT
                        ).show()
                        onRemoved()
                    }.addOnFailureListener { e ->
                        removeButton.isEnabled = true
                        removeButton.text = "Remove"
                        Toast.makeText(
                            this,
                            e.message ?: "Failed to remove participant.",
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                }
            }
            .show()
    }

        val tvSubtitle = dialog.findViewById<TextView>(R.id.tvAttendeesSubtitle)
        val pbLoading = dialog.findViewById<ProgressBar>(R.id.pbAttendeesLoading)
        val tvEmpty = dialog.findViewById<TextView>(R.id.tvNoAttendees)
        val svList = dialog.findViewById<ScrollView>(R.id.svAttendeesList)
        val llList = dialog.findViewById<LinearLayout>(R.id.llAttendeesList)
        val btnClose = dialog.findViewById<AppCompatButton>(R.id.btnCloseAttendees)

        tvSubtitle.text = "$currentCount / $maxCapacity joined"
        btnClose.setOnClickListener { dialog.dismiss() }
        dialog.show()

        val uids = currentJoinedUserIds
        if (uids.isEmpty()) {
            pbLoading.visibility = View.GONE
            tvEmpty.visibility = View.VISIBLE
            return
        }

        NetworkManager.checkRealInternet { isOnline ->
            if (isFinishing || isDestroyed || !dialog.isShowing) return@checkRealInternet
            if (!isOnline) {
                dialog.dismiss()
                NetworkManager.showOfflineDialogForActivity(this)
                return@checkRealInternet
            }

            val fetchTasks = uids.map { uid ->
                db.collection("users").document(uid).get()
            }

            Tasks.whenAllComplete(fetchTasks)
                .addOnSuccessListener { completedTasks ->
                    if (isFinishing || isDestroyed || !dialog.isShowing) return@addOnSuccessListener

                    val hostEntries = mutableListOf<String>()
                    val attendeeEntries = mutableListOf<String>()

                    completedTasks.forEachIndexed { index, task ->
                        val uid = uids[index]
                        val doc = if (task.isSuccessful) task.result as? DocumentSnapshot else null
                        val username = doc?.getString("username")
                            ?.takeUnless { it.isBlank() }
                            ?: "Unknown User"

                        if (uid == currentCreatorId) {
                            hostEntries.add("$username (Host)")
                        } else {
                            attendeeEntries.add(username)
                        }
                    }

                    val orderedNames = hostEntries + attendeeEntries.sortedBy { it.lowercase() }
                    pbLoading.visibility = View.GONE

                    if (orderedNames.isEmpty()) {
                        tvEmpty.visibility = View.VISIBLE
                        return@addOnSuccessListener
                    }

                    val jerseyFont = ResourcesCompat.getFont(this, R.font.jersey10)
                    val density = resources.displayMetrics.density
                    val padH = (12 * density).toInt()
                    val padV = (8 * density).toInt()
                    val marginBottom = (8 * density).toInt()

                    llList.removeAllViews()
                    orderedNames.forEachIndexed { idx, displayName ->
                        val row = TextView(this).apply {
                            text = "${idx + 1}.  $displayName"
                            typeface = jerseyFont
                            textSize = 22f
                            setTextColor(
                                if (displayName.endsWith("(Host)")) {
                                    Color.parseColor("#C7C589")
                                } else {
                                    Color.WHITE
                                }
                            )
                            setBackgroundResource(R.drawable.edittext_box)
                            setPadding(padH, padV, padH, padV)
                            layoutParams = LinearLayout.LayoutParams(
                                LinearLayout.LayoutParams.MATCH_PARENT,
                                LinearLayout.LayoutParams.WRAP_CONTENT
                            ).apply {
                                bottomMargin = marginBottom
                            }
                        }
                        llList.addView(row)
                    }

                    svList.visibility = View.VISIBLE
                }
                .addOnFailureListener {
                    if (isFinishing || isDestroyed || !dialog.isShowing) return@addOnFailureListener
                    pbLoading.visibility = View.GONE
                    tvEmpty.text = "Failed to load attendees."
                    tvEmpty.visibility = View.VISIBLE
                }
        }
    }

    private fun showDeleteConfirmationDialog() {
        val id = eventId ?: return

        val dialog = Dialog(this)
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
        dialog.setContentView(R.layout.dialog_delete_event)
        dialog.window?.apply {
            setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        }

        val btnNo = dialog.findViewById<AppCompatButton>(R.id.btnDeleteNo)
        val btnYes = dialog.findViewById<AppCompatButton>(R.id.btnDeleteYes)
        val pbDeleteLoading = dialog.findViewById<ProgressBar>(R.id.pbDeleteLoading)

        btnNo.setOnClickListener {
            if (!isDeletingEvent) {
                dialog.dismiss()
            }
        }

        btnYes.setOnClickListener {
            if (isDeletingEvent) return@setOnClickListener

            isDeletingEvent = true
            dialog.setCancelable(false)
            btnNo.isEnabled = false
            btnYes.isEnabled = false
            btnYes.text = ""
            pbDeleteLoading.visibility = View.VISIBLE
            btnDeleteEvent.isEnabled = false
            btnModifyEvent.isEnabled = false

            NetworkManager.checkRealInternet { isOnline ->
                if (isFinishing || isDestroyed) return@checkRealInternet
                if (!isOnline) {
                    isDeletingEvent = false
                    dialog.setCancelable(true)
                    btnNo.isEnabled = true
                    btnYes.isEnabled = true
                    btnYes.text = "Yes"
                    pbDeleteLoading.visibility = View.GONE
                    btnDeleteEvent.isEnabled = true
                    btnModifyEvent.isEnabled = true
                    dialog.dismiss()
                    NetworkManager.showOfflineDialogForActivity(this)
                    return@checkRealInternet
                }

                db.collection("events").document(id)
                    .delete()
                    .addOnSuccessListener {
                        dialog.dismiss()
                        Toast.makeText(this, "Event deleted.", Toast.LENGTH_SHORT).show()
                        finish()
                    }
                    .addOnFailureListener {
                        isDeletingEvent = false
                        dialog.setCancelable(true)
                        btnNo.isEnabled = true
                        btnYes.isEnabled = true
                        btnYes.text = "Yes"
                        pbDeleteLoading.visibility = View.GONE
                        btnDeleteEvent.isEnabled = true
                        btnModifyEvent.isEnabled = true
                        Toast.makeText(this, "Failed to delete event. Please try again.", Toast.LENGTH_SHORT).show()
                    }
            }
        }

        dialog.show()
    }

    private fun setJoinLoading(loading: Boolean) {
        if (loading) {
            btnJoin.isEnabled = false
            btnJoin.text = ""
            btnJoin.alpha = 0.85f
            pbJoinLoading.visibility = View.VISIBLE
        } else {
            pbJoinLoading.visibility = View.GONE
            btnJoin.alpha = 1f
        }
    }

    private fun updateJoinButtonState() {
        when {
            isEventEnded -> {
                btnJoin.text = "Ended"
                btnJoin.setBackgroundResource(R.drawable.description_box)
                btnJoin.setTextColor(Color.parseColor("#7A94A3"))
                btnJoin.isEnabled = false
                btnJoin.alpha = 0.7f
            }
            isUserJoined -> {
                btnJoin.text = "Leave"
                btnJoin.setBackgroundResource(R.drawable.btn_leave_bg)
                btnJoin.setTextColor(Color.parseColor("#F5D0D2"))
                btnJoin.isEnabled = true
                btnJoin.alpha = 1f
            }
            currentCount >= maxCapacity && maxCapacity > 0 -> {
                btnJoin.text = "Full"
                btnJoin.setBackgroundResource(R.drawable.description_box)
                btnJoin.setTextColor(Color.parseColor("#7A94A3"))
                btnJoin.isEnabled = false
                btnJoin.alpha = 0.7f
            }
            conflictingEventName != null -> {
                btnJoin.text = "Conflict"
                btnJoin.setBackgroundResource(R.drawable.description_box)
                btnJoin.setTextColor(Color.parseColor("#E35E60"))
                btnJoin.isEnabled = true
                btnJoin.alpha = 0.85f
            }
            else -> {
                btnJoin.text = "Join"
                btnJoin.setBackgroundResource(R.drawable.btn_join_bg)
                btnJoin.setTextColor(Color.parseColor("#D9F2E6"))
                btnJoin.isEnabled = true
                btnJoin.alpha = 1f
            }
        }
    }

    private fun checkUserJoinConflict(currentId: String, targetDateTime: String) {
        val uid = auth.currentUser?.uid ?: return
        db.collection("events")
            .whereArrayContains("joinedUsers", uid)
            .get()
            .addOnSuccessListener { snapshots ->
                if (isFinishing || isDestroyed) return@addOnSuccessListener

                val conflictDoc = snapshots.documents.firstOrNull { doc ->
                    doc.id != currentId &&
                            EventDateUtils.hasTimeConflict(targetDateTime, doc.getString("dateTime") ?: "")
                }

                conflictingEventName = conflictDoc?.getString("name")
                conflictingEventTime = conflictDoc?.getString("dateTime")

                if (!isUpdatingJoin && !isCreator) {
                    updateJoinButtonState()
                }
            }
    }

    private fun toggleJoinEvent() {
        if (isUpdatingJoin || !hasLoadedEvent || isCreator || isEventEnded) return

        val uid = auth.currentUser?.uid ?: return
        val id = eventId ?: return

        // If already known to conflict, show which event conflicts without joining
        if (!isUserJoined && conflictingEventName != null) {
            Toast.makeText(
                this,
                "Cannot join: Time conflicts with \"$conflictingEventName\" ($conflictingEventTime)",
                Toast.LENGTH_LONG
            ).show()
            return
        }

        isUpdatingJoin = true
        setJoinLoading(true)

        NetworkManager.checkRealInternet { isOnline ->
            if (isFinishing || isDestroyed) return@checkRealInternet
            if (!isOnline) {
                isUpdatingJoin = false
                setJoinLoading(false)
                updateJoinButtonState()
                NetworkManager.showOfflineDialogForActivity(this)
                return@checkRealInternet
            }

            // Leaving doesn't need a conflict check
            if (isUserJoined) {
                runJoinLeaveTransaction(uid, id)
                return@checkRealInternet
            }

            // Re-verify live schedule conflicts right before joining
            db.collection("events")
                .whereArrayContains("joinedUsers", uid)
                .get()
                .addOnSuccessListener { snapshots ->
                    if (isFinishing || isDestroyed) return@addOnSuccessListener

                    val conflictDoc = snapshots.documents.firstOrNull { doc ->
                        doc.id != id &&
                                EventDateUtils.hasTimeConflict(
                                    currentEventDateTime,
                                    doc.getString("dateTime") ?: ""
                                )
                    }

                    if (conflictDoc != null) {
                        conflictingEventName = conflictDoc.getString("name") ?: "another event"
                        conflictingEventTime = conflictDoc.getString("dateTime") ?: ""
                        isUpdatingJoin = false
                        setJoinLoading(false)
                        updateJoinButtonState()
                        Toast.makeText(
                            this,
                            "Cannot join: Time conflicts with \"$conflictingEventName\" ($conflictingEventTime)",
                            Toast.LENGTH_LONG
                        ).show()
                    } else {
                        conflictingEventName = null
                        conflictingEventTime = null
                        runJoinLeaveTransaction(uid, id)
                    }
                }
                .addOnFailureListener {
                    if (isFinishing || isDestroyed) return@addOnFailureListener
                    isUpdatingJoin = false
                    setJoinLoading(false)
                    updateJoinButtonState()
                    Toast.makeText(this, "Could not verify your schedule. Please try again.", Toast.LENGTH_SHORT).show()
                }
        }
    }

    private fun runJoinLeaveTransaction(uid: String, id: String) {
        val docRef = db.collection("events").document(id)

        // Use a Firestore transaction so capacity check + database update are atomic
        db.runTransaction { transaction ->
            val snapshot = transaction.get(docRef)
            if (!snapshot.exists()) {
                throw IllegalStateException("Event no longer exists")
            }

            val liveDateTime = snapshot.getString("dateTime") ?: ""
            if (EventDateUtils.isEventEnded(liveDateTime)) {
                throw IllegalStateException("This event has already ended")
            }

            val joinedUsers = (snapshot.get("joinedUsers") as? List<*>)
                ?.filterIsInstance<String>()
                ?.toMutableList()
                ?: mutableListOf()

            val capacity = snapshot.getLong("capacity")?.toInt() ?: 0
            val alreadyJoined = joinedUsers.contains(uid)

            if (alreadyJoined) {
                joinedUsers.remove(uid)
                transaction.update(docRef, "joinedUsers", joinedUsers)
                false
            } else {
                if (capacity > 0 && joinedUsers.size >= capacity) {
                    throw IllegalStateException("Event is already full")
                }
                joinedUsers.add(uid)
                transaction.update(docRef, "joinedUsers", joinedUsers)
                true
            }
        }.addOnSuccessListener { joined ->
            isUserJoined = joined
            if (joined) {
                conflictingEventName = null
                conflictingEventTime = null
            }
            isUpdatingJoin = false
            setJoinLoading(false)
            updateJoinButtonState()

            val message = if (joined) "Successfully joined!" else "You left the event"
            Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
        }.addOnFailureListener { e ->
            isUpdatingJoin = false
            setJoinLoading(false)
            updateJoinButtonState()

            val message = e.message ?: "Failed to update attendance"
            Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
        }
    }
}