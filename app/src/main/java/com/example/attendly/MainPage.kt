package com.example.attendly

import android.content.Intent
import android.os.Bundle
import android.widget.ImageView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore

class MainPage : AppCompatActivity() {
    private lateinit var auth: FirebaseAuth
    private lateinit var db: FirebaseFirestore
    private lateinit var tvGreetings: TextView
    private lateinit var rvEvents: RecyclerView
    private lateinit var eventAdapter: EventAdapter

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main_page)

        auth = FirebaseAuth.getInstance()
        db = FirebaseFirestore.getInstance()
        tvGreetings = findViewById(R.id.tvGreetings)
        rvEvents = findViewById(R.id.rvEvents)

        val ivProfileIcon = findViewById<ImageView>(R.id.imageView)
        ivProfileIcon.setOnClickListener {
            startActivity(Intent(this, ProfilePage::class.java))
        }

        eventAdapter = EventAdapter(emptyList()) { selectedEvent ->
            val intent = Intent(this, EventsPage::class.java)
            intent.putExtra("EVENT_ID", selectedEvent.id)
            startActivity(intent)
        }
        rvEvents.layoutManager = LinearLayoutManager(this)
        rvEvents.adapter = eventAdapter

        seedBuiltInEvents()
        listenForEvents()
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

    private fun seedBuiltInEvents() {
        val docRef = db.collection("events").document("codm_br_tournament")
        val codmDescription = """
            This is a Solo Battle Royale tournament in which the map rotation will be: Isolated - Blackout - Verdansk - Isolated

            Registration is on a first-come, first-served basis, and this tournament is free of charge

            There are no minimum rank requirements to join. Everyone is welcome to play. The Room Lobby Code will be sent to the email address registered in this app.
        """.trimIndent()

        docRef.get().addOnSuccessListener { document ->
            if (!document.exists()) {
                val codmEvent = hashMapOf(
                    "name" to "CODM BR Tournament",
                    "category" to "Gaming",
                    "dateTime" to "Dec. 18, 2026 | 5PM - 9PM",
                    "location" to "Online / Garena CODM Lobby",
                    "description" to codmDescription,
                    "capacity" to 100,
                    "joinedUsers" to emptyList<String>(),
                    "creatorId" to "system",
                    "imageName" to "codm_br"
                )
                docRef.set(codmEvent)
            } else {
                val currentDesc = document.getString("description")
                val oldPlaceholder = "Prepare for the biggest CODM Battle Royale Tournament! Drop in, survive, and claim the victory."

                if (currentDesc.isNullOrEmpty() || currentDesc == oldPlaceholder) {
                    docRef.update("description", codmDescription)
                }
            }
        }
    }

    private fun listenForEvents() {
        db.collection("events").addSnapshotListener { snapshots, error ->
            if (error != null || snapshots == null) return@addSnapshotListener

            val events = snapshots.documents.map { doc ->
                val joined = (doc.get("joinedUsers") as? List<*>)
                    ?.filterIsInstance<String>()
                    ?: emptyList()

                Event(
                    id = doc.id,
                    name = doc.getString("name") ?: "",
                    category = doc.getString("category") ?: "",
                    dateTime = doc.getString("dateTime") ?: "",
                    location = doc.getString("location") ?: "",
                    description = doc.getString("description") ?: "",
                    capacity = doc.getLong("capacity")?.toInt() ?: 0,
                    joinedUsers = joined,
                    creatorId = doc.getString("creatorId") ?: "",
                    imageName = doc.getString("imageName") ?: ""
                )
            }
            eventAdapter.updateList(events)
        }
    }
}