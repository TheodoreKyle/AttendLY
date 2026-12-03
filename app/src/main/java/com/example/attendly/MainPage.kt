package com.example.attendly

import android.widget.Toast
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.view.View
import android.widget.ImageView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.AppCompatButton
import androidx.cardview.widget.CardView
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.DocumentSnapshot
import java.text.SimpleDateFormat
import java.util.Locale

class MainPage : AppCompatActivity() {
    private lateinit var auth: FirebaseAuth
    private lateinit var db: FirebaseFirestore
    private lateinit var tvGreetings: TextView

    private lateinit var loEvents: CardView
    private lateinit var loCreated: CardView
    private lateinit var loJoined: CardView
    private lateinit var ivCreatedMascot: ImageView
    private lateinit var tvNoCreatedEvents: TextView
    private lateinit var tvNoJoinedEvents: TextView

    private lateinit var btnTabEvents: AppCompatButton
    private lateinit var btnTabCreated: AppCompatButton
    private lateinit var btnTabJoined: AppCompatButton

    private lateinit var rvEvents: RecyclerView
    private lateinit var rvCreatedEvents: RecyclerView
    private lateinit var rvJoinedEvents: RecyclerView
    private lateinit var eventAdapter: EventAdapter
    private lateinit var createdEventAdapter: EventAdapter
    private lateinit var joinedEventAdapter: EventAdapter

    private var eventsListener: ListenerRegistration? = null
    private var allEvents: List<Event> = emptyList()
    private var currentTab: String = "EVENTS"
    private var hasCheckedBuiltInEvents: Boolean = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main_page)

        auth = FirebaseAuth.getInstance()
        db = FirebaseFirestore.getInstance()

        tvGreetings = findViewById(R.id.tvGreetings)
        UserSession.username?.let { tvGreetings.text = "Hi, $it!" }
        loEvents = findViewById(R.id.loEvents)
        loCreated = findViewById(R.id.loCreated)
        loJoined = findViewById(R.id.loJoined)
        ivCreatedMascot = findViewById(R.id.ivCreatedMascot)
        tvNoCreatedEvents = findViewById(R.id.tvNoCreatedEvents)
        tvNoJoinedEvents = findViewById(R.id.tvNoJoinedEvents)

        btnTabEvents = findViewById(R.id.btnTabEvents)
        btnTabCreated = findViewById(R.id.btnTabCreated)
        btnTabJoined = findViewById(R.id.btnTabJoined)

        rvEvents = findViewById(R.id.rvEvents)
        rvCreatedEvents = findViewById(R.id.rvCreatedEvents)
        rvJoinedEvents = findViewById(R.id.rvJoinedEvents)

        val ivProfileIcon = findViewById<ImageView>(R.id.imageView)
        ivProfileIcon.setOnClickListener {
            startActivity(Intent(this, ProfilePage::class.java))
        }

        val openEventCreation = {
            startActivity(Intent(this, EventCreation::class.java))
        }
        findViewById<AppCompatButton>(R.id.btnCreateEvent).setOnClickListener { openEventCreation() }
        findViewById<AppCompatButton>(R.id.btnCreateEventInCreated).setOnClickListener { openEventCreation() }

        val openEventDetails: (Event) -> Unit = { selectedEvent ->
            val intent = Intent(this, EventsPage::class.java)
            intent.putExtra("EVENT_ID", selectedEvent.id)
            startActivity(intent)
        }

        eventAdapter = EventAdapter(emptyList(), openEventDetails)
        rvEvents.layoutManager = LinearLayoutManager(this)
        rvEvents.adapter = eventAdapter

        createdEventAdapter = EventAdapter(emptyList(), openEventDetails)
        rvCreatedEvents.layoutManager = LinearLayoutManager(this)
        rvCreatedEvents.adapter = createdEventAdapter

        joinedEventAdapter = EventAdapter(emptyList(), openEventDetails)
        rvJoinedEvents.layoutManager = LinearLayoutManager(this)
        rvJoinedEvents.adapter = joinedEventAdapter

        btnTabEvents.setOnClickListener { selectTab("EVENTS") }
        btnTabCreated.setOnClickListener { selectTab("CREATED") }
        btnTabJoined.setOnClickListener { selectTab("JOINED") }

        val initialTab = intent.getStringExtra("OPEN_TAB") ?: "EVENTS"
        selectTab(initialTab)

        listenForEvents()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        val requestedTab = intent.getStringExtra("OPEN_TAB")
        if (!requestedTab.isNullOrEmpty()) {
            selectTab(requestedTab)
        }
    }

    override fun onResume() {
        super.onResume()
        loadUsername()
    }

    override fun onDestroy() {
        super.onDestroy()
        eventsListener?.remove()
    }

    private fun selectTab(tab: String) {
        currentTab = tab

        loEvents.visibility = if (tab == "EVENTS") View.VISIBLE else View.GONE
        loCreated.visibility = if (tab == "CREATED") View.VISIBLE else View.GONE
        loJoined.visibility = if (tab == "JOINED") View.VISIBLE else View.GONE

        styleTabButton(btnTabEvents, tab == "EVENTS")
        styleTabButton(btnTabCreated, tab == "CREATED")
        styleTabButton(btnTabJoined, tab == "JOINED")

        updateFilteredListsAndEmptyStates()
    }

    private fun styleTabButton(button: AppCompatButton, isSelected: Boolean) {
        if (isSelected) {
            button.setBackgroundResource(R.drawable.nav_tab_selected)
            button.setTextColor(Color.WHITE)
        } else {
            button.setBackgroundResource(R.drawable.edittext_box)
            button.setTextColor(Color.parseColor("#6B838E"))
        }
    }

    private fun updateFilteredListsAndEmptyStates() {
        val currentUid = auth.currentUser?.uid

        val createdEvents = if (currentUid != null) {
            allEvents.filter { it.creatorId == currentUid }
        } else {
            emptyList()
        }
        createdEventAdapter.updateList(createdEvents)

        val joinedEvents = if (currentUid != null) {
            allEvents.filter { it.joinedUsers.contains(currentUid) }
        } else {
            emptyList()
        }
        joinedEventAdapter.updateList(joinedEvents)

        when (currentTab) {
            "CREATED" -> {
                val isEmpty = createdEvents.isEmpty()
                tvNoCreatedEvents.visibility = if (isEmpty) View.VISIBLE else View.GONE
                tvNoJoinedEvents.visibility = View.GONE
                ivCreatedMascot.visibility = if (isEmpty) View.VISIBLE else View.GONE
            }
            "JOINED" -> {
                val isEmpty = joinedEvents.isEmpty()
                tvNoJoinedEvents.visibility = if (isEmpty) View.VISIBLE else View.GONE
                tvNoCreatedEvents.visibility = View.GONE
                ivCreatedMascot.visibility = if (isEmpty) View.VISIBLE else View.GONE
            }
            else -> {
                tvNoCreatedEvents.visibility = View.GONE
                tvNoJoinedEvents.visibility = View.GONE
                ivCreatedMascot.visibility = View.GONE
            }
        }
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
                        tvGreetings.text = "Hi, $username!"
                    } else {
                        tvGreetings.text = "Hi, User!"
                    }
                }
            }
    }

    private fun seedMissingBuiltInEvents(existingDocs: Map<String, DocumentSnapshot>) {
        // 1. CODM BR Tournament
        val codmDocRef = db.collection("events").document("codm_br_tournament")
        val codmDescription = """
            This is a Solo Battle Royale tournament in which the map rotation will be: Isolated - Blackout - Verdansk - Isolated

            Registration is on a first-come, first-served basis, and this tournament is free of charge

            There are no minimum rank requirements to join. Everyone is welcome to play. The Room Lobby Code will be sent to the email address registered in this app.
        """.trimIndent()

        val existingCodm = existingDocs["codm_br_tournament"]
        if (existingCodm == null) {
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
            codmDocRef.set(codmEvent)
        } else {
            val currentDesc = existingCodm.getString("description")
            val oldPlaceholder =
                "Prepare for the biggest CODM Battle Royale Tournament! Drop in, survive, and claim the victory."
            if (currentDesc.isNullOrEmpty() || currentDesc == oldPlaceholder) {
                codmDocRef.update("description", codmDescription)
            }
        }

        // 2. REV Quezon City Half-Marathon
        if (!existingDocs.containsKey("rev_qc_half_marathon")) {
            val marathonEvent = hashMapOf(
                "name" to "REV Quezon City Half-Marathon",
                "category" to "Marathon",
                "dateTime" to "Jan. 7, 2027 | 3AM - 8AM",
                "location" to "Diliman, Quezon City",
                "description" to "A competitive road-running event featuring a 21.0975-kilometer half-marathon course.",
                "capacity" to 200,
                "joinedUsers" to emptyList<String>(),
                "creatorId" to "system",
                "imageName" to "marathon"
            )
            db.collection("events").document("rev_qc_half_marathon").set(marathonEvent)
        }
    }

    private fun listenForEvents() {
        eventsListener = db.collection("events").addSnapshotListener { snapshots, error ->
            if (error != null) {
                Toast.makeText(
                    this,
                    "Failed to load events: ${error.localizedMessage ?: "Please try again."}",
                    Toast.LENGTH_LONG
                ).show()
                return@addSnapshotListener
            }
            if (snapshots == null) return@addSnapshotListener

            if (!hasCheckedBuiltInEvents && !snapshots.metadata.isFromCache) {
                hasCheckedBuiltInEvents = true
                seedMissingBuiltInEvents(snapshots.documents.associateBy { it.id })
            }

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

            allEvents = events.sortedBy { parseEventStartTimestamp(it.dateTime) }
            eventAdapter.updateList(allEvents)
            updateFilteredListsAndEmptyStates()
        }
    }

    private fun parseEventStartTimestamp(dateTime: String): Long {
        val parts = dateTime.split("|")
        val datePart = parts.getOrNull(0)?.trim()?.replace(".", "") ?: return Long.MAX_VALUE
        val startTimePart = parts.getOrNull(1)?.substringBefore("-")?.trim() ?: ""

        val dateTimeText = if (startTimePart.isNotEmpty()) "$datePart $startTimePart" else datePart
        val patterns = listOf("MMM d, yyyy h:mma", "MMM d, yyyy ha", "MMM d, yyyy")

        for (pattern in patterns) {
            try {
                val formatter = SimpleDateFormat(pattern, Locale.US).apply {
                    isLenient = false
                }
                val parsed = formatter.parse(dateTimeText)
                if (parsed != null) return parsed.time
            } catch (_: Exception) {
                // Try next pattern
            }
        }
        return Long.MAX_VALUE
    }
}