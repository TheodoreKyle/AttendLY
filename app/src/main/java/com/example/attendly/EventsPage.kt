package com.example.attendly

import android.content.Intent
import android.os.Bundle
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.AppCompatButton
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore

class EventsPage : AppCompatActivity() {
    private lateinit var auth: FirebaseAuth
    private lateinit var db: FirebaseFirestore

    private lateinit var tvGreetings: TextView
    private lateinit var ivEventBanner: ImageView
    private lateinit var tvEventTitle: TextView
    private lateinit var tvCategory: TextView
    private lateinit var tvLocation: TextView
    private lateinit var tvDateTime: TextView
    private lateinit var tvCapacity: TextView
    private lateinit var tvEventDescription: TextView
    private lateinit var btnJoin: AppCompatButton

    private var eventId: String? = null
    private var isUserJoined: Boolean = false
    private var currentCount: Int = 0
    private var maxCapacity: Int = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_events_page)

        auth = FirebaseAuth.getInstance()
        db = FirebaseFirestore.getInstance()

        tvGreetings = findViewById(R.id.tvGreetings)
        ivEventBanner = findViewById(R.id.ivEventBanner)
        tvEventTitle = findViewById(R.id.tvEventTitle)
        tvCategory = findViewById(R.id.tvCategory)
        tvLocation = findViewById(R.id.tvLocation)
        tvDateTime = findViewById(R.id.tvDateTime)
        tvCapacity = findViewById(R.id.tvCapacity)
        tvEventDescription = findViewById(R.id.tvEventDescription)
        btnJoin = findViewById(R.id.btnJoin)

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

        listenToEventDetails(eventId!!)

        btnJoin.setOnClickListener {
            toggleJoinEvent()
        }
    }

    override fun onResume() {
        super.onResume()
        loadUsername()
    }

    private fun loadUsername() {
        val uid = auth.currentUser?.uid ?: return
        db.collection("users").document(uid).get()
            .addOnSuccessListener { document ->
                if (document != null && document.exists()) {
                    val username = document.getString("username") ?: "User"
                    tvGreetings.text = "Hi, $username!"
                }
            }
    }

    private fun listenToEventDetails(id: String) {
        val currentUid = auth.currentUser?.uid

        db.collection("events").document(id)
            .addSnapshotListener { doc, error ->
                if (error != null || doc == null || !doc.exists()) return@addSnapshotListener

                val name = doc.getString("name") ?: ""
                val category = doc.getString("category") ?: ""
                val location = doc.getString("location").takeUnless { it.isNullOrEmpty() } ?: "TBA"
                val dateTime = doc.getString("dateTime") ?: ""
                val description = doc.getString("description").takeUnless { it.isNullOrEmpty() }
                    ?: "No description provided."
                val imageName = doc.getString("imageName") ?: ""

                val joinedUsers = (doc.get("joinedUsers") as? List<*>)
                    ?.filterIsInstance<String>()
                    ?: emptyList()

                currentCount = joinedUsers.size
                maxCapacity = doc.getLong("capacity")?.toInt() ?: 0
                isUserJoined = currentUid != null && joinedUsers.contains(currentUid)

                tvEventTitle.text = name
                tvCategory.text = category
                tvLocation.text = location
                tvDateTime.text = dateTime
                tvCapacity.text = "$currentCount/$maxCapacity"
                tvEventDescription.text = description

                // Load drawable by name (e.g. "codm_br" -> R.drawable.codm_br)
                val resId = if (imageName.isNotEmpty()) {
                    resources.getIdentifier(imageName, "drawable", packageName)
                } else 0
                ivEventBanner.setImageResource(if (resId != 0) resId else R.drawable.fillerimg)

                // Update Join button state
                when {
                    isUserJoined -> {
                        btnJoin.text = "Leave"
                        btnJoin.isEnabled = true
                    }
                    currentCount >= maxCapacity && maxCapacity > 0 -> {
                        btnJoin.text = "Full"
                        btnJoin.isEnabled = false
                    }
                    else -> {
                        btnJoin.text = "Join"
                        btnJoin.isEnabled = true
                    }
                }
            }
    }

    private fun toggleJoinEvent() {
        val uid = auth.currentUser?.uid ?: return
        val id = eventId ?: return
        val docRef = db.collection("events").document(id)

        btnJoin.isEnabled = false

        if (isUserJoined) {
            docRef.update("joinedUsers", FieldValue.arrayRemove(uid))
                .addOnSuccessListener {
                    Toast.makeText(this, "You left the event", Toast.LENGTH_SHORT).show()
                }
                .addOnFailureListener { e ->
                    btnJoin.isEnabled = true
                    Toast.makeText(this, "Error: ${e.message}", Toast.LENGTH_SHORT).show()
                }
        } else {
            if (currentCount >= maxCapacity && maxCapacity > 0) {
                Toast.makeText(this, "Event is already full", Toast.LENGTH_SHORT).show()
                return
            }
            docRef.update("joinedUsers", FieldValue.arrayUnion(uid))
                .addOnSuccessListener {
                    Toast.makeText(this, "Successfully joined!", Toast.LENGTH_SHORT).show()
                }
                .addOnFailureListener { e ->
                    btnJoin.isEnabled = true
                    Toast.makeText(this, "Error: ${e.message}", Toast.LENGTH_SHORT).show()
                }
        }
    }
}